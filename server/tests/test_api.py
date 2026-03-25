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
from main import app  # noqa: E402

Base.metadata.create_all(bind=_engine)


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
    from models import Device, Measurement, NetworkType, Operator
    db = _SessionFactory()
    try:
        db.query(Measurement).delete()
        db.query(Operator).delete()
        db.query(NetworkType).delete()
        db.query(Device).delete()
        db.commit()
    finally:
        db.close()
    yield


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


# ─────────────────── POST /cell-data/ ───────────────────────────────────

def test_post_cell_data_success():
    response = client.post("/cell-data/", json=SAMPLE_PAYLOAD)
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
    minimal = {
        "device": {"device_id": "min_device"},
        "measured_at": datetime.now(timezone.utc).isoformat(),
    }
    response = client.post("/cell-data/", json=minimal)
    assert response.status_code == 201
    data = response.json()
    assert data["device_id"] == "min_device"
    assert data["network_type"] is None
    assert data["operator_name"] is None


def test_post_cell_data_invalid_payload():
    """Missing required fields should return 422."""
    response = client.post("/cell-data/", json={"operator_name": "X"})
    assert response.status_code == 422


def test_post_cell_data_deduplicates_device():
    """Posting multiple measurements for the same device should reuse the device record."""
    for _ in range(3):
        r = client.post("/cell-data/", json=SAMPLE_PAYLOAD)
        assert r.status_code == 201

    stats_r = client.get("/stats/")
    assert stats_r.status_code == 200
    stats = stats_r.json()
    assert stats["connected_devices"] == 1  # same device
    assert stats["total_measurements"] == 3


def test_list_cell_data_returns_joined_items():
    response = client.post("/cell-data/", json=SAMPLE_PAYLOAD)
    assert response.status_code == 201

    list_response = client.get("/cell-data/")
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
    for idx in range(3):
        payload = {
            **SAMPLE_PAYLOAD,
            "device": {"device_id": f"device_{idx}", "model": "Test Phone"},
            "cell_id": str(idx),
        }
        response = client.post("/cell-data/", json=payload)
        assert response.status_code == 201

    list_response = client.get("/cell-data/", params={"limit": 2})
    assert list_response.status_code == 200
    data = list_response.json()
    assert data["total_items"] == 2
    assert len(data["items"]) == 2


# ─────────────────── GET /stats/ ────────────────────────────────────────

def test_get_stats_empty():
    """Stats on empty DB should return zeroes."""
    response = client.get("/stats/")
    assert response.status_code == 200
    data = response.json()
    assert data["total_measurements"] == 0
    assert data["connected_devices"] == 0
    assert data["per_operator"] == []
    assert data["per_network_type"] == []
    assert data["per_device"] == []


def test_get_stats_with_data():
    client.post("/cell-data/", json=SAMPLE_PAYLOAD)
    response = client.get("/stats/")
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
    client.post("/cell-data/", json=SAMPLE_PAYLOAD)
    response = client.get("/stats/", params={"from_date": "2000-01-01T00:00:00Z", "to_date": "2000-01-02T00:00:00Z"})
    assert response.status_code == 200
    assert response.json()["total_measurements"] == 0


def test_get_stats_date_filter_includes():
    """Stats with a date range that covers now should return measurements."""
    client.post("/cell-data/", json=SAMPLE_PAYLOAD)
    from_dt = "2020-01-01T00:00:00Z"
    to_dt = "2099-01-01T00:00:00Z"
    response = client.get("/stats/", params={"from_date": from_dt, "to_date": to_dt})
    assert response.status_code == 200
    assert response.json()["total_measurements"] == 1


def test_stats_multiple_network_types():
    """Measurements with different network types should appear in per_network_type."""
    for nt in ("2G", "3G", "4G"):
        payload = {**SAMPLE_PAYLOAD, "network_type": nt}
        client.post("/cell-data/", json=payload)

    response = client.get("/stats/")
    assert response.status_code == 200
    types_returned = {s["network_type"] for s in response.json()["per_network_type"]}
    assert types_returned == {"2G", "3G", "4G"}
