"""
Router for cell-data endpoints.

  POST /cell-data/            – submit a measurement (auth required)
  GET  /cell-data/            – list recent measurements (auth required)
  GET  /cell-data/timeseries  – signal time-series for a device (auth required)
  GET  /cell-data/export      – streaming CSV export (auth required)
"""
from datetime import datetime, timedelta, timezone
from io import StringIO

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response, status
from sqlalchemy.orm import Session

from database import get_db
from limiter import limiter
from models import Device, Measurement, NetworkType, Operator, User
from routers.auth import get_current_user
from schemas import (
    CellDataCreate,
    CellDataResponse,
    MeasurementItem,
    MeasurementListResponse,
    TimeseriesPoint,
    TimeseriesResponse,
)

router = APIRouter(prefix="/cell-data", tags=["Cell Data"])


# ── List measurements ──────────────────────────────────────────────────────────

@router.get(
    "/",
    response_model=MeasurementListResponse,
    summary="List recent cellular measurements",
    description=(
        "Returns the most recent measurements with joined device/operator/network metadata. "
        "Results are scoped to the authenticated user's devices (admins see all)."
    ),
)
def list_cell_data(
    limit: int = Query(500, ge=1, le=5000, description="Maximum number of latest records to return"),
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> MeasurementListResponse:
    """Return recent measurements for the authenticated user."""
    q = (
        db.query(Measurement, Device, Operator, NetworkType)
        .join(Device, Measurement.device_id == Device.id)
        .outerjoin(Operator, Measurement.operator_id == Operator.id)
        .outerjoin(NetworkType, Measurement.network_type_id == NetworkType.id)
        .order_by(Measurement.measured_at.desc())
    )
    if not current_user.is_admin:
        q = q.filter(Device.user_id == current_user.id)

    rows = q.limit(limit).all()

    items: list[MeasurementItem] = []
    for measurement, device, operator, network_type in rows:
        items.append(
            MeasurementItem(
                id=measurement.id,
                device_id=device.device_id,
                device_model=device.model,
                operator_name=operator.name if operator else None,
                mcc_mnc=operator.mcc_mnc if operator else None,
                network_type=network_type.name if network_type else None,
                signal_power_dbm=measurement.signal_power_dbm,
                snr_db=measurement.snr_db,
                frequency_band=measurement.frequency_band,
                cell_id=measurement.cell_id,
                latitude=measurement.latitude,
                longitude=measurement.longitude,
                measured_at=measurement.measured_at,
                received_at=measurement.received_at,
            )
        )

    return MeasurementListResponse(total_items=len(items), items=items)


# ── Timeseries ─────────────────────────────────────────────────────────────────

@router.get(
    "/timeseries",
    response_model=TimeseriesResponse,
    summary="Signal time-series for a device",
    description=(
        "Returns all measurements for the given device within the last `hours` window, "
        "sorted chronologically. Intended for charting."
    ),
)
def get_timeseries(
    device_id: str = Query(..., description="The device's string identifier (Android ID)"),
    hours: int = Query(24, ge=1, le=168, description="Look-back window in hours (max 168 = 1 week)"),
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> TimeseriesResponse:
    """Return chronological signal measurements for a specific device."""
    device = db.query(Device).filter(Device.device_id == device_id).first()
    if device is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Device not found")
    if not current_user.is_admin and device.user_id != current_user.id:
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Access denied")

    since = datetime.now(timezone.utc) - timedelta(hours=hours)
    rows = (
        db.query(Measurement, NetworkType)
        .outerjoin(NetworkType, Measurement.network_type_id == NetworkType.id)
        .filter(
            Measurement.device_id == device.id,
            Measurement.measured_at >= since,
        )
        .order_by(Measurement.measured_at.asc())
        .all()
    )

    points = [
        TimeseriesPoint(
            timestamp=m.measured_at,
            signal_power_dbm=m.signal_power_dbm,
            snr_db=m.snr_db,
            network_type=nt.name if nt else None,
            latitude=m.latitude,
            longitude=m.longitude,
        )
        for m, nt in rows
    ]

    return TimeseriesResponse(device_id=device_id, hours=hours, points=points)


# ── CSV Export ─────────────────────────────────────────────────────────────────

@router.get(
    "/export",
    summary="Export measurements as CSV",
    description="Streams all measurements visible to the authenticated user as a CSV file.",
    response_class=Response,
)
def export_csv(
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> Response:
    """Export measurements for the current user as a downloadable CSV."""
    q = (
        db.query(Measurement, Device, Operator, NetworkType)
        .join(Device, Measurement.device_id == Device.id)
        .outerjoin(Operator, Measurement.operator_id == Operator.id)
        .outerjoin(NetworkType, Measurement.network_type_id == NetworkType.id)
        .order_by(Measurement.measured_at.desc())
    )
    if not current_user.is_admin:
        q = q.filter(Device.user_id == current_user.id)

    buf = StringIO()
    buf.write(
        "id,device_id,device_model,operator_name,mcc_mnc,network_type,"
        "signal_power_dbm,snr_db,frequency_band,cell_id,latitude,longitude,"
        "measured_at,received_at\n"
    )
    for measurement, device, operator, network_type in q.all():
        buf.write(
            f"{measurement.id},"
            f"{_csv_val(device.device_id)},"
            f"{_csv_val(device.model)},"
            f"{_csv_val(operator.name if operator else None)},"
            f"{_csv_val(operator.mcc_mnc if operator else None)},"
            f"{_csv_val(network_type.name if network_type else None)},"
            f"{_csv_val(measurement.signal_power_dbm)},"
            f"{_csv_val(measurement.snr_db)},"
            f"{_csv_val(measurement.frequency_band)},"
            f"{_csv_val(measurement.cell_id)},"
            f"{_csv_val(measurement.latitude)},"
            f"{_csv_val(measurement.longitude)},"
            f"{measurement.measured_at.isoformat()},"
            f"{measurement.received_at.isoformat()}\n"
        )

    return Response(
        content=buf.getvalue(),
        media_type="text/csv",
        headers={"Content-Disposition": "attachment; filename=measurements.csv"},
    )


def _csv_val(v: object) -> str:
    """Format a value for CSV output, quoting strings that contain commas."""
    if v is None:
        return ""
    s = str(v)
    if "," in s or '"' in s:
        s = '"' + s.replace('"', '""') + '"'
    return s


# ── Submit measurement ─────────────────────────────────────────────────────────

def _get_or_create_device(
    db: Session, device_id: str, model: str | None, client_ip: str, user_id: int
) -> Device:
    """Retrieve an existing device record or create a new one, updating last-seen metadata."""
    device = db.query(Device).filter(Device.device_id == device_id).first()
    if device is None:
        device = Device(device_id=device_id, model=model, user_id=user_id)
        db.add(device)
        db.flush()
    device.last_ip = client_ip
    device.last_seen = datetime.now(timezone.utc)
    if model and device.model is None:
        device.model = model
    # Stamp user_id if not yet set (e.g., device existed before auth was added)
    if device.user_id is None:
        device.user_id = user_id
    return device


def _get_or_create_operator(db: Session, name: str | None, mcc_mnc: str | None) -> Operator | None:
    """Retrieve or create an operator record, or return None if no operator data provided."""
    if not name and not mcc_mnc:
        return None
    query = db.query(Operator)
    if mcc_mnc:
        query = query.filter(Operator.mcc_mnc == mcc_mnc)
    elif name:
        query = query.filter(Operator.name == name, Operator.mcc_mnc.is_(None))
    operator = query.first()
    if operator is None:
        operator = Operator(name=name or "Unknown", mcc_mnc=mcc_mnc)
        db.add(operator)
        db.flush()
    elif name and operator.name != name:
        operator.name = name
    return operator


def _get_or_create_network_type(db: Session, name: str | None) -> NetworkType | None:
    """Retrieve or create a network type record."""
    if not name:
        return None
    nt = db.query(NetworkType).filter(NetworkType.name == name).first()
    if nt is None:
        nt = NetworkType(name=name)
        db.add(nt)
        db.flush()
    return nt


@router.post(
    "/",
    response_model=CellDataResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Submit a cellular measurement",
    description="Accepts a single cell measurement from an Android device and persists it.",
)
@limiter.limit("60/minute")
def create_cell_data(
    request: Request,  # required by slowapi
    payload: CellDataCreate,
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> CellDataResponse:
    """Store one cell measurement sent by an Android device."""
    client_ip: str = request.headers.get(
        "X-Forwarded-For", request.client.host if request.client else "unknown"
    )

    try:
        device = _get_or_create_device(
            db, payload.device.device_id, payload.device.model, client_ip, current_user.id
        )
        operator = _get_or_create_operator(db, payload.operator_name, payload.mcc_mnc)
        network_type = _get_or_create_network_type(db, payload.network_type)

        measurement = Measurement(
            device_id=device.id,
            operator_id=operator.id if operator else None,
            network_type_id=network_type.id if network_type else None,
            signal_power_dbm=payload.signal_power_dbm,
            snr_db=payload.snr_db,
            frequency_band=payload.frequency_band,
            cell_id=payload.cell_id,
            latitude=payload.latitude,
            longitude=payload.longitude,
            measured_at=payload.measured_at,
        )
        db.add(measurement)
        db.commit()
        db.refresh(measurement)

        return CellDataResponse(
            id=measurement.id,
            device_id=device.device_id,
            network_type=network_type.name if network_type else None,
            operator_name=operator.name if operator else None,
            signal_power_dbm=measurement.signal_power_dbm,
            snr_db=measurement.snr_db,
            measured_at=measurement.measured_at,
            received_at=measurement.received_at,
        )
    except Exception as exc:
        db.rollback()
        raise HTTPException(status_code=status.HTTP_500_INTERNAL_SERVER_ERROR, detail=str(exc)) from exc
