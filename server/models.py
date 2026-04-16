"""
SQLAlchemy ORM models for the Network Cell Analyzer database.

Tables:
  - users        : Registered user accounts
  - devices      : Registered Android devices (owned by a user)
  - operators    : Cellular network operators
  - network_types: Network technology types (2G/3G/4G/5G)
  - measurements : Time-series cell measurements from devices
"""
from datetime import datetime, timezone

from sqlalchemy import (
    BigInteger,
    Boolean,
    DateTime,
    Float,
    ForeignKey,
    Index,
    Integer,
    String,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from database import Base


class User(Base):
    """Represents a registered user account."""

    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, index=True)
    username: Mapped[str] = mapped_column(String(64), unique=True, nullable=False, index=True)
    email: Mapped[str] = mapped_column(String(256), unique=True, nullable=False, index=True)
    hashed_password: Mapped[str] = mapped_column(String(256), nullable=False)
    is_admin: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    created_at: Mapped[datetime] = mapped_column(
        DateTime, default=lambda: datetime.now(timezone.utc), nullable=False
    )

    devices: Mapped[list["Device"]] = relationship("Device", back_populates="owner")


class Device(Base):
    """Represents a registered Android device."""

    __tablename__ = "devices"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, index=True)
    device_id: Mapped[str] = mapped_column(String(64), unique=True, nullable=False, index=True)
    model: Mapped[str | None] = mapped_column(String(128), nullable=True)
    last_ip: Mapped[str | None] = mapped_column(String(45), nullable=True)  # supports IPv6
    last_seen: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    created_at: Mapped[datetime] = mapped_column(
        DateTime, default=lambda: datetime.now(timezone.utc), nullable=False
    )
    # Nullable for migration safety; populated for all new devices
    user_id: Mapped[int | None] = mapped_column(
        Integer, ForeignKey("users.id"), nullable=True, index=True
    )

    owner: Mapped["User | None"] = relationship("User", back_populates="devices")
    measurements: Mapped[list["Measurement"]] = relationship("Measurement", back_populates="device")


class Operator(Base):
    """Represents a cellular network operator."""

    __tablename__ = "operators"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, index=True)
    name: Mapped[str] = mapped_column(String(128), nullable=False)
    mcc_mnc: Mapped[str | None] = mapped_column(String(16), nullable=True, unique=True, index=True)

    __table_args__ = (UniqueConstraint("name", "mcc_mnc", name="uq_operator_name_mccmnc"),)

    measurements: Mapped[list["Measurement"]] = relationship("Measurement", back_populates="operator")


class NetworkType(Base):
    """Represents a network technology (e.g., 2G, 3G, 4G)."""

    __tablename__ = "network_types"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, index=True)
    name: Mapped[str] = mapped_column(String(16), nullable=False, unique=True)  # e.g. "4G"

    measurements: Mapped[list["Measurement"]] = relationship("Measurement", back_populates="network_type")


class Measurement(Base):
    """Time-series measurement of cell data from a device."""

    __tablename__ = "measurements"

    id: Mapped[int] = mapped_column(
        BigInteger().with_variant(Integer, "sqlite"), primary_key=True, index=True
    )
    device_id: Mapped[int] = mapped_column(Integer, ForeignKey("devices.id"), nullable=False)
    operator_id: Mapped[int | None] = mapped_column(Integer, ForeignKey("operators.id"), nullable=True)
    network_type_id: Mapped[int | None] = mapped_column(Integer, ForeignKey("network_types.id"), nullable=True)

    # Raw cell data
    signal_power_dbm: Mapped[float | None] = mapped_column(Float, nullable=True)
    snr_db: Mapped[float | None] = mapped_column(Float, nullable=True)
    frequency_band: Mapped[str | None] = mapped_column(String(32), nullable=True)
    cell_id: Mapped[str | None] = mapped_column(String(64), nullable=True)

    # Optional GPS location (last known cached position from device)
    latitude: Mapped[float | None] = mapped_column(Float, nullable=True)
    longitude: Mapped[float | None] = mapped_column(Float, nullable=True)

    # Timestamp reported by the device (client-side)
    measured_at: Mapped[datetime] = mapped_column(DateTime, nullable=False)
    # Timestamp when the server received the measurement
    received_at: Mapped[datetime] = mapped_column(DateTime, default=lambda: datetime.now(timezone.utc), nullable=False)

    device: Mapped["Device"] = relationship("Device", back_populates="measurements")
    operator: Mapped["Operator"] = relationship("Operator", back_populates="measurements")
    network_type: Mapped["NetworkType"] = relationship("NetworkType", back_populates="measurements")

    __table_args__ = (
        # Composite index for efficient time-range queries filtered by device
        Index("ix_measurements_device_measured_at", "device_id", "measured_at"),
        # Index for time-range queries without device filter
        Index("ix_measurements_measured_at", "measured_at"),
    )
