import fdb
import threading
import time
import signal
import atexit
import queue
import json
import uuid
import os
import logging
import subprocess
from typing import List, Optional
from datetime import datetime
from contextlib import contextmanager
from queue import Queue, Empty
from termcolor import colored

from config import (
    log_err, logger, ALERT_WEBHOOK_URL, ENABLE_ALERTS, DB_CONFIG, MAX_POOL_SIZE,
    STOL_RANGES, CACHED_DEPARTMENTS, CACHED_DEPARTMENTS_LOCK, CLOSED_DATE, CLOSED_DATE_CHECK,
    PENDING_FILE, MAX_CHECK_AGE_HOURS, MAX_FAILED_CHECKS,
    MAX_TERMO_QUEUE,
    FAILED_RETRY_INTERVAL_SEC,
    MONITOR_POOL_INTERVAL_SEC,
    ADJUST_POOL_INTERVAL_SEC,
    POOL_VALIDATION_INTERVAL_SEC,
    ENABLE_MONITOR_POOL,
    ENABLE_ADJUST_POOL_SIZE,
    ENABLE_PERIODIC_POOL_VALIDATION,
)

# ===============================
#      MA'LUMOTLAR BAZASI (CONNECTION POOL)
# =======================================================
class ConnectionPool:
    def __init__(self, maxsize=MAX_POOL_SIZE, db_config=None):
        self.maxsize = maxsize
        self.pool = Queue(maxsize)
        self.lock = threading.Lock()
        self.db_config = db_config
        self.total_created = 0  # Yaratilgan ulanishlar soni
        self.active_connections = set()  # Faol ulanishlar ID larini saqlash
        for _ in range(maxsize):
            conn = self._create_connection()
            self.pool.put(conn)

    def _create_connection(self):
        try:
            cfg = self.db_config if self.db_config is not None else DB_CONFIG
            conn = fdb.connect(**cfg)
            self.total_created += 1
            return conn
        except Exception as e:
            log_err(f"Ошибка создания соединения: {e}")
            raise

    def get_conn(self):
        try:
            conn = self.pool.get(timeout=5)
            with self.lock:
                self.active_connections.add(id(conn))
            return conn
        except Empty:
            log_err("В пуле нет свободных соединений. Ожидание...")
            # Pool to'lgan - kutamiz va qayta urinib ko'ramiz
            try:
                conn = self.pool.get(timeout=10)
                with self.lock:
                    self.active_connections.add(id(conn))
                return conn
            except Empty:
                log_err("Критическая ошибка: пул заблокирован!")
                raise Exception("Connection pool exhausted")
        except Exception as e:
            log_err(f"Ошибка получения соединения: {e}")
            raise

    def release_conn(self, conn):
        with self.lock:
            conn_id = id(conn)
            if conn_id in self.active_connections:
                self.active_connections.remove(conn_id)
            try:
                # Ulanishni tekshirish
                cur = conn.cursor()
                cur.execute("SELECT 1 FROM RDB$DATABASE")
                cur.fetchone()
                cur.close()
                # Agar ulanish faol bo'lsa, pool ga qaytarish
                self.pool.put(conn, timeout=1)
            except Exception as e:
                # Buzilgan ulanishni yopish va yangi yaratish
                log_err(f"Уланиш buzilgan, yangi yaratilmoqda: {e}")
                try:
                    conn.close()
                except Exception:
                    pass
                # Yangi ulanish yaratib pool ga qo'shish
                try:
                    new_conn = self._create_connection()
                    self.pool.put(new_conn, timeout=1)
                except Exception as e2:
                    log_err(f"Yangi ulanish yaratishda xatolik: {e2}")

    def close(self):
        while not self.pool.empty():
            conn = self.pool.get()
            conn.close()

    def warmup(self):
        for _ in range(self.pool.qsize()):
            try:
                conn = self.pool.get()
                try:
                    cur = conn.cursor()
                    cur.execute("SELECT 1 FROM RDB$DATABASE")
                    cur.fetchone()
                    cur.close()
                except Exception as e:
                    log_err(f"Warmup failed for connection: {e}")
                    try:
                        conn.close()
                    except Exception:
                        pass
                    conn = self._create_connection()
                finally:
                    self.pool.put(conn)
            except Exception as e:
                log_err(f"Warmup pool iteration error: {e}")

    def stats(self):
        with self.lock:
            free = self.pool.qsize()
            in_use = len(self.active_connections)
            total = free + in_use
            return {"total": total, "free": free, "in_use": in_use}

# Global pool (umumiy ulanishlar hovuzi)
pool = None

