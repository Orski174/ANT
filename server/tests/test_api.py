"""
Basic tests for the Network Cell Analyzer API.

These use pytest + TestClient against a SQLite in-memory database
so no real PostgreSQL is required to run them.
"""
import os
from datetime import datetime, timezone

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

# ── 1. Override DATABASE_URL before any app module is imported ──────────────
os.environ["DATABASE_URL"] = "sqlite://"
os.environ["SECRET_KEY"] = "test-secret-key-for-unit-tests-only"

# ── 2. Create the test engine and wire it into `database` module ────────────
import database  # noqa: E402  (must come after env override)
from database import Base, get_db  # noqa: E402

_engine = create_engine(
    "sqlite://",
    connect_args={"check_same_thread": False},
    poolclass=StaticPool,
)
# Replace the module-level engine so every part of the app (including lifespan)
# uses this single in-memory connection.
database.engine = _engine

_SessionFactory = sessionmaker(autocommit=False, autoflush=False, bind=_engine)

# ── 3. Now import the FastAPI app (main.py references database.engine dynamically)
from limiter import limiter  # noqa: E402
from main import app  # noqa: E402

Base.metadata.create_all(bind=_engine)

# Disable rate limiting for unit tests so repeated logins don't get blocked.
limiter.enabled = False
app.state.limiter.enabled = False


def _override_get_db():
    db = _SessionFactory()
    try:
        yield db
    finally:
        db.close()


app.dependency_overrides[get_db] = _override_get_db

client = TestClient(app, raise_server_exceptions=True)


# ─────────────────── Fixtures ────────────────────────────────────────────────

@pytest.fixture(autouse=True)
def reset_db():
    """Truncate all rows before each test for isolation (preserves schema)."""
    from models import Device, Measurement, NetworkType, Operator, User
    db = _SessionFactory()
    try:
        db.query(Measurement).delete()
        db.query(Operator).delete()
        db.query(NetworkType).delete()
        db.query(Device).delete()
        db.query(User).delete()
        db.commit()
    finally:
        db.close()
    yield


def _register_and_login(username="testuser", password="testpass123", email="test@example.com") -> str:
    """Helper: register a user and return a Bearer token."""
    reg = client.post("/auth/register", json={"username": username, "email": email, "password": password})
    assert reg.status_code == 201, reg.text
    token_r = client.post("/auth/token", data={"username": username, "password": password})
    assert token_r.status_code == 200, token_r.text
    return token_r.json()["access_token"]


def _auth(token: str) -> dict:
    return {"Authorization": f"Bearer {token}"}


SAMPLE_PAYLOAD = {
    "device": {"device_id": "test_device_001", "model": "Test Phone"},
    "operator_name": "TestNet",
    "mcc_mnc": "99901",
    "network_type": "4G",
    "signal_power_dbm": -80.0,
    "snr_db": 15.0,
    "frequency_band": "Band 3",
    "cell_id": "12345",
    "measured_at": datetime.now(timezone.utc).isoformat(),
}


# ─────────────────── Health ─────────────────────────────────────────────

def test_health_check():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_root_redirects_to_dashboard():
    response = client.get("/", follow_redirects=False)
    assert response.status_code == 307
    assert response.headers["location"] == "/dashboard"


# ─────────────────── Auth ───────────────────────────────────────────────

def test_register_success():
    r = client.post("/auth/register", json={"username": "alice", "email": "alice@example.com", "password": "password123"})
    assert r.status_code == 201
    data = r.json()
    assert data["username"] == "alice"
    assert data["is_admin"] is False
    assert "hashed_password" not in data


def test_register_duplicate_username():
    client.post("/auth/register", json={"username": "bob", "email": "bob@example.com", "password": "password123"})
    r = client.post("/auth/register", json={"username": "bob", "email": "bob2@example.com", "password": "password123"})
    assert r.status_code == 400


def test_register_duplicate_email():
    client.post("/auth/register", json={"username": "bob1", "email": "shared@example.com", "password": "password123"})
    r = client.post("/auth/register", json={"username": "bob2", "email": "shared@example.com", "password": "password123"})
    assert r.status_code == 400


