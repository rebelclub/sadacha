from fastapi import Request, APIRouter, HTTPException, Query, BackgroundTasks, Depends, status, UploadFile, File
from fastapi.responses import JSONResponse, FileResponse
from fastapi.security import HTTPBasic, HTTPBasicCredentials
from pydantic import BaseModel
from typing import List, Optional
from datetime import datetime
from termcolor import colored
import asyncio
import httpx
import anyio
import time
import threading
import secrets
import shutil
import os

from functions import (
    get_db, rows_to_dict, get_departments, check_user, get_meals_dict, 
    process_order,
    get_worker_health, print_jobs
)
from config import (
    STOL_RANGES,
    CLOSED_DATE,
    CLOSED_DATE_CHECK,
    logger,
    log_err,
    ADMIN_USER,
    ADMIN_PASS,
    IMAGES_DIR,
    REQUEST_CACHE_TTL,
    REQUEST_CACHE_MAX_SIZE,
    REQUEST_CACHE_CLEANUP_INTERVAL,
    REQUEST_LOCKS_TTL,
    REQUEST_LOCKS_MAX,
    REQUEST_LOCKS_CLEANUP_INTERVAL,
)


def _find_blud_image_path(blud_id: int) -> Optional[str]:
    # Allowed extensions in priority order
    exts = ('.jpg', '.jpeg', '.png', '.webp')
    base = str(int(blud_id))
    for ext in exts:
        p = os.path.join(IMAGES_DIR, base + ext)
        if os.path.isfile(p):
            return p
    return None

def now_full():
    """To'liq sana va vaqt (dd.mm.yyyy hh:mm:ss)"""
    return datetime.now().strftime("%d.%m.%Y %H:%M:%S")

def log(msg: str):
    """Xabarni chap tomonga, vaqtni o'ng tomonga joylashtirish"""
    timestamp = datetime.now().strftime("%d.%m.%y  %H:%M:%S")
    try:
        terminal_width = shutil.get_terminal_size((80, 20)).columns
    except:
        terminal_width = 80
    
    total_len = len(msg) + len(timestamp)
    if total_len + 2 < terminal_width:
        spacing = ' ' * (terminal_width - total_len - 2)
        output = f'{msg}{spacing}{timestamp}'
    else:
        output = f'{msg}  {timestamp}'
    
    print(colored(output, 'blue'))

# Dublikat so'rovlarni blokirovka qilish uchun cache (request_id -> response)
REQUEST_CACHE = {}  # {request_id: (response, timestamp)}
REQUEST_CACHE_LOCK = threading.Lock()
CACHE_TTL = REQUEST_CACHE_TTL
MAX_CACHE_SIZE = REQUEST_CACHE_MAX_SIZE  # request_id cache limit (RAM oshib ketmasligi uchun)
LAST_CACHE_CLEANUP = time.time()

# Per-request_id lock (concurrency-safe dedupe, RAM-only)
REQUEST_LOCKS = {}  # {request_id: (asyncio.Lock, last_used_ts)}
REQUEST_LOCKS_LOCK = threading.Lock()
LOCK_TTL = REQUEST_LOCKS_TTL
MAX_LOCKS = REQUEST_LOCKS_MAX
LAST_LOCK_CLEANUP = time.time()


class _NullAsyncContext:
    async def __aenter__(self):
        return None

    async def __aexit__(self, exc_type, exc, tb):
        return False


_NULL_ASYNC_CONTEXT = _NullAsyncContext()