def init_pool(config=None, maxsize=None):
    global pool
    if maxsize is None:
        maxsize = MAX_POOL_SIZE
    cfg = config if config is not None else DB_CONFIG
    if pool is not None:
        try:
            pool.close()
        except Exception:
            pass
    pool = ConnectionPool(maxsize=maxsize, db_config=cfg)

def get_pool_status():
    if pool is None:
        return 0
    try:
        return pool.pool.qsize()
    except Exception:
        return 0

def get_pool_stats():
    if pool is None:
        return {"total": 0, "free": 0, "in_use": 0}
    return pool.stats()

def resize_pool(new_size):
    global pool
    if pool is None:
        return
    if new_size > pool.maxsize:
        for _ in range(new_size - pool.maxsize):
            pool.pool.put(pool._create_connection())
    elif new_size < pool.maxsize:
        for _ in range(pool.maxsize - new_size):
            try:
                conn = pool.pool.get_nowait()
                conn.close()
            except Exception:
                break
    pool.maxsize = new_size

def validate_pool_connections():
    if pool is None:
        return
    for _ in range(pool.pool.qsize()):
        try:
            conn = pool.pool.get()
        except Exception:
            break
        try:
            cur = conn.cursor()
            cur.execute("SELECT 1 FROM RDB$DATABASE")
            cur.fetchone()
            cur.close()
        except Exception as e:
            log_err(f"Noto'g'ri ulanish: {e}")
            try:
                conn.close()
            except Exception:
                pass
            try:
                conn = pool._create_connection()
            except Exception as e2:
                log_err(f"Failed to recreate connection: {e2}")
                conn = None
        finally:
            if conn is not None:
                pool.pool.put(conn)

def reset_pool():
    init_pool(None, maxsize=MAX_POOL_SIZE)

# ===============================
#      MA'LUMOTLAR BAZASI YORDAMCHILARI
# =================================================
def rows_to_dict(rows, columns):
    return [{c: r[i] for i, c in enumerate(columns)} for r in rows]

@contextmanager
def get_db():
    if pool is None:
        raise RuntimeError("Connection pool is not initialized. Call init_pool() before using the DB.")
    conn = pool.get_conn()
    cur = conn.cursor()
    try:
        yield cur, conn
        conn.commit()
    except:
        conn.rollback()
        raise
    finally:
        try:
            cur.close()
        except Exception:
            pass
        try:
            pool.release_conn(conn)
        except Exception:
            try:
                conn.close()
            except Exception:
                pass

def execute_query(query, params=None):
    with get_db() as (cur, conn):
        cur.execute(query, params or [])
        return cur.fetchall()

# ===============================
#      BIZNES LOGIKA
# ===============================
def get_stol_name(stol_id: int, tabs=True) -> str:
    if stol_id == 0:
        return "С Собой !" if tabs else "С собой"
    for min_id, max_id, p_tabs, p_clean, offset in STOL_RANGES:
        if min_id <= stol_id <= max_id:
            return f"{p_tabs if tabs else p_clean}{stol_id - offset}"
    return f"Stol № {stol_id}"

def check_user(uid, cur=None):
    query = "SELECT ISACTIVE FROM TUSERS WHERE USERID=?"
    if cur is None:
        result = execute_query(query, (uid,))
        return result and result[0][0] == 1
    cur.execute(query, (uid,))
    row = cur.fetchone()
    return bool(row and row[0] == 1)

def get_departments(cur=None):
    global CACHED_DEPARTMENTS, CACHED_DEPARTMENTS_LOCK
    with CACHED_DEPARTMENTS_LOCK:
        if not CACHED_DEPARTMENTS:
            query = "SELECT * FROM TOTDELS WHERE OTDELID>0 AND OTDELID<11 ORDER BY OTDELID"
            if cur is None:
                CACHED_DEPARTMENTS = execute_query(query)
            else:
                cur.execute(query)
                CACHED_DEPARTMENTS = cur.fetchall()
    return CACHED_DEPARTMENTS

def get_meals_dict(cur, bludids):
    if not bludids: return {}
    cur.execute(f"SELECT BLUDID,OTDELID,NAIM,PRICE FROM TBLUDS WHERE BLUDID IN ({','.join(['?']*len(bludids))})", bludids)
    return {r[0]: r for r in cur.fetchall()}

def process_order(cur, orders, meals_dict, order_id, user_id):
    values = []
    for o in orders:
        try:
            m = meals_dict.get(int(o.idblud))
            if m:
                values.append([order_id, o.idblud, o.kolvo, m[3], user_id, o.coment, m[1], m[2]])
        except Exception as e:
            log_err(f"Ошибка при обработке заказа: {e}")
    if values:
        cur.executemany("INSERT INTO TMOVES (ALLORDERID,BLUDID,KOLVO2,PRICE,SUSERID,COMENT) VALUES (?,?,?,?,?,?)",
                       [(v[0],v[1],v[2],v[3],v[4],v[5]) for v in values])
    return values

