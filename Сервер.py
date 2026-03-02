import os

import uvicorn
from fastapi import FastAPI

from activate import activate_app
from autotune import apply_auto_env_preset
from endpoints import admin_router, api_router
from functions import (
    register_middleware,
    register_signal_handlers,
    register_startup_handlers,
    setup_adb_reverse_if_enabled,
)

activate_app()

# Auto preset (CPU/RAM) – foydalanuvchi hech narsa qo'ymasayam mos qiymatlar tanlanadi.
apply_auto_env_preset()

def create_app() -> FastAPI:
    app = FastAPI()

    # API endpointlarni ulash
    app.include_router(api_router)
    app.include_router(admin_router, prefix="/admin")

    # Middleware, startup/shutdown va signal handlerlarni ro'yxatdan o'tkazish
    register_middleware(app)
    register_startup_handlers(app)
    register_signal_handlers()

    return app
    
app = create_app()

# pyinstaller --onefile --icon=icon.ico Сервер.py
# pyinstaller --onefile Сервер.py

if __name__ == "__main__":
    # timeout_keep_alive=40 - Android 30s timeout uchun yetarli
    host = os.environ.get("HOST", "0.0.0.0")
    try:
        port = int(os.environ.get("PORT", "8000"))
    except Exception:
        port = 8000
    setup_adb_reverse_if_enabled(port)
    uvicorn.run(app, host=host, port=port, log_level="critical", timeout_keep_alive=40)