def test_login_success():
    client.post("/auth/register", json={"username": "carol", "email": "carol@example.com", "password": "password123"})
    r = client.post("/auth/token", data={"username": "carol", "password": "password123"})
    assert r.status_code == 200
    assert "access_token" in r.json()
    assert r.json()["token_type"] == "bearer"


def test_login_wrong_password():
    client.post("/auth/register", json={"username": "dave", "email": "dave@example.com", "password": "password123"})
    r = client.post("/auth/token", data={"username": "dave", "password": "wrongpassword"})
    assert r.status_code == 401


def test_protected_endpoint_requires_auth():
    r = client.post("/cell-data/", json=SAMPLE_PAYLOAD)
    assert r.status_code == 401


# ─────────────────── POST /cell-data/ ───────────────────────────────────

def test_post_cell_data_success():
    token = _register_and_login()
    response = client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    assert response.status_code == 201
    data = response.json()
    assert data["device_id"] == "test_device_001"
    assert data["network_type"] == "4G"
    assert data["operator_name"] == "TestNet"
    assert data["signal_power_dbm"] == -80.0
    assert data["snr_db"] == 15.0
    assert "id" in data
    assert "received_at" in data


def test_post_cell_data_minimal():
    """Should succeed even with mostly null optional fields."""
    token = _register_and_login()
    minimal = {
        "device": {"device_id": "min_device"},
        "measured_at": datetime.now(timezone.utc).isoformat(),
    }
    response = client.post("/cell-data/", json=minimal, headers=_auth(token))
    assert response.status_code == 201
    data = response.json()
    assert data["device_id"] == "min_device"
    assert data["network_type"] is None
    assert data["operator_name"] is None


def test_post_cell_data_invalid_payload():
    """Missing required fields should return 422."""
    token = _register_and_login()
    response = client.post("/cell-data/", json={"operator_name": "X"}, headers=_auth(token))
    assert response.status_code == 422


def test_post_cell_data_deduplicates_device():
    """Posting multiple measurements for the same device should reuse the device record."""
    token = _register_and_login()
    for _ in range(3):
        r = client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
        assert r.status_code == 201

    stats_r = client.get("/stats/", headers=_auth(token))
    assert stats_r.status_code == 200
    stats = stats_r.json()
    assert stats["connected_devices"] == 1  # same device
    assert stats["total_measurements"] == 3


def test_list_cell_data_returns_joined_items():
    token = _register_and_login()
    response = client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    assert response.status_code == 201

    list_response = client.get("/cell-data/", headers=_auth(token))
    assert list_response.status_code == 200
    data = list_response.json()

    assert data["total_items"] == 1
    assert len(data["items"]) == 1
    item = data["items"][0]
    assert item["device_id"] == SAMPLE_PAYLOAD["device"]["device_id"]
    assert item["device_model"] == SAMPLE_PAYLOAD["device"]["model"]
    assert item["operator_name"] == SAMPLE_PAYLOAD["operator_name"]
    assert item["network_type"] == SAMPLE_PAYLOAD["network_type"]
    assert item["frequency_band"] == SAMPLE_PAYLOAD["frequency_band"]
    assert item["cell_id"] == SAMPLE_PAYLOAD["cell_id"]


def test_list_cell_data_limit():
    token = _register_and_login()
    for idx in range(3):
        payload = {
            **SAMPLE_PAYLOAD,
            "device": {"device_id": f"device_{idx}", "model": "Test Phone"},
            "cell_id": str(idx),
        }
        response = client.post("/cell-data/", json=payload, headers=_auth(token))
        assert response.status_code == 201

    list_response = client.get("/cell-data/", params={"limit": 2}, headers=_auth(token))
    assert list_response.status_code == 200
    data = list_response.json()
    assert data["total_items"] == 2
    assert len(data["items"]) == 2