# ===============================
#      KUTILAYOTGAN CHEKLAR
# ====================================
def get_check_id(data):
    uid = data.get('_uid')
    if uid:
        return uid
    return f"{data.get('schet_number', '')}_{data.get('otdel_name', '')}"

def is_check_expired(data):
    if not data or not isinstance(data, dict):
        return True
    created = data.get('_created')
    if not created:
        return False  # Yaratilish vaqti yo'q = pending worker logikasi uchun haqiqiy deb hisoblanadi
    try:
        created_dt = datetime.fromisoformat(created)
        age_hours = (datetime.now() - created_dt).total_seconds() / 3600
        return age_hours > MAX_CHECK_AGE_HOURS
    except:
        return True

def load_pending_checks(TERMO_QUEUE, FAILED_QUEUE=None):
    if os.path.exists(PENDING_FILE):
        try:
            with open(PENDING_FILE, 'r', encoding='utf-8') as f:
                checks = json.load(f)
            valid = [c for c in checks if isinstance(c, dict) and not is_check_expired(c)]
            expired = len(checks) - len(valid)
            if valid:
                for check in valid:
                    try:
                        TERMO_QUEUE.put_nowait(check)
                    except queue.Full:
                        if FAILED_QUEUE is not None and FAILED_QUEUE.qsize() < MAX_FAILED_CHECKS:
                            log_err(f"TERMO_QUEUE to'ldi (startup); chek FAILED ga o'tkazildi: schet={check.get('schet_number')} otdel={check.get('otdel_name')}")
                            FAILED_QUEUE.put(check)
                        else:
                            log_err(f"TERMO_QUEUE to'ldi (startup); chek yo'qotildi: schet={check.get('schet_number')} otdel={check.get('otdel_name')}")
            if expired:
                os.remove(PENDING_FILE)
        except Exception as e:
            log_err(f"Ошибка загрузки отложенных чеков: {e}")
            try:
                os.remove(PENDING_FILE)
            except Exception as ex:
                log_err(f"Ошибка удаления файла отложенных чеков: {ex}")

def save_pending_checks(TERMO_QUEUE, FAILED_QUEUE):
    """
    Pending cheklar ni disk ga saqlash (backup).
    MUHIM: Cheklar RAM da qoladi (non-destructive snapshot).
    """
    pending = []
    seen = set()

    def _snapshot_queue(q, q_name: str):
        """Queue snapshot (non-destructive read - cheklar qaytadan queue ga qo'yiladi)"""
        temp = []
        
        # 1. Queue dan barcha cheklar ni olish
        while True:
            try:
                check = q.get_nowait()
                temp.append(check)
            except queue.Empty:
                break
            except Exception as e:
                log_err(f"Snapshot error {q_name}: {e}")
                break

        # 2. Filter va qaytadan qo'yish
        for check in temp:
            try:
                if is_check_expired(check):
                    continue  # Eski cheklar ni qaytarmaslik
                
                uid = get_check_id(check) if isinstance(check, dict) else None
                if uid and uid not in seen:
                    pending.append(check)
                    seen.add(uid)
                
                # 3. MUHIM: Qaytadan queue ga qo'yish (RAM da saqlanadi)
                try:
                    q.put_nowait(check)
                except queue.Full:
                    # Queue to'lgan - chek disk ga saqlanadi, RAM da yo'q
                    log_err(f"Queue to'ldi during snapshot: {q_name}, chek faqat disk ga saqlandi")
            except Exception as e:
                log_err(f"Error processing check in snapshot: {e}")

    # Save both: unprinted (TERMO_QUEUE) and failed (FAILED_QUEUE)
    _snapshot_queue(TERMO_QUEUE, 'TERMO_QUEUE')
    _snapshot_queue(FAILED_QUEUE, 'FAILED_QUEUE')

    if pending:
        try:
            with open(PENDING_FILE, 'w', encoding='utf-8') as f:
                json.dump(pending, f, ensure_ascii=False)
            logger.info(f'{len(pending)} чек(ов) сохранено (backup)')
        except Exception as e:
            log_err(f"Ошибка сохранения отложенных чеков: {e}")
            logger.error(f"Ошибка сохранения отложенных чеков: {e}")