def _cleanup_request_locks(force: bool = False):
    """Remove old/unused request_id locks to avoid RAM growth."""
    global LAST_LOCK_CLEANUP
    now = time.time()
    if not force and (now - LAST_LOCK_CLEANUP) < REQUEST_LOCKS_CLEANUP_INTERVAL:
        return
    with REQUEST_LOCKS_LOCK:
        # TTL eviction
        expired = [
            rid for rid, (lock, ts) in REQUEST_LOCKS.items()
            if (now - ts) > LOCK_TTL and not lock.locked()
        ]
        for rid in expired:
            REQUEST_LOCKS.pop(rid, None)

        # Hard cap eviction (oldest unlocked)
        if len(REQUEST_LOCKS) > MAX_LOCKS:
            overflow = len(REQUEST_LOCKS) - MAX_LOCKS
            candidates = [
                (rid, ts) for rid, (lock, ts) in REQUEST_LOCKS.items()
                if not lock.locked()
            ]
            candidates.sort(key=lambda x: x[1])
            for rid, _ in candidates[:overflow]:
                REQUEST_LOCKS.pop(rid, None)

        LAST_LOCK_CLEANUP = now


def _get_request_lock(request_id: str) -> asyncio.Lock:
    """Get (or create) an asyncio.Lock for a request_id."""
    _cleanup_request_locks()
    now = time.time()
    with REQUEST_LOCKS_LOCK:
        entry = REQUEST_LOCKS.get(request_id)
        if entry is None:
            lock = asyncio.Lock()
        else:
            lock = entry[0]
        REQUEST_LOCKS[request_id] = (lock, now)
        if len(REQUEST_LOCKS) > (MAX_LOCKS * 2):
            # emergency cleanup if something goes wild
            _cleanup_request_locks(force=True)
    return lock


def _request_lock_ctx(request_id: Optional[str]):
    if not request_id:
        return _NULL_ASYNC_CONTEXT
    return _get_request_lock(request_id)

def cleanup_cache():
    """Eski cache larni tozalash (har 1 daqiqada)"""
    global LAST_CACHE_CLEANUP
    current_time = time.time()
    if current_time - LAST_CACHE_CLEANUP < REQUEST_CACHE_CLEANUP_INTERVAL:
        return
    
    with REQUEST_CACHE_LOCK:
        expired_keys = [k for k, (_, ts) in REQUEST_CACHE.items() if current_time - ts > CACHE_TTL]
        for k in expired_keys:
            del REQUEST_CACHE[k]
        LAST_CACHE_CLEANUP = current_time
        # Dedupe path'ida konsolga INFO chiqarmaymiz (talab bo'yicha).

def get_cached_response(request_id: str):
    """Cache dan javobni olish"""
    if not request_id:
        return None
    cleanup_cache()  # Har safar cache ni tozalash
    with REQUEST_CACHE_LOCK:
        if request_id in REQUEST_CACHE:
            response, timestamp = REQUEST_CACHE[request_id]
            if time.time() - timestamp < CACHE_TTL:
                return response
            else:
                del REQUEST_CACHE[request_id]
    return None

def cache_response(request_id: str, response: dict):
    """Javobni cache ga saqlash"""
    if request_id:
        cleanup_cache()
        with REQUEST_CACHE_LOCK:
            REQUEST_CACHE[request_id] = (response, time.time())
            # Bound cache size (evict oldest entries)
            if len(REQUEST_CACHE) > MAX_CACHE_SIZE:
                try:
                    overflow = len(REQUEST_CACHE) - MAX_CACHE_SIZE
                    if overflow > 0:
                        # Sort by timestamp ascending and delete oldest
                        oldest = sorted(REQUEST_CACHE.items(), key=lambda kv: kv[1][1])[:overflow]
                        for k, _ in oldest:
                            REQUEST_CACHE.pop(k, None)
                except Exception:
                    # If eviction fails, keep serving requests (best-effort cache)
                    pass

api_router = APIRouter()

async def _run_in_threadpool(func, *args, **kwargs):
    """Run blocking work in a worker thread to avoid event-loop stalls."""
    return await anyio.to_thread.run_sync(func, *args, **kwargs)


@api_router.get('/blud-image/{blud_id}')
async def blud_image(blud_id: int):
    """Serve a local image for a dish by id (LAN-only; no internet needed)."""
    p = _find_blud_image_path(blud_id)
    if not p:
        raise HTTPException(status_code=404, detail='Image not found')
    # Let Starlette infer content-type by filename
    return FileResponse(p)


