"""
Pydantic schemas for request validation and response serialization.
"""
from datetime import datetime, timezone
from typing import Annotated

from pydantic import BaseModel, EmailStr, Field
from pydantic.functional_serializers import PlainSerializer


def _utc_isoformat(v: datetime) -> str:
    """Serialise a datetime to ISO-8601 with a Z UTC suffix.

    Naive datetimes are assumed to be UTC (as stored by SQLAlchemy's
    DateTime columns backed by PostgreSQL TIMESTAMP WITHOUT TIME ZONE).
    """
    if v.tzinfo is None:
        return v.isoformat() + "Z"
    return v.astimezone(timezone.utc).isoformat().replace("+00:00", "Z")


# Annotated datetime type that always serialises to ISO-8601 with Z suffix
UtcDatetime = Annotated[datetime, PlainSerializer(_utc_isoformat, return_type=str, when_used="json")]


# ─────────────────── Auth ───────────────────

class UserCreate(BaseModel):
    """Payload for POST /auth/register."""
    username: str = Field(..., min_length=3, max_length=64)
    email: EmailStr
    password: str = Field(..., min_length=8)


class UserResponse(BaseModel):
    """User details returned after registration or profile lookup."""
    id: int
    username: str
    email: str
    is_admin: bool
    created_at: UtcDatetime

    model_config = {"from_attributes": True}


class Token(BaseModel):
    """JWT access token response."""
    access_token: str
    token_type: str = "bearer"


# ─────────────────── Device ───────────────────

class DeviceInfo(BaseModel):
    """Minimal device metadata sent along with a measurement."""
    device_id: str = Field(..., description="Unique device identifier (e.g., Android ID)")
    model: str | None = Field(None, description="Device model name")


# ─────────────────── Cell Data ───────────────────

class CellDataCreate(BaseModel):
    """Payload for POST /cell-data – a single measurement from a device."""
    device: DeviceInfo
    operator_name: str | None = Field(None, description="Carrier/operator name")
    mcc_mnc: str | None = Field(None, description="MCC+MNC of the operator (e.g., '26001')")
    network_type: str | None = Field(None, description="Network technology: 2G, 3G, 4G, 5G")
    signal_power_dbm: float | None = Field(None, description="Signal power in dBm")
    snr_db: float | None = Field(None, description="Signal-to-Noise Ratio in dB")
    frequency_band: str | None = Field(None, description="Frequency band (e.g., 'Band 3')")
    cell_id: str | None = Field(None, description="Cell tower identifier")
    measured_at: datetime = Field(..., description="ISO-8601 timestamp of measurement (device clock)")
    latitude: float | None = Field(None, description="Last known GPS latitude of device")
    longitude: float | None = Field(None, description="Last known GPS longitude of device")

    model_config = {
        "json_schema_extra": {
            "example": {
                "device": {"device_id": "a1b2c3d4e5f6", "model": "Pixel 7"},
                "operator_name": "T-Mobile",
                "mcc_mnc": "31026",
                "network_type": "4G",
                "signal_power_dbm": -87.5,
                "snr_db": 12.3,
                "frequency_band": "Band 66",
                "cell_id": "12345678",
                "measured_at": "2024-01-15T10:30:00Z",
            }
        }
    }


class CellDataResponse(BaseModel):
    """Response returned after successfully storing a measurement."""
    id: int
    device_id: str
    network_type: str | None
    operator_name: str | None
    signal_power_dbm: float | None
    snr_db: float | None
    measured_at: UtcDatetime
    received_at: UtcDatetime

    model_config = {"from_attributes": True}


class MeasurementItem(BaseModel):
    """Single measurement item returned by GET /cell-data."""
    id: int
    device_id: str
    device_model: str | None
    operator_name: str | None
    mcc_mnc: str | None
    network_type: str | None
    signal_power_dbm: float | None
    snr_db: float | None
    frequency_band: str | None
    cell_id: str | None
    latitude: float | None
    longitude: float | None
    measured_at: UtcDatetime
    received_at: UtcDatetime


class MeasurementListResponse(BaseModel):
    """Collection response for GET /cell-data."""
    total_items: int
    items: list[MeasurementItem]


# ─────────────────── Stats ───────────────────

class OperatorStats(BaseModel):
    """Statistics aggregated per operator."""
    operator_name: str
    avg_connectivity_seconds: float = Field(..., description="Average connectivity duration in seconds")
    measurement_count: int


class NetworkTypeStats(BaseModel):
    """Statistics aggregated per network type (2G/3G/4G)."""
    network_type: str
    avg_connectivity_seconds: float
    avg_signal_power_dbm: float | None
    avg_snr_db: float | None
    measurement_count: int


class DeviceStats(BaseModel):
    """Statistics aggregated per device."""
    device_id: str
    model: str | None
    avg_signal_power_dbm: float | None
    measurement_count: int
    last_seen: UtcDatetime | None


class StatsResponse(BaseModel):
    """Full statistics response returned by GET /stats."""
    from_date: UtcDatetime | None
    to_date: UtcDatetime | None
    total_measurements: int
    connected_devices: int
    per_operator: list[OperatorStats]
    per_network_type: list[NetworkTypeStats]
    per_device: list[DeviceStats]

    model_config = {
        "json_schema_extra": {
            "example": {
                "from_date": "2024-01-01T00:00:00Z",
                "to_date": "2024-01-31T23:59:59Z",
                "total_measurements": 1440,
                "connected_devices": 3,
                "per_operator": [
                    {"operator_name": "T-Mobile", "avg_connectivity_seconds": 600.0, "measurement_count": 720}
                ],
                "per_network_type": [
                    {
                        "network_type": "4G",
                        "avg_connectivity_seconds": 590.0,
                        "avg_signal_power_dbm": -85.2,
                        "avg_snr_db": 11.4,
                        "measurement_count": 1200,
                    }
                ],
                "per_device": [
                    {
                        "device_id": "a1b2c3d4e5f6",
                        "model": "Pixel 7",
                        "avg_signal_power_dbm": -83.1,
                        "measurement_count": 480,
                        "last_seen": "2024-01-31T23:45:00Z",
                    }
                ],
            }
        }
    }


# ─────────────────── Timeseries ───────────────────

class TimeseriesPoint(BaseModel):
    """A single data point in a signal time-series response."""
    timestamp: UtcDatetime
    signal_power_dbm: float | None
    snr_db: float | None
    network_type: str | None
    latitude: float | None
    longitude: float | None


class TimeseriesResponse(BaseModel):
    """Signal time-series for a single device over a given hour window."""
    device_id: str
    hours: int
    points: list[TimeseriesPoint]