# ===============================
#         WORKER THREADLAR
# ===================================
PRINT_QUEUE = queue.Queue()
TERMO_QUEUE = queue.Queue(maxsize=MAX_TERMO_QUEUE)
FAILED_QUEUE = queue.Queue(maxsize=MAX_FAILED_CHECKS)  # Bounded queue (RAM overflow himoyasi)
SHUTDOWN_EVENT = threading.Event()
SHUTDOWN_DONE = False
SHUTDOWN_LOCK = threading.Lock()
WORKER_HEALTH = {
    'print_worker': True,
    'termo_worker': True,
    'retry_failed_worker': True
}

def now():
    return datetime.now().strftime("%H:%M:%S")
def now_full():
    return datetime.now().strftime("%d.%m.%Y %H:%M:%S")

def print_worker():
    """Mijoz cheki uchun worker"""
    from rinter import print_termo as send_print_impl
    while not SHUTDOWN_EVENT.is_set():
        try:
            job = PRINT_QUEUE.get(timeout=1)
            if job:
                try:
                    if isinstance(job, dict):
                        send_print_impl(job)
                    elif isinstance(job, (list, tuple)) and len(job) == 1 and isinstance(job[0], dict):
                        send_print_impl(job[0])
                    else:
                        send_print_impl(*job)
                except TypeError:
                    send_print_impl(job)
            try: PRINT_QUEUE.task_done()
            except: pass
        except queue.Empty:
            continue
        except Exception as e:
            log_err(f"print_worker unexpected error: {e}")
            WORKER_HEALTH['print_worker'] = False
            continue

def termo_worker():
    """Termo (oshxona) cheki uchun worker - 3 urinish, keyin FAILED ga"""
    from rinter import print_termo
    while not SHUTDOWN_EVENT.is_set():
        data = None
        try:
            data = TERMO_QUEUE.get(timeout=1)
        except queue.Empty:
            continue
        except:
            continue
        if not data or not isinstance(data, dict):
            try: TERMO_QUEUE.task_done()
            except: pass
            continue
        if is_check_expired(data):
            try: TERMO_QUEUE.task_done()
            except: pass
            continue
        try:
            schet = data.get('schet_number', '?')
            otdel = data.get('otdel_name', '?')
            printed = False
            for attempt in range(1, 4):
                if SHUTDOWN_EVENT.is_set():
                    FAILED_QUEUE.put(data)
                    break
                try:
                    result = print_termo(data)
                    if result:
                        printed = True
                        break
                except Exception as e:
                    log_err(f"Термо #{schet} ошибка: {e}")
                if attempt < 3:
                    log_err(f"Термо #{schet} ({otdel}) - попытка {attempt}/3")
                    time.sleep(3)
            if not printed and not SHUTDOWN_EVENT.is_set():
                if FAILED_QUEUE.qsize() < MAX_FAILED_CHECKS:
                    log_err(f"Термо #{schet} ({otdel}) - перемещено в FAILED")
                    FAILED_QUEUE.put(data)
                else:
                    log_err(f"Термо #{schet} - FAILED заполнен, чек утерян!")
        except Exception as e:
            log_err(f"termo_worker xато: {e}")
            WORKER_HEALTH['termo_worker'] = False
            if data and FAILED_QUEUE.qsize() < MAX_FAILED_CHECKS:
                FAILED_QUEUE.put(data)
            time.sleep(1)
        finally:
            try: TERMO_QUEUE.task_done()
            except: pass

def retry_failed_worker():
    """FAILED cheklarni qayta urinish (interval config.py orqali)"""
    while not SHUTDOWN_EVENT.is_set():
        # Event wait: shutdown bo'lsa darhol chiqadi, bo'lmasa intervalni kutadi
        if SHUTDOWN_EVENT.wait(timeout=FAILED_RETRY_INTERVAL_SEC):
            return
        if SHUTDOWN_EVENT.is_set():
            return
        try:
            count = FAILED_QUEUE.qsize()
            if count > 0:
                valid_checks = []
                for _ in range(count):
                    if SHUTDOWN_EVENT.is_set():
                        return
                    try:
                        check = FAILED_QUEUE.get_nowait()
                        if not is_check_expired(check):
                            valid_checks.append(check)
                    except queue.Empty:
                        break
                if valid_checks:
                    print(colored(f'{len(valid_checks)} чек(ов) повторно отправляется...', 'yellow'))
                    for check in valid_checks:
                        TERMO_QUEUE.put(check)
        except Exception as e:
            log_err(f'retry_failed_worker error: {e}')
            WORKER_HEALTH['retry_failed_worker'] = False

def graceful_shutdown(signum=None, frame=None):
    global SHUTDOWN_DONE
    with SHUTDOWN_LOCK:
        if SHUTDOWN_DONE:
            return
        SHUTDOWN_DONE = True
    SHUTDOWN_EVENT.set()
    time.sleep(5)  # 5s wait for workers to finish (was 2s - too fast)
    save_pending_checks(TERMO_QUEUE, FAILED_QUEUE)