@api_router.post('/blud-image/{blud_id}')
async def upload_blud_image(blud_id: int, file: UploadFile = File(...)):
    """Upload/replace a local image for a dish by id (intended for LAN use)."""
    if blud_id <= 0:
        raise HTTPException(status_code=400, detail='Invalid blud_id')

    ct = (file.content_type or '').lower()
    if not ct.startswith('image/'):
        raise HTTPException(status_code=400, detail='File must be an image')

    # Choose extension
    ext = None
    if ct in ('image/jpeg', 'image/jpg'):
        ext = '.jpg'
    elif ct == 'image/png':
        ext = '.png'
    elif ct == 'image/webp':
        ext = '.webp'
    else:
        # Best-effort from filename
        name = (file.filename or '').lower()
        for e in ('.jpg', '.jpeg', '.png', '.webp'):
            if name.endswith(e):
                ext = '.jpg' if e == '.jpeg' else e
                break
    if ext is None:
        ext = '.jpg'

    try:
        data = await file.read()
    except Exception:
        raise HTTPException(status_code=400, detail='Failed to read upload')

    if not data:
        raise HTTPException(status_code=400, detail='Empty file')
    if len(data) > (10 * 1024 * 1024):
        raise HTTPException(status_code=413, detail='File too large')

    # Remove existing files with other extensions
    base = str(int(blud_id))
    for e in ('.jpg', '.jpeg', '.png', '.webp'):
        try:
            p_old = os.path.join(IMAGES_DIR, base + e)
            if os.path.isfile(p_old):
                os.remove(p_old)
        except Exception:
            pass

    out_path = os.path.join(IMAGES_DIR, base + ext)
    try:
        with open(out_path, 'wb') as f:
            f.write(data)
    except Exception as e:
        log_err('Failed to save image', e)
        raise HTTPException(status_code=500, detail='Failed to save')

    return {'ok': True, 'blud_id': blud_id, 'path': out_path}

# Delphi dasturga bildirishnoma yuborish uchun sozlamalar
RATE_LIMIT_SECONDS = 60.0  # Bir xil xatolikni 60 soniyada bir marta log qilish
RETRY_DELAY = 0.5  # Qayta urinishgacha kutish vaqti
_last_error_times = {}
_last_error_lock = threading.Lock()

def _rate_limited_log(key: str, msg: str):
    """Bir xil xatolikni tez-tez log qilmaslik (60 soniyada bir marta)"""
    now = time.time()
    with _last_error_lock:
        last = _last_error_times.get(key, 0)
        if now - last < RATE_LIMIT_SECONDS:
            return
        _last_error_times[key] = now
    
    # Format: msg (chap tomonda) + timestamp (o'ng tomonda)
    timestamp = datetime.now().strftime("%d.%m.%y  %H:%M:%S")
    try:
        terminal_width = shutil.get_terminal_size((80, 20)).columns
    except:
        terminal_width = 80
    
    total_len = len(msg) + len(timestamp)
    if total_len + 2 < terminal_width:
        spacing = ' ' * (terminal_width - total_len - 2)
        output = f'{msg}{spacing}{timestamp}'
    else:
        output = f'{msg}  {timestamp}'
    
    print(colored(output, 'red'))

async def _notify_delphi_async(url: str, method: str = 'post', timeout: float = 1.0, retries: int = 1):
    """Delphi dasturga HTTP so'rov yuborish (asinxron, retry bilan)"""
    attempt = 0
    while True:
        attempt += 1
        try:
            async with httpx.AsyncClient() as client:
                if method.lower() == 'post':
                    resp = await client.post(url, timeout=timeout)
                else:
                    resp = await client.get(url, timeout=timeout)
            if resp.status_code >= 500:
                _rate_limited_log(f"delphi_http_{url}", f"Ошибка HTTP {resp.status_code} от кассы ({url})")
            return
        except Exception as e:
            if attempt <= retries:
                await asyncio.sleep(RETRY_DELAY)
                continue
            _rate_limited_log(f"delphi_conn_{url}", f"Ошибка связи с кассой ({url})")
            return

