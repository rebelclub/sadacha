import os
import threading
import logging
from typing import Optional
from termcolor import colored


def _env_bool(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None:
        return default
    return str(raw).strip().lower() not in ('0', 'false', 'no', 'off', '')


def _env_int(name: str, default: int, *, min_value: Optional[int] = None, max_value: Optional[int] = None) -> int:
    raw = os.environ.get(name)
    if raw is None:
        value = default
    else:
        try:
            value = int(str(raw).strip())
        except Exception:
            value = default
    if min_value is not None:
        value = max(min_value, value)
    if max_value is not None:
        value = min(max_value, value)
    return value


def _env_float(name: str, default: float, *, min_value: Optional[float] = None, max_value: Optional[float] = None) -> float:
    raw = os.environ.get(name)
    if raw is None:
        value = default
    else:
        try:
            value = float(str(raw).strip())
        except Exception:
            value = default
    if min_value is not None:
        value = max(min_value, value)
    if max_value is not None:
        value = min(max_value, value)
    return value

# Yopilgan sana (bazadagi default qiymat)
CLOSED_DATE = "30.12.1899 00:00:00"
CLOSED_DATE_CHECK = '1899-12-30 00:00:00'

# Stol diapazonlari: (min, max, prefix_tabs, prefix_clean, offset)
STOL_RANGES = [
    (1, 35, "Кабина № \t\t", "Кабина № ", 0),
    (36, 100, "Стол № \t\t", "Стол № ", 0),
    (101, 400, "Кабина № \t\t", "Кабина № ", 0),
]

# Database
# ss='127.0.0.1:D:/INSTALL/OJ/Others/Solim+/base/mfc80FRA.dll'
ss='127.0.0.1:c:/Windows/SysWOW64/mfc80FRA.dll'

DB_CONFIG = {'dsn': ss, 'user': 'SYSDBA', 'password': 'masterkey', 'charset': 'UTF8'}

# Temp papka va pending checklar
TEMP_DIR = "C:\\temp"
if not os.path.exists(TEMP_DIR):
    os.makedirs(TEMP_DIR)
PENDING_FILE = os.path.join(TEMP_DIR, "pending_checks.json")
MAX_FAILED_CHECKS = _env_int('MAX_FAILED_CHECKS', 100, min_value=1, max_value=10000)
MAX_CHECK_AGE_HOURS = _env_int('MAX_CHECK_AGE_HOURS', 24, min_value=1, max_value=168)

# Termo queue limit (RAM oshib ketmasligi uchun). Unlimited queue printer o'chib qolsa serverni yiqitishi mumkin.
MAX_TERMO_QUEUE = _env_int('MAX_TERMO_QUEUE', 1000, min_value=10, max_value=200000)

# Cache va locklar
CACHED_DEPARTMENTS = None  # Bo'limlar cache
CACHED_DEPARTMENTS_LOCK = threading.Lock()  # Thread-safe qilish uchun lock

# Logging sozlamalari (faqat konsolga)
logger = logging.getLogger('waiter_new')
logger.setLevel(logging.INFO)
formatter = logging.Formatter('[%(asctime)s] %(levelname)s: %(message)s', '%Y-%m-%d %H:%M:%S')
if not logger.handlers:
    ch = logging.StreamHandler()
    ch.setLevel(logging.INFO)
    ch.setFormatter(formatter)
    logger.addHandler(ch)

def log_err(msg, exc: Exception = None):
    """Xatoliklarni konsolga qizil rangda chiqarish"""
    if exc:
        print(colored(f"{msg} - Exception: {exc}", 'red'))
    else:
        print(colored(msg, 'red'))

# Database connection pool sozlamalari
MAX_POOL_SIZE = _env_int('MAX_POOL_SIZE', 10, min_value=1, max_value=50)

# request_id dedupe/cache sozlamalari (endpoints.py)
REQUEST_CACHE_TTL = _env_int('REQUEST_CACHE_TTL', 300, min_value=30, max_value=3600)
REQUEST_CACHE_MAX_SIZE = _env_int('REQUEST_CACHE_MAX_SIZE', 5000, min_value=200, max_value=50000)
REQUEST_CACHE_CLEANUP_INTERVAL = _env_int('REQUEST_CACHE_CLEANUP_INTERVAL', 60, min_value=10, max_value=600)

REQUEST_LOCKS_TTL = _env_int('REQUEST_LOCKS_TTL', REQUEST_CACHE_TTL, min_value=30, max_value=3600)
REQUEST_LOCKS_MAX = _env_int('REQUEST_LOCKS_MAX', REQUEST_CACHE_MAX_SIZE, min_value=200, max_value=50000)
REQUEST_LOCKS_CLEANUP_INTERVAL = _env_int('REQUEST_LOCKS_CLEANUP_INTERVAL', 60, min_value=10, max_value=600)

# Worker/monitor interval va enable flag'lar (functions.py)
FAILED_RETRY_INTERVAL_SEC = _env_int('FAILED_RETRY_INTERVAL_SEC', 60, min_value=10, max_value=3600)
MONITOR_POOL_INTERVAL_SEC = _env_int('MONITOR_POOL_INTERVAL_SEC', 30, min_value=5, max_value=600)
ADJUST_POOL_INTERVAL_SEC = _env_int('ADJUST_POOL_INTERVAL_SEC', 60, min_value=5, max_value=600)
POOL_VALIDATION_INTERVAL_SEC = _env_int('POOL_VALIDATION_INTERVAL_SEC', 300, min_value=30, max_value=3600)
PERIODIC_SAVE_INTERVAL_SEC = _env_int('PERIODIC_SAVE_INTERVAL_SEC', 300, min_value=0, max_value=86400)  # 0=disable, 300=5min (elektr uzilish himoyasi: maksimal 5min yo'qotish, SSD umri 685 yil)
CLEANUP_EXPIRED_INTERVAL_SEC = _env_int('CLEANUP_EXPIRED_INTERVAL_SEC', 3600, min_value=300, max_value=86400)  # 1 soat

ENABLE_MONITOR_POOL = _env_bool('ENABLE_MONITOR_POOL', True)
ENABLE_ADJUST_POOL_SIZE = _env_bool('ENABLE_ADJUST_POOL_SIZE', True)
ENABLE_PERIODIC_POOL_VALIDATION = _env_bool('ENABLE_PERIODIC_POOL_VALIDATION', True)

# Worker xatolik bildirish uchun webhook (agar kerak bo'lsa)
ALERT_WEBHOOK_URL = os.environ.get('ALERT_WEBHOOK_URL')
ENABLE_ALERTS = os.environ.get('ENABLE_ALERTS', '1').lower() not in ('0', 'false', 'no')

# Admin panel uchun login/parol
ADMIN_USER = os.environ.get('ADMIN_USER', 'admin')
ADMIN_PASS = os.environ.get('ADMIN_PASS', 'admin')

# Local dish images (no internet needed)
# Put files like: images/123.jpg (where 123 is blud_id)
IMAGES_DIR = os.environ.get('IMAGES_DIR') or os.path.join(os.path.dirname(__file__), 'images')
try:
    os.makedirs(IMAGES_DIR, exist_ok=True)
except Exception:
    pass