def print_jobs(departments, values, table_id, order_id, opened, username):
    """Termo cheklar navbatga qo'shiladi (asinxron)"""
    stol = get_stol_name(table_id)

    def _safe_float(x, default: float = 0.0) -> float:
        try:
            if x is None:
                return default
            s = str(x).strip().replace(',', '.')
            return float(s)
        except Exception:
            return default

    def _safe_int(x, default: int = 0) -> int:
        try:
            return int(x)
        except Exception:
            return default

    for d in departments:
        items = []
        for v in values:
            if str(d[0]) == str(v[6]):
                qty = _safe_float(v[2], default=0.0)
                item = {
                    "otkaz": "------ОТКАЗ!------" if qty < 0 else "",
                    "name": v[7],
                    "count": "*  " + str(v[2]),
                    "comment": v[5] if v[5] and v[5].strip().lower() not in ["", "empty"] else ""
                }
                items.append(item)
        if items:
            payload = {
                "_uid": str(uuid.uuid4()),
                "_created": datetime.now().isoformat(),
                "otdel_name": d[1], "stol_number": stol, "schet_number": str(order_id),
                "order_time": opened, "username": username, "prr": _safe_int(d[2], 0), "orders": items
            }
            try:
                TERMO_QUEUE.put_nowait(payload)
            except queue.Full:
                # TERMO to'ldi - FAILED ga o'tkazish
                if FAILED_QUEUE.qsize() >= MAX_FAILED_CHECKS:
                    # FAILED ham to'lmoqda → darhol disk ga saqlash va yarmini tozalash
                    try:
                        save_pending_checks(queue.Queue(), FAILED_QUEUE)
                        # FAILED_QUEUE ni yarmini tozalash (RAM bo'shatish)
                        cleared = 0
                        target_clear = MAX_FAILED_CHECKS // 2
                        while cleared < target_clear:
                            try:
                                FAILED_QUEUE.get_nowait()
                                FAILED_QUEUE.task_done()
                                cleared += 1
                            except (queue.Empty, ValueError):
                                break
                        log_err(f"FAILED to'ldi: {cleared} chek disk ga saqlandi va RAM dan tozalandi")
                    except Exception as e:
                        log_err(f"Disk overflow save error: {e}")
                
                # FAILED ga qo'shish
                try:
                    FAILED_QUEUE.put_nowait(payload)
                except queue.Full:
                    # Hali ham to'lsa (unlikely after cleanup)
                    log_err(f"CRITICAL: FAILED full after cleanup, chek faqat disk ga saqlandi: schet={order_id} otdel={d[1]}")

def get_worker_health():
    return WORKER_HEALTH

def monitor_pool():
    while not SHUTDOWN_EVENT.is_set():
        try:
            pool_status = get_pool_status()
        except Exception as e:
            log_err(f"Ошибка мониторинга пула: {e}")
        time.sleep(MONITOR_POOL_INTERVAL_SEC)

def adjust_pool_size_based_on_load():
    while not SHUTDOWN_EVENT.is_set():
        try:
            current_load = TERMO_QUEUE.qsize() + FAILED_QUEUE.qsize()
            if current_load > 50:
                resize_pool(20)
            elif current_load < 10:
                resize_pool(5)
            time.sleep(ADJUST_POOL_INTERVAL_SEC)
        except Exception as e:
            log_err(f"Ошибка настройки размера пула: {e}")

def periodic_pool_validation():
    while not SHUTDOWN_EVENT.is_set():
        try:
            validate_pool_connections()
            time.sleep(POOL_VALIDATION_INTERVAL_SEC)
        except Exception as e:
            log_err(f"Ошибка проверки пула: {e}")

def periodic_save_worker():
    """Har 5 minutda pending cheklar ni disk ga yozish (elektr uzilishdan himoya, SSD-safe)"""
    from config import PERIODIC_SAVE_INTERVAL_SEC
    if PERIODIC_SAVE_INTERVAL_SEC <= 0:
        return  # Disabled
    while not SHUTDOWN_EVENT.is_set():
        if SHUTDOWN_EVENT.wait(timeout=PERIODIC_SAVE_INTERVAL_SEC):
            return
        try:
            save_pending_checks(TERMO_QUEUE, FAILED_QUEUE)
        except Exception as e:
            log_err(f"Periodic save error: {e}")