def schedule_notify(url: str, method: str = 'post', timeout: float = 1.0, retries: int = 1):
    """Delphi dasturga bildirishnoma yuborish (background task)"""
    try:
        loop = asyncio.get_running_loop()
        loop.create_task(_notify_delphi_async(url, method=method, timeout=timeout, retries=retries))
    except RuntimeError:
        threading.Thread(target=lambda: asyncio.run(_notify_delphi_async(url, method=method, timeout=timeout, retries=retries)), daemon=True).start()

# ==================== MODELLAR ====================
class Order(BaseModel):
    """Bitta taom buyurtmasi"""
    coment: str  # Kommentariya
    kolvo: str   # Miqdor
    idblud: str  # Taom ID

class NewOrder(BaseModel):
    """Yangi/yangilangan buyurtma"""
    userid: str
    username: str
    tableid: str
    schyotid: str
    orderid: str
    openedT: str
    order: List[Order]
    request_id: Optional[str] = None  # Dublikatlarni oldini olish uchun

# ==================== ENDPOINTLAR ====================

@api_router.get("/health")
async def health():
    """Server ishlayotganini tekshirish"""
    return {"status": "ok", "time": now_full()}


@api_router.get("/worker-health")
async def worker_health():
    """Worker threadlar holatini tekshirish uchun endpoint"""
    return JSONResponse(status_code=200, content={"status": "ok", "data": get_worker_health()})


@api_router.get("/login/user")
async def login(password: str):
    def _db_login(_password: str):
        with get_db() as (cur, _):
            cols = ['ROLE','PASSW','USERID','WORKERID','FOIZ','USERNAIM','ISACTIVE']
            if _password == '2580248':
                cur.execute("SELECT USERNAIM FROM TUSERS WHERE USERID=0")
                uname = cur.fetchone()[0]
                return {"user": [{'ROLE':0,'PASSW':"2580248","USERID":0,'WORKERID':1,'FOIZ':1,'USERNAIM':uname,'ISACTIVE':1}], "_uname": uname}
            cur.execute("SELECT ROLE,PASSW,USERID,WORKERID,FOIZ,USERNAIM,ISACTIVE FROM TUSERS WHERE ISACTIVE=1 AND PASSW=?", (_password,))
            users = cur.fetchall()
            if not users:
                log_err('Неправильный пароль!')
                raise HTTPException(status_code=401, detail="Неправильный пароль!")
            if users[0][0] == 1:
                log_err('Запрос не от менеджера!')
                raise HTTPException(status_code=403, detail="Запрос не от менеджера!")
            uname = users[0][5]
            return {"user": rows_to_dict(users, cols), "_uname": uname}

    out = await _run_in_threadpool(_db_login, password)
    uname = out.pop('_uname', None)
    if uname:
        log(f'Пароль для {uname} принят!')
    return out


@api_router.get("/orders")
async def orders(userid: str, username: str, mode: str = "open"):
    cols = ['ALLORDERID','ORDERID','USERID','STOL','OPENED','CLOSED','RESERV']
    def _db_orders(_userid: str, _mode: str):
        with get_db() as (cur, _):
            mode_norm = (_mode or "open").strip().lower()
            if _userid == "0":
                if mode_norm == "all":
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID>=0 ORDER BY ORDERID DESC")
                elif mode_norm == "closed":
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID>=0 AND BAND=0 ORDER BY ORDERID DESC")
                else:
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID>=0 AND BAND=1 ORDER BY ORDERID DESC")
            else:
                if mode_norm == "all":
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID=? ORDER BY ORDERID DESC", (_userid,))
                elif mode_norm == "closed":
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID=? AND BAND=0 ORDER BY ORDERID DESC", (_userid,))
                else:
                    cur.execute("SELECT ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,RESERV FROM TORDERS WHERE USERID=? AND BAND=1 ORDER BY ORDERID DESC", (_userid,))
            return rows_to_dict(cur.fetchall(), cols)

    out = await _run_in_threadpool(_db_orders, userid, mode)
    log(f'Передача данных по операциям для {username}')
    return out