def test_user_data_isolation():
    """User A should not see User B's measurements."""
    token_a = _register_and_login("user_a", "password123", "a@example.com")
    token_b = _register_and_login("user_b", "password123", "b@example.com")

    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token_a))

    list_b = client.get("/cell-data/", headers=_auth(token_b))
    assert list_b.status_code == 200
    assert list_b.json()["total_items"] == 0


# ─────────────────── GET /cell-data/timeseries ──────────────────────────

def test_timeseries_returns_points():
    token = _register_and_login()
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    r = client.get("/cell-data/timeseries", params={"device_id": "test_device_001", "hours": 1}, headers=_auth(token))
    assert r.status_code == 200
    data = r.json()
    assert data["device_id"] == "test_device_001"
    assert len(data["points"]) == 1
    assert data["points"][0]["signal_power_dbm"] == -80.0


def test_timeseries_unknown_device_404():
    token = _register_and_login()
    r = client.get("/cell-data/timeseries", params={"device_id": "nonexistent", "hours": 1}, headers=_auth(token))
    assert r.status_code == 404


def test_timeseries_other_user_device_403():
    token_a = _register_and_login("ts_user_a", "password123", "ts_a@example.com")
    token_b = _register_and_login("ts_user_b", "password123", "ts_b@example.com")
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token_a))
    r = client.get("/cell-data/timeseries", params={"device_id": "test_device_001", "hours": 1}, headers=_auth(token_b))
    assert r.status_code == 403


# ─────────────────── GET /stats/ ────────────────────────────────────────

def test_get_stats_empty():
    """Stats on empty DB should return zeroes."""
    token = _register_and_login()
    response = client.get("/stats/", headers=_auth(token))
    assert response.status_code == 200
    data = response.json()
    assert data["total_measurements"] == 0
    assert data["connected_devices"] == 0
    assert data["per_operator"] == []
    assert data["per_network_type"] == []
    assert data["per_device"] == []


def test_get_stats_with_data():
    token = _register_and_login()
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    response = client.get("/stats/", headers=_auth(token))
    assert response.status_code == 200
    data = response.json()
    assert data["total_measurements"] == 1
    assert data["connected_devices"] == 1
    assert len(data["per_operator"]) == 1
    assert data["per_operator"][0]["operator_name"] == "TestNet"
    assert len(data["per_network_type"]) == 1
    assert data["per_network_type"][0]["network_type"] == "4G"


def test_get_stats_date_filter_excludes_all():
    """Stats with a date range in the past should return no measurements."""
    token = _register_and_login()
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    response = client.get("/stats/", params={"from_date": "2000-01-01T00:00:00Z", "to_date": "2000-01-02T00:00:00Z"}, headers=_auth(token))
    assert response.status_code == 200
    assert response.json()["total_measurements"] == 0


def test_get_stats_date_filter_includes():
    """Stats with a date range that covers now should return measurements."""
    token = _register_and_login()
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    response = client.get("/stats/", params={"from_date": "2020-01-01T00:00:00Z", "to_date": "2099-01-01T00:00:00Z"}, headers=_auth(token))
    assert response.status_code == 200
    assert response.json()["total_measurements"] == 1


def test_stats_multiple_network_types():
    """Measurements with different network types should appear in per_network_type."""
    token = _register_and_login()
    for nt in ("2G", "3G", "4G"):
        payload = {**SAMPLE_PAYLOAD, "network_type": nt}
        client.post("/cell-data/", json=payload, headers=_auth(token))

    response = client.get("/stats/", headers=_auth(token))
    assert response.status_code == 200
    types_returned = {s["network_type"] for s in response.json()["per_network_type"]}
    assert types_returned == {"2G", "3G", "4G"}


# ─────────────────── CSV export ─────────────────────────────────────────

def test_csv_export_returns_csv():
    token = _register_and_login()
    client.post("/cell-data/", json=SAMPLE_PAYLOAD, headers=_auth(token))
    r = client.get("/cell-data/export", headers=_auth(token))
    assert r.status_code == 200
    assert "text/csv" in r.headers["content-type"]
    lines = r.text.strip().splitlines()
    assert lines[0].startswith("id,device_id")
    assert len(lines) == 2  # header + 1 data row