def cleanup_expired_worker():
    """Har soatda 24 soatdan eski cheklar ni RAM dan o'chirish (memory leak oldini olish)"""
    from config import CLEANUP_EXPIRED_INTERVAL_SEC
    while not SHUTDOWN_EVENT.is_set():
        if SHUTDOWN_EVENT.wait(timeout=CLEANUP_EXPIRED_INTERVAL_SEC):
            return
        try:
            cleaned = 0
            temp_queue = queue.Queue()
            
            # FAILED_QUEUE dan eski cheklar ni o'chirish
            while True:
                try:
                    check = FAILED_QUEUE.get_nowait()
                    if not is_check_expired(check):
                        temp_queue.put(check)  # Yaxshi cheklar ni qaytarish
                    else:
                        cleaned += 1  # Eski cheklar DROP
                except queue.Empty:
                    break
            
            # Temp dan FAILED ga qaytarish
            while not temp_queue.empty():
                try:
                    FAILED_QUEUE.put_nowait(temp_queue.get())
                except queue.Full:
                    break
            
            if cleaned > 0:
                logger.info(f"24h cleanup: {cleaned} ta eski chek o'chirildi")
        except Exception as e:
            log_err(f"Cleanup expired error: {e}")

# ===============================
#   SUPERVISOR VA ISHGA TUSHIRISH
# ========================================
def supervisor_wrapper(descriptor):
    name = descriptor.get('name')
    target = descriptor.get('target')
    args = descriptor.get('args', ()) or ()
    kwargs = descriptor.get('kwargs', {}) or {}
    restart_limit = descriptor.get('restart_limit', 5)
    backoff_base = descriptor.get('backoff_base', 1.0)
    telemetry = descriptor.setdefault('telemetry', {
        'last_start': None,
        'fail_count': 0,
        'restart_count': 0,
        'last_failure_time': None,
    })
    while not SHUTDOWN_EVENT.is_set():
        try:
            telemetry['last_start'] = time.time()
            telemetry['restart_count'] += 1
            target(*args, **kwargs)
            telemetry['fail_count'] = 0
            break
        except Exception as e:
            telemetry['fail_count'] += 1
            telemetry['last_failure_time'] = time.time()
            log_err(f"Worker {name} failed: {e}")
            if telemetry['fail_count'] >= restart_limit:
                log_err(f"Worker {name} reached restart limit ({restart_limit}), giving up")
                try:
                    if ALERT_WEBHOOK_URL and ENABLE_ALERTS:
                        import json, urllib.request
                        payload = {'worker': name, 'restart_limit': restart_limit, 'telemetry': telemetry}
                        data = json.dumps(payload).encode('utf-8')
                        req = urllib.request.Request(ALERT_WEBHOOK_URL, data=data, headers={'Content-Type': 'application/json'})
                        urllib.request.urlopen(req, timeout=5)
                except Exception:
                    pass
                break
            delay = backoff_base * (2 ** (telemetry['fail_count'] - 1))
            time.sleep(min(delay, 60))

def start_worker_descriptor(descriptor):
    t = threading.Thread(target=supervisor_wrapper, args=(descriptor,), daemon=True, name=descriptor.get('name'))
    t.start()
    return t

def register_signal_handlers():
    def _install(sig):
        try:
            previous = signal.getsignal(sig)

            def _signal_handler(signum, frame):
                try:
                    graceful_shutdown(signum, frame)
                except Exception:
                    # Never crash inside a signal handler
                    pass

                # Chain to previous handler so Uvicorn/Python can stop the server.
                try:
                    if callable(previous) and previous is not _signal_handler:
                        return previous(signum, frame)
                    if previous == signal.SIG_DFL and signum == signal.SIGINT:
                        raise KeyboardInterrupt
                except KeyboardInterrupt:
                    raise
                except Exception:
                    pass

            signal.signal(sig, _signal_handler)
        except Exception:
            pass

    _install(signal.SIGINT)
    try:
        _install(signal.SIGTERM)
    except Exception:
        pass

def timing_middleware_factory():
    async def timing_middleware(request, call_next):
        resp = await call_next(request)
        return resp
    return timing_middleware

def register_middleware(app):
    app.middleware('http')(timing_middleware_factory())

def register_startup_handlers(app):
    def _startup():
        entries = startup_tasks()
        app.state.worker_entries = entries
    app.add_event_handler('startup', _startup)
    app.add_event_handler('shutdown', shutdown_tasks)

def _now():
    return time.strftime("%H:%M:%S")