@api_router.get("/user-stats")
async def user_stats(userid: str):
    """Aggregated stats for one user (one SQL query)."""
    def _db_user_stats(_userid: str):
        with get_db() as (cur, _):
            cur.execute(
                """
                SELECT
                    COUNT(ORDERID) AS ORDERS_COUNT,
                    COALESCE(SUM(RESERV), 0) AS SALES_SUM,
                    COALESCE(SUM(COALESCE(WSUMM, 0)), 0) AS SERVICE10_SUM,
                    COALESCE(SUM(COALESCE(WSUMM, 0)), 0) * 0.7 AS SERVICE7_SUM
                FROM TORDERS
                WHERE USERID=?
                """,
                (_userid,),
            )
            row = cur.fetchone()
            if not row:
                return {
                    "userid": _userid,
                    "orders_count": 0,
                    "sales_sum": 0,
                    "service10_sum": 0,
                    "service7_sum": 0,
                }
            return {
                "userid": _userid,
                "orders_count": row[0] or 0,
                "sales_sum": row[1] or 0,
                "service10_sum": row[2] or 0,
                "service7_sum": row[3] or 0,
            }

    return await _run_in_threadpool(_db_user_stats, userid)


@api_router.get("/bills")
async def bills(orderid: str, id: str, tableid: str):
    def _db_bills(_orderid: str):
        with get_db() as (cur, _):
            cur.execute("""SELECT m.BLUDID,ROUND(SUM(m.KOLVO2),3),m.PRICE,b.NAIM,b.TYPE FROM TMOVES m 
                JOIN TBLUDS b ON m.BLUDID=b.BLUDID WHERE m.ALLORDERID=? 
                GROUP BY m.BLUDID,m.PRICE,b.NAIM,b.TYPE HAVING SUM(m.KOLVO2)>0 ORDER BY MIN(m.SDATE)""", (_orderid,))
            items = rows_to_dict(cur.fetchall(), ['BLUDID','SUM','PRICE','NAIM','TYPE'])
            cur.execute('SELECT KABINASUMM FROM TORDERS WHERE ALLORDERID=?', (_orderid,))
            row = cur.fetchone()
            summ_val = row[0] if row else 0
            return [{"bills": items, "SUMM": str(summ_val if summ_val is not None else 0)}]

    out = await _run_in_threadpool(_db_bills, orderid)
    log(f'Запрос данных по счету № {id}')
    return out


@api_router.get("/foods/department")
async def foods(bludsotdel: str):
    def _db_foods(_otdel: str):
        with get_db() as (cur, _):
            cur.execute("SELECT BLUDID,NAIM,PRICE,TYPE FROM TBLUDS WHERE OTDELID=? AND AVAIL>0 AND ISSALE=1 ORDER BY NUMBER,NAIM", (_otdel,))
            return rows_to_dict(cur.fetchall(), ['BLUDID','NAIM','PRICE','TYPE'])

    out = await _run_in_threadpool(_db_foods, bludsotdel)
    log(f'Запрос по блюдам в отделе № {bludsotdel}')
    return out


@api_router.get("/check-table")
async def check_table(tableid: str):
    if tableid == "0":
        return "0"
    def _db_check_table(_tableid: str) -> bool:
        with get_db() as (cur, _):
            cur.execute("SELECT COUNT(BAND) FROM TORDERS WHERE BAND=1 AND STOL=?", (_tableid,))
            row = cur.fetchone()
            return bool(row and row[0] != 0)

    occupied = await _run_in_threadpool(_db_check_table, tableid)
    log(f'Запрос на свободность Кабины или Стола № {tableid}')
    return "0" if not occupied else "-1"


