import os
import ctypes
from typing import Dict, Optional, Tuple


def _env_bool(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None:
        return default
    return str(raw).strip().lower() not in ("0", "false", "no", "off", "")


def _get_total_ram_gb() -> Optional[float]:
    """Return total physical memory in GiB (Windows)."""
    try:
        class MEMORYSTATUSEX(ctypes.Structure):
            _fields_ = [
                ("dwLength", ctypes.c_ulong),
                ("dwMemoryLoad", ctypes.c_ulong),
                ("ullTotalPhys", ctypes.c_ulonglong),
                ("ullAvailPhys", ctypes.c_ulonglong),
                ("ullTotalPageFile", ctypes.c_ulonglong),
                ("ullAvailPageFile", ctypes.c_ulonglong),
                ("ullTotalVirtual", ctypes.c_ulonglong),
                ("ullAvailVirtual", ctypes.c_ulonglong),
                ("ullAvailExtendedVirtual", ctypes.c_ulonglong),
            ]

        stat = MEMORYSTATUSEX()
        stat.dwLength = ctypes.sizeof(MEMORYSTATUSEX)
        if not ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(stat)):
            return None
        return float(stat.ullTotalPhys) / (1024.0 ** 3)
    except Exception:
        return None


def _detect_machine_profile() -> Tuple[str, Dict[str, Optional[float]]]:
    """Return (profile, metrics). Profiles: low|medium|high"""
    cpu = os.cpu_count() or 1
    ram_gb = _get_total_ram_gb()

    # Simple, predictable heuristic.
    if (ram_gb is not None and ram_gb <= 4.5) or cpu <= 2:
        profile = "low"
    elif ram_gb is not None and ram_gb <= 8.5:
        profile = "medium"
    else:
        profile = "high"

    return profile, {"cpu": float(cpu), "ram_gb": ram_gb}


def _clamp_int(value: int, min_value: int, max_value: int) -> int:
    return max(min_value, min(max_value, int(value)))


def _build_preset(profile: str, cpu: int, ram_gb: Optional[float]) -> Dict[str, str]:
    """Return ENV key/value mapping for the selected profile.

    Goal: predictable + safe defaults for weak PCs; avoid background overhead.
    """
    cpu = cpu or 1
    ram_gb_val = ram_gb if ram_gb is not None else 4.0

    if profile == "low":
        max_pool = _clamp_int(max(4, min(8, cpu * 2)), 1, 50)
        cache_max = 2000
        ttl = 300
        cleanup = 120
        retry = 90
        monitor_interval = 120
        adjust_interval = 180
        validate_interval = 900
        enable_monitor = "0"
        enable_adjust = "0"
        enable_validate = "0"  # Disabled for performance (lazy validation on get_conn)
        max_failed = 1500
        max_termo_queue = 2000
    elif profile == "medium":
        max_pool = _clamp_int(max(6, min(12, cpu * 2)), 1, 50)
        cache_max = 5000
        ttl = 300
        cleanup = 60
        retry = 60
        monitor_interval = 60
        adjust_interval = 90
        validate_interval = 600
        enable_monitor = "0"
        enable_adjust = "0"
        enable_validate = "0"  # Disabled for performance
        max_failed = 3000
        max_termo_queue = 3000
    else:  # high
        # Don't explode RAM usage; keep conservative.
        max_pool = _clamp_int(max(8, min(16, cpu * 2)), 1, 50)
        cache_max = 8000 if ram_gb_val >= 12 else 6000
        ttl = 300
        cleanup = 60
        retry = 45
        monitor_interval = 45
        adjust_interval = 60
        validate_interval = 600
        enable_monitor = "0"
        enable_adjust = "0"
        enable_validate = "0"  # Disabled for performance
        max_failed = 5000
        max_termo_queue = 5000

    locks_max = cache_max

    return {
        # DB
        "MAX_POOL_SIZE": str(max_pool),

        # request_id dedupe
        "REQUEST_CACHE_TTL": str(ttl),
        "REQUEST_CACHE_MAX_SIZE": str(cache_max),
        "REQUEST_CACHE_CLEANUP_INTERVAL": str(cleanup),

        "REQUEST_LOCKS_TTL": str(ttl),
        "REQUEST_LOCKS_MAX": str(locks_max),
        "REQUEST_LOCKS_CLEANUP_INTERVAL": str(cleanup),

        # workers/monitors
        "FAILED_RETRY_INTERVAL_SEC": str(retry),
        "MONITOR_POOL_INTERVAL_SEC": str(monitor_interval),
        "ADJUST_POOL_INTERVAL_SEC": str(adjust_interval),
        "POOL_VALIDATION_INTERVAL_SEC": str(validate_interval),

        "ENABLE_MONITOR_POOL": enable_monitor,
        "ENABLE_ADJUST_POOL_SIZE": enable_adjust,
        "ENABLE_PERIODIC_POOL_VALIDATION": enable_validate,

        # queues/pending
        "MAX_TERMO_QUEUE": str(max_termo_queue),
        "MAX_FAILED_CHECKS": str(max_failed),
        "MAX_CHECK_AGE_HOURS": "24",
    }


def apply_auto_env_preset() -> Optional[str]:
    """Auto-apply ENV defaults based on CPU/RAM.

    Rules:
    - Enabled by default; disable with ENABLE_AUTO_TUNING=0.
    - If AUTO_PRESET is set to low|medium|high, forces that profile.
    - Never overwrites an ENV var that is already set (user wins).

    Returns chosen profile or None if disabled.
    """
    if not _env_bool("ENABLE_AUTO_TUNING", True):
        return None

    forced = (os.environ.get("AUTO_PRESET") or "").strip().lower()
    cpu = int(os.cpu_count() or 1)
    ram_gb = _get_total_ram_gb()

    if forced in ("low", "medium", "high"):
        profile = forced
    else:
        profile, _ = _detect_machine_profile()

    preset = _build_preset(profile, cpu=cpu, ram_gb=ram_gb)
    for k, v in preset.items():
        if os.environ.get(k) is None:
            os.environ[k] = v

    ram_txt = "?" if ram_gb is None else f"{ram_gb:.1f}GB"
    print(
        f"[AUTO_TUNE] profile={profile} cpu={cpu} ram={ram_txt} "
        f"pool={os.environ.get('MAX_POOL_SIZE')} cache={os.environ.get('REQUEST_CACHE_MAX_SIZE')}"
    )
    return profile