def startup_tasks():
    try:
        try:
            from startup_profiler import mark
        except Exception:
            def mark(_label: str) -> None:
                return

        mark("functions.startup_tasks: enter")
        mark("functions.startup_tasks: before console setup")
        try:
            import importlib
            win32api = importlib.import_module('win32api')
            win32api.SetConsoleTitle('Сервер')
            os.system('cls')
        except Exception:
            pass
        mark("functions.startup_tasks: after console setup")
        logging.getLogger("uvicorn.error").disabled = True
        logging.getLogger("uvicorn.access").disabled = True
        mark("functions.startup_tasks: before banner")
        print(colored(f'Сервер запущен  {_now()}', 'green'))

        mark("functions.startup_tasks: after banner")
        init_pool(DB_CONFIG, maxsize=MAX_POOL_SIZE)
        mark("functions.startup_tasks: after init_pool")
        load_pending_checks(TERMO_QUEUE, FAILED_QUEUE)
        mark("functions.startup_tasks: after load_pending_checks")
        validate_pool_connections()
        mark("functions.startup_tasks: after validate_pool_connections")
        resize_pool(MAX_POOL_SIZE)
        mark("functions.startup_tasks: after resize_pool")
        if pool is not None:
            pool.warmup()
        mark("functions.startup_tasks: after pool.warmup")
        worker_descriptors = [
            {'name': 'print_worker', 'target': print_worker, 'args': (), 'kwargs': {}, 'restart_limit': 5, 'backoff_base': 1.0},
            {'name': 'termo_worker', 'target': termo_worker, 'args': (), 'kwargs': {}, 'restart_limit': 5, 'backoff_base': 1.0},
            {'name': 'retry_failed_worker', 'target': retry_failed_worker, 'args': (), 'kwargs': {}, 'restart_limit': 5, 'backoff_base': 1.0},
            {'name': 'periodic_save_worker', 'target': periodic_save_worker, 'args': (), 'kwargs': {}, 'restart_limit': 3, 'backoff_base': 2.0},
            {'name': 'cleanup_expired_worker', 'target': cleanup_expired_worker, 'args': (), 'kwargs': {}, 'restart_limit': 3, 'backoff_base': 2.0},
        ]
        worker_entries = []
        for d in worker_descriptors:
            t = start_worker_descriptor(d)
            worker_entries.append({'descriptor': d, 'thread': t})
            mark(f"functions.startup_tasks: started {d.get('name')}")
        if ENABLE_MONITOR_POOL:
            start_worker_descriptor({'name':'monitor_pool','target':monitor_pool,'args':(),'kwargs':{},'restart_limit':3,'backoff_base':1.0})
            mark("functions.startup_tasks: started monitor_pool")
        if ENABLE_ADJUST_POOL_SIZE:
            start_worker_descriptor({'name':'adjust_pool_size','target':adjust_pool_size_based_on_load,'args':(),'kwargs':{},'restart_limit':3,'backoff_base':1.0})
            mark("functions.startup_tasks: started adjust_pool_size")
        if ENABLE_PERIODIC_POOL_VALIDATION:
            start_worker_descriptor({'name':'periodic_pool_validation','target':periodic_pool_validation,'args':(),'kwargs':{},'restart_limit':3,'backoff_base':1.0})
            mark("functions.startup_tasks: started periodic_pool_validation")
        mark("functions.startup_tasks: exit")
        return worker_entries
    except Exception as e:
        log_err(f"Ошибка в startup: {e}")
        return []

def shutdown_tasks():
    try:
        graceful_shutdown()
    except Exception as e:
        log_err(f"Ошибка graceful_shutdown: {e}")
    try:
        if pool is not None:
            try:
                pool.close()
            except Exception as e:
                log_err(f"Ошибка закрытия пула: {e}")
    except Exception as e:
        log_err(f"Ошибка в on_shutdown: {e}")
    try:
        save_pending_checks(TERMO_QUEUE, FAILED_QUEUE)
    except Exception as e:
        log_err(f"Ошибка сохранения ожидающих чеков: {e}")


# =============================== #
#      ADB REVERSE SETUP          # 
# =============================== #

def _unescape_android_local_properties_path(value: str) -> str:
    # Example in local.properties: D\:\\Android\\Sdk
    # Unescape \\: -> : and \\\\ -> \\
    return value.replace('\\:', ':').replace('\\\\', '\\')