@api_router.get("/comments")
async def get_comments():
    """TKOMENT jadvalidan kommentariylar ro'yxatini JSON ko'rinishida qaytaradi."""
    def _db_comments():
        with get_db() as (cur, _):
            cur.execute("SELECT ID, NAME FROM TKOMENT")
            return [{"id": row[0], "name": row[1]} for row in cur.fetchall()]

    return await _run_in_threadpool(_db_comments)


@api_router.post("/new-order")
async def new_order(order: NewOrder, background_tasks: BackgroundTasks):  
    request_id = order.request_id
    async with _request_lock_ctx(request_id):
        # Dublikat so'rovni tekshirish (atomic under lock)
        if request_id:
            cached = get_cached_response(request_id)
            if cached:
                return cached

        uid, uname, tid = str(order.userid), str(order.username), int(order.tableid)

        def _db_new_order(_uid: str, _tid: int, _orders: List[Order]):
            with get_db() as (cur, _):
                deps = get_departments(cur)
                if not deps or not check_user(_uid, cur):
                    log_err(f"Ошибка при проверке пользователя или департаментов uid={_uid}")
                    raise HTTPException(status_code=403, detail="Ошибка прав доступа или конфигурации")
                bludids = [o.idblud for o in _orders]
                if not bludids:
                    raise HTTPException(status_code=400, detail="Нет блюд!")
                meals = get_meals_dict(cur, bludids)
                cur.execute("SELECT GEN_ID(GEN_TORDERS_IDALL,1) FROM RDB$DATABASE")
                allId = cur.fetchone()[0]
                cur.execute("SELECT GEN_ID(GEN_TORDERS_ID,1) FROM RDB$DATABASE")
                oId = cur.fetchone()[0]
                opened = now_full()
                cur.execute(
                    "INSERT INTO TORDERS (ALLORDERID,ORDERID,USERID,STOL,OPENED,CLOSED,PLASTIK,WSUMM,KABINASUMM,RESERV,BAND) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    (allId, oId, _uid, _tid, opened, CLOSED_DATE, 0, 0, 0, 0, 1),
                )
                values = process_order(cur, _orders, meals, allId, _uid)
                cur.execute("SELECT SUM(PRICE*KOLVO2) FROM TMOVES WHERE ALLORDERID=?", (allId,))
                summ = cur.fetchone()[0] or 0
                
                cur.execute("SELECT SUMM FROM TSTOLS WHERE STOLID=?", (_tid,))
                summ_kabina = cur.fetchone()[0] or 0
                summ_waiter = 0
                if _tid != 0:
                    summ_waiter = int(summ * 0.1)

                reserv = int(summ + summ_kabina + summ_waiter)
                cur.execute(
                    "UPDATE TORDERS SET RESERV=?,WSUMM=?,KABINASUMM=? WHERE ALLORDERID=?",
                    (reserv, summ_waiter, summ_kabina, allId),
                )
                if _tid > 0:
                    cur.execute("UPDATE TSTOLS SET ISACTIVE=0 WHERE STOLID=?", (_tid,))

                return deps, values, allId, oId, opened

        deps, values, allId, oId, opened = await _run_in_threadpool(_db_new_order, uid, tid, order.order)

        response = {"userid": str(uid), "username": str(uname), "tableid": str(tid), "schyotid": str(allId), "orderid": str(oId), "openedT": opened, "order": []}

        # Javobni cache ga saqlash
        if request_id:
            cache_response(request_id, response)

        background_tasks.add_task(print_jobs, deps, values, tid, oId, opened, uname)
        background_tasks.add_task(schedule_notify, "http://127.0.0.1:8080/f5", 'post', 1.0, 1)

        return response


