import ctypes
from getmac import get_mac_address
import winreg

# Litsenziya kaliti: HDD + LAN + WIFI + CPU
LICENSE_KEY = '7CE2B612' + '00-8C-FA-3A-88-20' + '2C-D0-5A-14-4D-B4' + 'GenuineIntelIntel64 Family 6 Model 58 Stepping 9Intel(R) Core(TM) i3-3120M CPU @ 2.50GHz'

_checked = False  # Bir marta tekshirilganmi

def activate_app():
    """Litsenziyani tekshiradi (faqat 1 marta)"""
    global _checked
    if _checked:
        return
    
    # HDD
    serial = ctypes.c_ulonglong(0)
    ctypes.windll.kernel32.GetVolumeInformationW(ctypes.c_wchar_p("D:\\"), None, 0, ctypes.pointer(serial), None, None, None, 0)
    hdd = hex(serial.value)[2:].upper()
    
    # MAC (LAN + WIFI)
    lan = (get_mac_address(interface="LAN") or "00-00-00-00-00-00").replace(":", "-").upper()
    wifi = (get_mac_address(interface="WI-FI") or "00-00-00-00-00-00").replace(":", "-").upper()
    
    # CPU
    with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r'HARDWARE\DESCRIPTION\System\CentralProcessor\0') as key:
        cpu = ''.join(winreg.QueryValueEx(key, n)[0] for n in ['VendorIdentifier', 'Identifier', 'ProcessorNameString'])
    
    if hdd + lan + wifi + cpu != LICENSE_KEY:
        ctypes.windll.user32.MessageBoxW(0, "Вы не можете пользоваться программой!\nСвяжитесь с системным администратором!\nХуршидбек: +99893 915 51 01", "Предупреждение", 16)
        exit()
    
    _checked = True

# ========== DEBUG: Litsenziya ma'lumotlarini faylga yozish ==========
def log_license_info():
    """Joriy kompyuter ma'lumotlarini license_info.txt ga yozadi"""
    serial = ctypes.c_ulonglong(0)
    ctypes.windll.kernel32.GetVolumeInformationW(ctypes.c_wchar_p("D:\\"), None, 0, ctypes.pointer(serial), None, None, None, 0)
    hdd = hex(serial.value)[2:].upper()
    lan = (get_mac_address(interface="LAN") or "00-00-00-00-00-00").replace(":", "-").upper()
    wifi = (get_mac_address(interface="WI-FI") or "00-00-00-00-00-00").replace(":", "-").upper()
    with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r'HARDWARE\DESCRIPTION\System\CentralProcessor\0') as key:
        cpu = ''.join(winreg.QueryValueEx(key, n)[0] for n in ['VendorIdentifier', 'Identifier', 'ProcessorNameString'])
    
    with open("act.txt", "w", encoding="utf-8") as f:
        f.write(f"HDD:  '{hdd}'\n")
        f.write(f"LAN:  '{lan}'\n")
        f.write(f"WIFI: '{wifi}'\n")
        f.write(f"CPU:  '{cpu}'\n")
        f.write(f"\n")
        f.write(f"LICENSE_KEY = '{hdd}' + '{lan}' + '{wifi}' + '{cpu}'\n")

if __name__ == '__main__':
    log_license_info()

# if __name__ == '__main__':
#     log_license_info()