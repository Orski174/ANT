"""
Router for GET /stats – returns aggregated statistics with optional date-range filtering.
"""
from datetime import datetime

from fastapi import APIRouter, Depends, Query
from sqlalchemy import func
from sqlalchemy.orm import Session

from database import get_db
from models import Device, Measurement, NetworkType, Operator, User
from routers.auth import get_current_user
from schemas import DeviceStats, NetworkTypeStats, OperatorStats, StatsResponse

router = APIRouter(prefix="/stats", tags=["Statistics"])


@router.get(
    "/",
    response_model=StatsResponse,
    summary="Get aggregated statistics",
    description=(
        "Returns aggregated cellular statistics scoped to the authenticated user's devices. "
        "Admin users see all data. "
        "Results can be filtered with `from_date` and `to_date` query parameters (ISO-8601)."
    ),
)
def get_stats(
    from_date: datetime | None = Query(None, description="Start of date range (inclusive), ISO-8601"),
    to_date: datetime | None = Query(None, description="End of date range (inclusive), ISO-8601"),
    db: Session = Depends(get_db),
    current_user: User = Depends(get_current_user),
) -> StatsResponse:
    """
    Compute and return statistics across all measurements for the current user,
    optionally within a date window. Admins see all devices.

    Returns:
        - Average connectivity time per operator
        - Average connectivity time per network type
        - Average signal power per network type
        - Average SNR/SINR per network type
        - Average signal power per device
    """
    base_q = db.query(Measurement).join(Device, Measurement.device_id == Device.id)
    if not current_user.is_admin:
        base_q = base_q.filter(Device.user_id == current_user.id)
    if from_date:
        base_q = base_q.filter(Measurement.measured_at >= from_date)
    if to_date:
        base_q = base_q.filter(Measurement.measured_at <= to_date)

    total = base_q.count()

    # ── Connected devices ──────────────────────────────────────────────────────
    # "Connected" = devices that have at least one measurement in the date range
    connected_device_ids = (
        base_q.with_entities(Measurement.device_id).distinct().subquery()
    )
    connected_devices = db.query(func.count()).select_from(connected_device_ids).scalar() or 0

    # ── Per-operator stats ─────────────────────────────────────────────────────
    # "Average connectivity time" is approximated as the observation window
    # (max_measured_at - min_measured_at) per operator within the date range.
    # This represents how long the operator was observed, not per-device session duration.
    operator_rows = (
        base_q.join(Operator, Measurement.operator_id == Operator.id)
        .with_entities(
            Operator.name,
            func.count(Measurement.id).label("cnt"),
            func.min(Measurement.measured_at).label("min_ts"),
            func.max(Measurement.measured_at).label("max_ts"),
        )
        .group_by(Operator.name)
        .all()
    )
    per_operator: list[OperatorStats] = []
    for row in operator_rows:
        span = (row.max_ts - row.min_ts).total_seconds() if row.min_ts and row.max_ts else 0.0
        per_operator.append(
            OperatorStats(
                operator_name=row.name,
                avg_connectivity_seconds=round(span, 2),
                measurement_count=row.cnt,
            )
        )

    # ── Per-network-type stats ─────────────────────────────────────────────────
    # "Average connectivity time" is approximated as the observation window
    # (max_measured_at - min_measured_at) per network type.
    # This represents the total span over which this technology was seen.
    nt_rows = (
        base_q.join(NetworkType, Measurement.network_type_id == NetworkType.id)
        .with_entities(
            NetworkType.name,
            func.count(Measurement.id).label("cnt"),
            func.avg(Measurement.signal_power_dbm).label("avg_sig"),
            func.avg(Measurement.snr_db).label("avg_snr"),
            func.min(Measurement.measured_at).label("min_ts"),
            func.max(Measurement.measured_at).label("max_ts"),
        )
        .group_by(NetworkType.name)
        .all()
    )
    per_network_type: list[NetworkTypeStats] = []
    for row in nt_rows:
        span = (row.max_ts - row.min_ts).total_seconds() if row.min_ts and row.max_ts else 0.0
        per_network_type.append(
            NetworkTypeStats(
                network_type=row.name,
                avg_connectivity_seconds=round(span, 2),
                avg_signal_power_dbm=round(row.avg_sig, 2) if row.avg_sig is not None else None,
                avg_snr_db=round(row.avg_snr, 2) if row.avg_snr is not None else None,
                measurement_count=row.cnt,
            )
        )

    # ── Per-device stats ───────────────────────────────────────────────────────
    # Device is already joined in base_q; do not re-join here.
    device_rows = (
        base_q.with_entities(
            Device.device_id,
            Device.model,
            Device.last_seen,
            func.count(Measurement.id).label("cnt"),
            func.avg(Measurement.signal_power_dbm).label("avg_sig"),
        )
        .group_by(Device.device_id, Device.model, Device.last_seen)
        .all()
    )
    per_device: list[DeviceStats] = []
    for row in device_rows:
        per_device.append(
            DeviceStats(
                device_id=row.device_id,
                model=row.model,
                avg_signal_power_dbm=round(row.avg_sig, 2) if row.avg_sig is not None else None,
                measurement_count=row.cnt,
                last_seen=row.last_seen,
            )
        )

    return StatsResponse(
        from_date=from_date,
        to_date=to_date,
        total_measurements=total,
        connected_devices=connected_devices,
        per_operator=per_operator,
        per_network_type=per_network_type,
        per_device=per_device,
    )