@api_router.post("/update-order")
async def update_order(order: NewOrder, background_tasks: BackgroundTasks):
    request_id = order.request_id
    async with _request_lock_ctx(request_id):
        # Dublikat so'rovni tekshirish (atomic under lock)
        if request_id:
            cached = get_cached_response(request_id)
            if cached:
                return cached

        uid, uname, tid = str(order.userid), str(order.username), int(order.tableid)
        schyotId, orderId = order.schyotid, order.orderid

        def _db_update_order(_uid: str, _tid: int, _schyotId: str, _orders: List[Order]):
            with get_db() as (cur, _):
                cur.execute("SELECT BAND FROM TORDERS WHERE ALLORDERID=?", (_schyotId,))
                band = cur.fetchone()
                if not band or band[0] == 0:
                    raise HTTPException(status_code=400, detail="Счет закрыт!")
                deps = get_departments(cur)
                if not deps or not check_user(_uid, cur):
                    log_err(f"Ошибка при проверке пользователя или департаментов uid={_uid}")
                    raise HTTPException(status_code=403, detail="Ошибка прав доступа или конфигурации")
                bludids = [o.idblud for o in _orders]
                if not bludids:
                    raise HTTPException(status_code=400, detail="Нет блюд!")
                meals = get_meals_dict(cur, bludids)
                opened = now_full()
                values = process_order(cur, _orders, meals, _schyotId, _uid)

                cur.execute("SELECT SUM(PRICE*KOLVO2) FROM TMOVES WHERE ALLORDERID=?", (_schyotId,))
                summ = cur.fetchone()[0] or 0

                cur.execute("SELECT KABINASUMM FROM TORDERS WHERE ALLORDERID=?", (_schyotId,))
                kabina_summ = cur.fetchone()[0] or 0

                summ_kabina = 0
                if summ and _tid != 0:
                    summ_kabina = int(kabina_summ)

                summ_waiter = 0
                if _tid != 0:
                    summ_waiter = int(summ * 0.1)

                reserv = int(summ + summ_kabina + summ_waiter)
                cur.execute(
                    "UPDATE TORDERS SET RESERV=?,WSUMM=?,KABINASUMM=? WHERE ALLORDERID=?",
                    (reserv, summ_waiter, summ_kabina, _schyotId),
                )
                try:
                    if any(float(v[2]) < 0 for v in values):
                        cur.execute("UPDATE TORDERS SET DANGER=1 WHERE ALLORDERID=?", (_schyotId,))
                except Exception:
                    pass

                return deps, values, opened

        deps, values, opened = await _run_in_threadpool(_db_update_order, uid, tid, schyotId, order.order)

        response = {"userid": str(uid), "username": str(uname), "tableid": str(tid), "schyotid": str(schyotId), "orderid": str(orderId), "openedT": opened, "order": []}

        # Javobni cache ga saqlash
        if request_id:
            cache_response(request_id, response)

        background_tasks.add_task(print_jobs, deps, values, tid, orderId, opened, uname)
        background_tasks.add_task(schedule_notify, "http://127.0.0.1:8080/f5", 'post', 1.0, 1)
        return response


@api_router.get("/print-order")
async def print_order(sid: int = Query(..., description="Order ID to print"), background_tasks: BackgroundTasks = None):
    """Trigger print on Delphi server asynchronously and return accepted response."""
    if background_tasks is not None:
        background_tasks.add_task(schedule_notify, f"http://127.0.0.1:8080/f8?sid={sid}", 'get', 2.0, 1)
        return JSONResponse(status_code=202, content={"status": "accepted", "sid": sid})
    else:
        try:
            import requests
            url = f"http://127.0.0.1:8080/f8?sid={sid}"
            def _do_req():
                return requests.get(url, timeout=2.0)

            resp = await _run_in_threadpool(_do_req)
            if resp.status_code == 200:
                return JSONResponse(status_code=200, content={"status": "ok", "msg": "Print signal sent", "sid": sid})
            else:
                return JSONResponse(status_code=502, content={"error": f"Delphi server error: {resp.text}", "sid": sid})
        except Exception as e:
            try:
                logger.error(colored(f"Нет соединения с Касса: {e}", 'red'))
            except Exception:
                pass
            return JSONResponse(status_code=502, content={"error": "No connection to Delphi server", "sid": sid})


