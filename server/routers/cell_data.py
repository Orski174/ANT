"""
Router for POST /cell-data – accepts measurements from Android devices.
"""
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status
from sqlalchemy.orm import Session

from database import get_db
from models import Device, Measurement, NetworkType, Operator
from schemas import CellDataCreate, CellDataResponse, MeasurementItem, MeasurementListResponse

router = APIRouter(prefix="/cell-data", tags=["Cell Data"])


@router.get(
    "/",
    response_model=MeasurementListResponse,
    summary="List recent cellular measurements",
    description=(
        "Returns the most recent measurements with joined device/operator/network metadata. "
        "Intended for frontend-side filtering and sorting."
    ),
)
def list_cell_data(
    limit: int = Query(500, ge=1, le=5000, description="Maximum number of latest records to return"),
    db: Session = Depends(get_db),
) -> MeasurementListResponse:
    """Return recent measurements for dashboard views."""
    rows = (
        db.query(Measurement, Device, Operator, NetworkType)
        .join(Device, Measurement.device_id == Device.id)
        .outerjoin(Operator, Measurement.operator_id == Operator.id)
        .outerjoin(NetworkType, Measurement.network_type_id == NetworkType.id)
        .order_by(Measurement.measured_at.desc())
        .limit(limit)
        .all()
    )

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
                measured_at=measurement.measured_at,
                received_at=measurement.received_at,
            )
        )

    return MeasurementListResponse(total_items=len(items), items=items)


def _get_or_create_device(db: Session, device_id: str, model: str | None, client_ip: str) -> Device:
    """Retrieve an existing device record or create a new one, updating last-seen metadata."""
    device = db.query(Device).filter(Device.device_id == device_id).first()
    if device is None:
        device = Device(device_id=device_id, model=model)
        db.add(device)
        db.flush()  # obtain device.id before referencing it
    # Update mutable fields on every measurement
    device.last_ip = client_ip
    device.last_seen = datetime.now(timezone.utc)
    if model and device.model is None:
        device.model = model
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
        operator.name = name  # update display name if MCC/MNC matched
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
def create_cell_data(
    payload: CellDataCreate,
    request: Request,
    db: Session = Depends(get_db),
) -> CellDataResponse:
    """Store one cell measurement sent by an Android device."""
    # Determine client IP (handle reverse-proxy X-Forwarded-For header)
    client_ip: str = request.headers.get("X-Forwarded-For", request.client.host if request.client else "unknown")

    try:
        device = _get_or_create_device(db, payload.device.device_id, payload.device.model, client_ip)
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