def _find_adb_executable() -> Optional[str]:
    # 1) explicit env override
    adb_env = os.environ.get('ADB_PATH')
    if adb_env and os.path.exists(adb_env):
        return adb_env

    # 2) in PATH
    try:
        r = subprocess.run(['adb', 'version'], capture_output=True, text=True)
        if r.returncode == 0:
            return 'adb'
    except Exception:
        pass

    # 3) from apk/local.properties sdk.dir
    repo_root = os.path.dirname(__file__)
    local_props_path = os.path.join(repo_root, 'apk', 'local.properties')
    if os.path.exists(local_props_path):
        try:
            with open(local_props_path, 'r', encoding='utf-8', errors='ignore') as f:
                for raw in f:
                    line = raw.strip()
                    if not line or line.startswith('#'):
                        continue
                    if line.startswith('sdk.dir='):
                        sdk_dir = _unescape_android_local_properties_path(line[len('sdk.dir='):].strip())
                        adb_exe = os.path.join(sdk_dir, 'platform-tools', 'adb.exe')
                        if os.path.exists(adb_exe):
                            return adb_exe
        except Exception:
            pass

    return None


def _adb_run(adb: str, args: List[str], timeout: float = 2.0) -> subprocess.CompletedProcess:
    return subprocess.run([adb, *args], capture_output=True, text=True, timeout=timeout)


def _adb_list_devices(adb: str) -> List[str]:
    try:
        r = _adb_run(adb, ['devices'], timeout=2.0)
    except Exception:
        return []
    if r.returncode != 0:
        return []
    devices: List[str] = []
    for line in (r.stdout or '').splitlines():
        line = line.strip()
        if not line or line.lower().startswith('list of devices'):
            continue
        parts = line.split()
        if len(parts) >= 2 and parts[1] == 'device':
            devices.append(parts[0])
    return devices


def _adb_try_connect_common_ports(adb: str) -> None:
    # Best-effort: common emulator ports (LDPlayer varies by config)
    for port in (5555, 5557, 5559, 5561, 62001):
        try:
            _adb_run(adb, ['connect', f'127.0.0.1:{port}'], timeout=0.5)
        except Exception:
            pass


def setup_adb_reverse_if_enabled(port: int) -> None:
    """Optionally set up `adb reverse tcp:port tcp:port` for emulator testing.

    Enabled only when env var `ADB_REVERSE` (or `EMULATOR`) is explicitly set.
    Values:
    - `1|true|yes|on`: enable
    - `auto`: enable + try common ports once
    - `0|false|no|off`: disable
    Optional env vars:
    - `ADB_PATH`: full path to adb.exe
    - `ADB_DEVICE`: preferred device serial
    """

    raw = os.environ.get('ADB_REVERSE')
    if raw is None:
        raw = os.environ.get('EMULATOR')

    # Default: disabled (server startup must be fast in production).
    if raw is None:
        return

    mode = str(raw).strip().lower()
    if mode in ('0', 'false', 'no', 'off', ''):
        return
    if mode not in ('auto', '1', 'true', 'yes', 'on'):
        # Unknown value: treat as disabled for safety
        return

    adb = _find_adb_executable()
    if not adb:
        print('[adb] adb not found; skipping reverse. Set ADB_PATH or Android SDK in apk/local.properties.')
        return

    devices = _adb_list_devices(adb)
    if not devices and mode == 'auto':
        # AUTO mode: try common ports once to make LDPlayer/emu attach easier
        _adb_try_connect_common_ports(adb)
        devices = _adb_list_devices(adb)

    if not devices:
        # In AUTO mode this is normal when no emulator is running
        return

    preferred = (os.environ.get('ADB_DEVICE') or '').strip()
    device = preferred if preferred in devices else devices[0]
    if preferred and device != preferred:
        print(f"[adb] ADB_DEVICE='{preferred}' not found; using '{device}'.")

    try:
        r = _adb_run(adb, ['-s', device, 'reverse', f'tcp:{port}', f'tcp:{port}'], timeout=2.0)
    except Exception as e:
        print(f"[adb] reverse failed: {e}")
        return
    if r.returncode != 0:
        msg = (r.stderr or r.stdout or '').strip()
        print(f"[adb] reverse failed: {msg}")
        return

    print(f"[adb] reverse ready on {device}: tcp:{port} -> tcp:{port}")





__all__ = [
    'supervisor_wrapper', 'start_worker_descriptor', 'register_signal_handlers',
    'register_middleware', 'register_startup_handlers',
    'setup_adb_reverse_if_enabled',
    'get_db', 'rows_to_dict', 'execute_query',
    'get_stol_name', 'check_user', 'get_departments', 'get_meals_dict', 'process_order',
    'load_pending_checks', 'save_pending_checks', 'get_check_id', 'is_check_expired',
    'PRINT_QUEUE', 'TERMO_QUEUE', 'FAILED_QUEUE', 'SHUTDOWN_EVENT',
    'print_worker', 'termo_worker', 'retry_failed_worker', 'get_worker_health', 'print_jobs',
    'init_pool', 'get_pool_status', 'get_pool_stats', 'resize_pool', 'validate_pool_connections',
]