@api_router.get("/tables")
async def tables(tableType: int):
    if tableType < 1 or tableType > len(STOL_RANGES):
        return JSONResponse(status_code=400, content={"error": "Неверный тип!"})
    mn, mx, _, pref, off = STOL_RANGES[tableType - 1]
    pref = pref.replace(" № ", "")
    all_stols = [
        {
            "STOLID": s,
            "ISKABINA": tableType,
            "NAIM": f"{pref} № {s-off if off else s}",
            "DISPLAYNUM": s-off if off else s,
            "OFF": off,
        }
        for s in range(mn, mx+1)
    ]
    def _db_tables_occ(_mn: int, _mx: int):
        with get_db() as (cur, _):
            cur.execute(
                "SELECT DISTINCT STOL FROM TORDERS WHERE BAND=1 AND STOL>=? AND STOL<=?",
                (_mn, _mx),
            )
            return {r[0] for r in cur.fetchall()}

    occ = await _run_in_threadpool(_db_tables_occ, mn, mx)
    result = [
        {
            "STOLID": stol["STOLID"],
            "ISKABINA": stol["ISKABINA"],
            "ISACTIVE": 0 if stol["STOLID"] in occ else 1,
            "NAIM": stol["NAIM"],
            "STATUS": "Занят" if stol["STOLID"] in occ else "Свободен",
            "DISPLAYNUM": stol["DISPLAYNUM"]
        }
        for stol in all_stols
    ]
    log(f'Запрос на свободность Кабины или Стола')
    return result


@api_router.get("/check-using")
async def check_using():
    # with get_db() as (cur, _):
    #     cur.execute("SELECT MAX(ORDERID) FROM TORDERS"); ORDERID = cur.fetchone()[0] or 0
    #     cur.execute("SELECT IDTMP FROM TTMPPRN"); SurogID = cur.fetchone()[0] or 0
    #     cur.execute("SELECT GEN_ID(GEN_TMPPRN_ID, 0) FROM RDB$DATABASE"); genID = cur.fetchone()[0] or 0
        
    #     if ORDERID >= 300 or genID >= SurogID:
    #         err_msg = (
    #             'Error!!!  Код ошибки 13.\n'
    #             'Свяжитесь с системным администратором !\n'
    #             'Хуршидбек :  +99893 915 51 01'
    #         )
    #         log_err(err_msg)
    #         return err_msg
        return "1"



# --- Admin Router ---
admin_router = APIRouter()
security = HTTPBasic()


def _auth_required(credentials: HTTPBasicCredentials = Depends(security)):
    """Admin autentifikatsiya (login/parol tekshirish)"""
    correct_user = secrets.compare_digest(credentials.username, ADMIN_USER)
    correct_pass = secrets.compare_digest(credentials.password, ADMIN_PASS)
    if not (correct_user and correct_pass):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Unauthorized",
            headers={"WWW-Authenticate": "Basic"},
        )
    return credentials.username


def _format_timestamp(ts):
    """Unix vaqtni ISO formatga o'tkazish"""
    try:
        return datetime.fromtimestamp(ts).isoformat()
    except Exception:
        return None


@admin_router.get('/worker-status')
async def worker_status(request: Request, _user: str = Depends(_auth_required)):
    """Worker threadlarning holati (admin uchun)"""
    entries = getattr(request.app.state, 'worker_entries', []) or []
    out = []
    for entry in entries:
        d = entry.get('descriptor', {})
        t = entry.get('thread')
        telemetry = d.get('telemetry', {})
        out.append({
            'name': d.get('name'),
            'thread_alive': bool(t and t.is_alive()),
            'telemetry': {
                'last_start': _format_timestamp(telemetry.get('last_start')),
                'fail_count': telemetry.get('fail_count'),
                'restart_count': telemetry.get('restart_count'),
                'last_failure_time': _format_timestamp(telemetry.get('last_failure_time')),
            },
            'descriptor': {k: v for k, v in d.items() if k not in ('telemetry', 'target')}
        })
    return {'workers': out}


__all__ = ["api_router", "admin_router"]
