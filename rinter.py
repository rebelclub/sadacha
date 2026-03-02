from win32printing import Printer
import win32print
from config import log_err
import os
import threading
import time

# Global seen dict - dublikat oldini olish uchun (timestamp-based TTL)
_SEEN_CHECKS = {}  # {uid: timestamp}
_SEEN_CHECKS_LOCK = threading.Lock()
_SEEN_CHECKS_TTL = 86400  # 24 soat (cheklar expiration bilan mos)
_SEEN_CHECKS_CLEANUP_LAST = time.time()

def _cleanup_seen_checks():
    """24 soatdan eski seen check'larni tozalash (timestamp-based eviction)"""
    global _SEEN_CHECKS_CLEANUP_LAST
    now = time.time()
    # Har 1 soatda cleanup
    if now - _SEEN_CHECKS_CLEANUP_LAST < 3600:
        return
    with _SEEN_CHECKS_LOCK:
        # Timestamp-based TTL: 24h dan eski cheklar ni o'chirish
        expired = [uid for uid, ts in _SEEN_CHECKS.items() if now - ts > _SEEN_CHECKS_TTL]
        for uid in expired:
            del _SEEN_CHECKS[uid]
        _SEEN_CHECKS_CLEANUP_LAST = now

def print_termo(data):
    try:
        if not isinstance(data, dict):
            log_err(f"Ошибка термопринтера: invalid data type {type(data).__name__}")
            return False

        printers = win32print.EnumPrinters(6)
        printer_list = [p[2] for p in printers]

        if not printer_list:
            raise Exception("Printerlar topilmadi (EnumPrinters bo'sh)")
        
        # Dublikat oldini olish: chek ID ni aniqlash
        check_uid = data.get('_uid', '')
        if not check_uid:
            # _uid yo'q bo'lsa, schet_number + otdel_name kombinatsiyasidan yasaymiz
            check_uid = f"{data.get('schet_number', '')}_{data.get('otdel_name', '')}"

        # KRITIK: Dublikat tekshirish (timestamp-based TTL)
        _cleanup_seen_checks()  # Periodic cleanup
        with _SEEN_CHECKS_LOCK:
            if check_uid in _SEEN_CHECKS:
                # Allaqachon chop etilgan yoki yuborilgan
                log_err(f"DUBLIKAT bloklandi: chek {check_uid} allaqachon printer ga yuborilgan")
                return True  # Success qaytarish (dublikat retry bo'lmasin)
            # Mark as seen with timestamp BEFORE sending to printer
            _SEEN_CHECKS[check_uid] = time.time()

        # Receipt design (match the user's preferred layout)
        font = {
            "height": 23,
            "faceName": 'Anka/Coder Narrow Bold',
            "bold": True,
        }
        font1 = {
            "height": 14,
            "faceName": 'Anka/Coder Narrow',
        }
        font2 = {
            "height": 14,
            "italic": True,
            "faceName": 'Anka/Coder Narrow',
        }

        try:
            prr = int(data.get('prr', 0) or 0)
        except Exception:
            prr = 0
        if prr < 0 or prr >= len(printer_list):
            raise Exception(f"Printer #{prr} topilmadi. Mavjud: {len(printer_list)}")
        
        printer_name = printer_list[prr]
        
        # Printer holatini tekshirish (offline/error detection)
        # Agar printer offline yoki xato holatida bo'lsa - Exception qaytaradi
        # Bu chekni RAM da saqlashga majbur qiladi (Windows spooler ga yuborilmaydi)
        try:
            hprinter = win32print.OpenPrinter(printer_name)
            try:
                printer_info = win32print.GetPrinter(hprinter, 2)
                status = printer_info.get('Status', 0)
                
                # Critical status'larni tekshirish
                if status & 0x00000080:  # PRINTER_STATUS_OFFLINE
                    raise Exception(f"Printer '{printer_name}' offline")
                if status & 0x00000001:  # PRINTER_STATUS_PAUSED
                    raise Exception(f"Printer '{printer_name}' paused")
                if status & 0x00000004:  # PRINTER_STATUS_ERROR
                    raise Exception(f"Printer '{printer_name}' error holatida")
                if status & 0x00000100:  # PRINTER_STATUS_PAPER_OUT
                    raise Exception(f"Printer '{printer_name}' - qog'oz tugagan")
                if status & 0x00000200:  # PRINTER_STATUS_PAPER_JAM
                    raise Exception(f"Printer '{printer_name}' - qog'oz qotilib qolgan")
            finally:
                win32print.ClosePrinter(hprinter)
        except Exception as e:
            # Printer offline/error - Exception raise qilamiz
            # termo_worker buni ushlaydi va FAILED_QUEUE ga qo'shadi (RAM backup)
            raise Exception(f"Printer tekshiruvida xato: {e}")

        # Receipt line width (best-effort clamp to avoid unwanted wrapping)
        max_len = 35

        # Line spacing controls (points).
        try:
            default_gap_pt = int(os.environ.get('TERMO_LINEGAP_PT', '-1'))
        except Exception:
            default_gap_pt = -1
        try:
            section_gap_pt = int(os.environ.get('TERMO_SECTION_GAP_PT', str(default_gap_pt)))
        except Exception:
            section_gap_pt = default_gap_pt

        def _safe_line(s: str) -> str:
            s = '' if s is None else str(s)
            return s[:max_len]

        def _print_line(printer: Printer, text: str, *, font_cfg=None, align: str = "left", gap_pt: int = None):
            # Dynamically adjust linegap per-line (win32printing supports this).
            if gap_pt is not None:
                try:
                    printer.linegap = gap_pt * printer.lpty
                except Exception:
                    pass
            printer.text(_safe_line(text), align=align, font_config=font_cfg)
            if gap_pt is not None:
                try:
                    printer.linegap = default_gap_pt * printer.lpty
                except Exception:
                    pass

        with Printer(printer_name=printer_name, linegap=default_gap_pt, doc_name=f"Check_{check_uid}") as printer:
            # Header
            printer.text(_safe_line(f"*** {data.get('otdel_name', '')} ***"), align="center", font_config=font)
            printer.text(_safe_line(f"{data.get('stol_number', '')}"), align="left", font_config=font)

            # Счет № (left) + time (right) on the same line
            y = printer.cursor.y
            printer.text(_safe_line("Счет №  : " + str(data.get('schet_number', '') or '')), align="left", font_config=font1)
            printer.cursor.y = y
            printer.text(_safe_line(str(data.get('order_time', '') or '')), align="right", font_config=font1)

            # Официант (left) + username (right) on the same line
            y = printer.cursor.y
            printer.text(_safe_line("Официант:"), align="left", font_config=font1)
            printer.cursor.y = y
            printer.text(_safe_line(str(data.get('username', '') or '')), align="right", font_config=font1)

            printer.text(_safe_line("--------------------------------------------------"), align="center", font_config=font1)

            # Items
            mahsulotlar = data.get('orders', []) or []
            for mahsulot in mahsulotlar:
                if not isinstance(mahsulot, dict):
                    continue

                otkaz = mahsulot.get('otkaz', '')
                if isinstance(otkaz, bool):
                    is_otkaz = otkaz
                else:
                    is_otkaz = str(otkaz).strip() != ''

                if is_otkaz:
                    printer.text(_safe_line("------ОТКАЗ!------"), align="left", font_config=font1)

                y = printer.cursor.y
                printer.text(_safe_line(str(mahsulot.get('name', '') or '')), align="left", font_config=font1)
                printer.cursor.y = y
                printer.text(_safe_line(str(mahsulot.get('count', '') or '')), align="right", font_config=font1)

                comment = mahsulot.get('comment', '')
                if comment:
                    printer.text(_safe_line(str(comment)), align="right", font_config=font2)

            printer.text(_safe_line("--------------------------------------------------"), align="center", font_config=font1)
        return True
    except Exception as e:
        log_err(f"Ошибка термопринтера: {e}")
        return False

def get_sample_check_data():
    """
    Tashqi formadan keladigan chek uchun namunaviy data shabloni.
    """
    return {
        'prr': 6,  # Printer indeksi
        'otdel_name': 'Кухня',
        'stol_number': 'Стол № 12',
        'username': 'Наргиза',
        'schet_number': '12345',
        'order_time': '10.12.2025 12:34',
        'orders': [
            {'name': 'Ош лазер 1кг', 'count': 1.234, 'comment': 'Казилари билан', 'otkaz': False},
            {'name': 'Чой кук', 'count': 1, 'comment': '', 'otkaz': True},
            {'name': 'Салат свежый', 'count': 1, 'comment': 'Yangi', 'otkaz': False},
            {'name': 'Салат свежый помидор бодринг ассорти ', 'count': 1, 'comment': 'Yangi', 'otkaz': False},
        ]
    }

def test_print_termo():
    """
    Tashqi formadan keladigan namunaviy data orqali printerga chek chop etish testi.
    """
    data = get_sample_check_data()
    print_termo(data)

# Test funksiyasi va namunaviy data faqat to'g'ridan-to'g'ri ishga tushirilganda ishlaydi
if __name__ == "__main__":
    # test_print_termo()  # Test qilish uchun shu qatorni oching
    pass