"""
Network Cell Analyzer – FastAPI backend entry point.

Starts the application, registers routers, and creates database tables on startup.
"""
import os
from contextlib import asynccontextmanager
from pathlib import Path

import uvicorn
from dotenv import load_dotenv
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles
from slowapi import _rate_limit_exceeded_handler
from slowapi.errors import RateLimitExceeded

import database as _database
from database import Base, SessionLocal
from limiter import limiter
from models import User
from routers import cell_data, stats
from routers.auth import _hash_password, router as auth_router

load_dotenv()

DASHBOARD_DIR = Path(__file__).resolve().parent / "dashboard"


def _ensure_admin_user() -> None:
    """Create the default admin account if it does not already exist.

    Reads ADMIN_USERNAME and ADMIN_PASSWORD from the environment.
    If either variable is unset the function is a no-op so that test
    environments don't accidentally create a stray admin row.
    """
    username = os.getenv("ADMIN_USERNAME", "").strip()
    password = os.getenv("ADMIN_PASSWORD", "").strip()
    if not username or not password:
        return

    db = SessionLocal()
    try:
        existing = db.query(User).filter(User.username == username).first()
        if existing is None:
            admin = User(
                username=username,
                email=f"{username}@localhost",
                hashed_password=_hash_password(password),
                is_admin=True,
            )
            db.add(admin)
            db.commit()
        elif not existing.is_admin:
            existing.is_admin = True
            db.commit()
    finally:
        db.close()


@asynccontextmanager
async def lifespan(application: FastAPI):
    """Create all database tables on startup, then seed the admin account."""
    Base.metadata.create_all(bind=_database.engine)
    _ensure_admin_user()
    yield


app = FastAPI(
    title="Network Cell Analyzer API",
    description=(
        "REST API for the Network Cell Analyzer system.\n\n"
        "Receives cellular measurements from Android devices and exposes "
        "aggregated statistics."
    ),
    version="1.0.0",
    docs_url="/docs",
    redoc_url="/redoc",
    openapi_url="/openapi.json",
    lifespan=lifespan,
)

# ── Rate limiting ────────────────────────────────────────────────────────────
app.state.limiter = limiter
app.add_exception_handler(RateLimitExceeded, _rate_limit_exceeded_handler)

# Allow all origins for development; tighten in production
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.mount(
    "/dashboard/static",
    StaticFiles(directory=str(DASHBOARD_DIR / "static")),
    name="dashboard-static",
)

# ── Register routers ────────────────────────────────────────────────────────
app.include_router(auth_router)
app.include_router(cell_data.router)
app.include_router(stats.router)


@app.get("/", include_in_schema=False)
def root_redirect() -> RedirectResponse:
    """Redirect root path to the dashboard UI."""
    return RedirectResponse(url="/dashboard", status_code=307)


@app.get("/dashboard", include_in_schema=False)
def dashboard_page() -> FileResponse:
    """Serve the dashboard single-page UI."""
    return FileResponse(DASHBOARD_DIR / "index.html")


@app.get("/health", tags=["Health"])
def health_check() -> dict:
    """Simple liveness probe."""
    return {"status": "ok"}


if __name__ == "__main__":
    host = os.getenv("HOST", "0.0.0.0")
    port = int(os.getenv("PORT", "8000"))
    debug = os.getenv("DEBUG", "false").lower() == "true"
    uvicorn.run("main:app", host=host, port=port, reload=debug)
