"""
Shared SlowAPI rate-limiter instance.

Import `limiter` in routers that need per-IP rate limiting, and attach it to
the app in main.py via `app.state.limiter`.
"""
from slowapi import Limiter
from slowapi.util import get_remote_address

limiter = Limiter(key_func=get_remote_address)
