# Network Cell Analyzer (ANT)

A distributed system for collecting, storing, and analyzing cellular network data from Android devices.

## Architecture

```
┌─────────────────┐        REST API         ┌────────────────────┐       ┌──────────────┐
│  Android App    │ ──────────────────────► │  FastAPI Backend   │ ────► │  PostgreSQL  │
│  (Kotlin +      │  POST /cell-data/       │  (Python)          │       │  Database    │
│   Jetpack       │  GET  /stats/           │                    │       │              │
│   Compose)      │                         │  Swagger docs:     │       │              │
└─────────────────┘                         │  /docs             │       └──────────────┘
                                            └────────────────────┘
```

## Project Structure

```
ANT/
├── android-app/           # Kotlin Android application
│   ├── app/src/main/
│   │   ├── java/com/ant/networkcellanalyzer/
│   │   │   ├── data/
│   │   │   │   ├── local/        # CellDataCollector (Telephony API)
│   │   │   │   └── remote/       # Retrofit API client + Repository
│   │   │   ├── di/               # Hilt dependency injection
│   │   │   ├── domain/           # Models + Repository interface
│   │   │   ├── ui/               # Compose screens + ViewModels
│   │   │   └── worker/           # WorkManager background collection
│   │   └── res/
│   └── build.gradle.kts
├── server/                # FastAPI backend
│   ├── main.py            # App entry point
│   ├── database.py        # SQLAlchemy engine + session
│   ├── models.py          # ORM models
│   ├── schemas.py         # Pydantic request/response schemas
│   ├── routers/
│   │   ├── cell_data.py   # POST /cell-data/
│   │   └── stats.py       # GET /stats/
│   ├── tests/             # pytest test suite
│   ├── requirements.txt
│   └── Dockerfile
├── database/
│   └── init.sql           # PostgreSQL schema + indexes
├── docker-compose.yml
├── docker-compose.deploy.yml  # Compose using prebuilt Docker Hub image
├── .env.example
└── README.md
```

---

## Quick Start

### 1. Clone & configure

```bash
git clone https://github.com/Orski174/ANT.git
cd ANT
cp .env.example .env   # Edit credentials if needed
```

### 2. Start with Docker Compose

```bash
docker-compose up --build
```

This starts:
- **PostgreSQL** on port `5432`
- **FastAPI backend** on port `8000`

### 3. Open API docs

Navigate to **http://localhost:8000/docs** for Swagger UI.

---

## API Reference

### `POST /cell-data/`

Submit a cellular measurement from an Android device.

**Request body:**
```json
{
  "device": {
    "device_id": "a1b2c3d4e5f6",
    "model": "Pixel 7"
  },
  "operator_name": "T-Mobile",
  "mcc_mnc": "31026",
  "network_type": "4G",
  "signal_power_dbm": -87.5,
  "snr_db": 12.3,
  "frequency_band": "Band 66",
  "cell_id": "12345678",
  "measured_at": "2024-01-15T10:30:00Z"
}
```

**Response `201 Created`:**
```json
{
  "id": 1,
  "device_id": "a1b2c3d4e5f6",
  "network_type": "4G",
  "operator_name": "T-Mobile",
  "signal_power_dbm": -87.5,
  "snr_db": 12.3,
  "measured_at": "2024-01-15T10:30:00",
  "received_at": "2024-01-15T10:30:01.123456"
}
```

---

### `GET /stats/`

Retrieve aggregated statistics, optionally filtered by date range.

**Query parameters:**
| Parameter   | Type     | Description                       |
|-------------|----------|-----------------------------------|
| `from_date` | ISO-8601 | Start of date range (inclusive)   |
| `to_date`   | ISO-8601 | End of date range (inclusive)     |

**Example:**
```
GET /stats/?from_date=2024-01-01T00:00:00Z&to_date=2024-01-31T23:59:59Z
```

**Response `200 OK`:**
```json
{
  "from_date": "2024-01-01T00:00:00Z",
  "to_date": "2024-01-31T23:59:59Z",
  "total_measurements": 1440,
  "connected_devices": 3,
  "per_operator": [
    { "operator_name": "T-Mobile", "avg_connectivity_seconds": 600.0, "measurement_count": 720 }
  ],
  "per_network_type": [
    {
      "network_type": "4G",
      "avg_connectivity_seconds": 590.0,
      "avg_signal_power_dbm": -85.2,
      "avg_snr_db": 11.4,
      "measurement_count": 1200
    }
  ],
  "per_device": [
    {
      "device_id": "a1b2c3d4e5f6",
      "model": "Pixel 7",
      "avg_signal_power_dbm": -83.1,
      "measurement_count": 480,
      "last_seen": "2024-01-31T23:45:00"
    }
  ]
}
```

### `GET /health`

Simple liveness check.

```json
{ "status": "ok" }
```

---

## Database Schema

```sql
devices        – Registered Android devices (device_id, model, last_ip, last_seen)
operators      – Cellular operators (name, mcc_mnc)
network_types  – Technology types: 2G / 3G / 4G
measurements   – Time-series cell data (FK → devices, operators, network_types)
```

Indexes are created on:
- `measurements.measured_at` – time-based queries
- `measurements(device_id, measured_at)` – per-device time-series
- `devices.device_id` – device lookup
- `operators.mcc_mnc` – operator lookup

---

## Android App

### Features

- **Live Monitor** screen – polls cell data every 10 seconds, displays operator, network type, signal power (dBm), SNR/SINR, frequency band, cell ID
- **Statistics** screen – fetches server stats with date-range picker (from/to), shows per-operator, per-network-type, and per-device summaries
- **Background collection** via WorkManager (10-second cadence)
- **Hilt** dependency injection
- **Retrofit + Moshi** for REST API calls
- **Jetpack Compose** + Material3 UI

### Required Permissions

```xml
ACCESS_FINE_LOCATION    <!-- Read cell info (API 29+) -->
READ_PHONE_STATE        <!-- Read telephony state -->
INTERNET                <!-- API calls to backend -->
```

### Configuration

The default server URL is `BuildConfig.SERVER_BASE_URL`, set once in `defaultConfig` in `android/app/build.gradle.kts` for all build types. It ships as the placeholder `https://ant.example.invalid/`, which does not resolve: set it to your server before building, for example:

```kotlin
// Android emulator → backend on the host machine
buildConfigField("String", "SERVER_BASE_URL", "\"http://10.0.2.2:8000/\"")

// Your deployed server
buildConfigField("String", "SERVER_BASE_URL", "\"https://your-server.example/\"")
```

The login and register screens use this build-time URL, so a fresh install can only sign in once it points at a reachable server. After you sign in, the Settings screen can change the URL at runtime. That value is stored on the device and overrides the build-time default.

---

## Development

### Backend (server-only, no Docker)

```bash
cd server
pip install -r requirements.txt
# Start with SQLite for local dev (PostgreSQL not required)
DATABASE_URL=sqlite:///./dev.db uvicorn main:app --reload
```

### Run Tests

```bash
cd server
pip install -r requirements.txt pytest
pytest tests/ -v
```

### Android App

Open `android-app/` in **Android Studio Hedgehog (2023.1.1)** or later. Build and run on a physical device or emulator with API 26+.

> **Note:** Location permission must be granted on the device for cell info to be available. The emulator may return empty cell info.

### Docker Hub image deployment (GitHub Actions)

The repo now includes [`.github/workflows/dockerhub-deploy.yml`](.github/workflows/dockerhub-deploy.yml), which:

- builds `server/Dockerfile`
- pushes to Docker Hub as `${DOCKERHUB_USERNAME}/ant-server`
- publishes tags: `latest` (on `main`), `sha-*`, and `v*` tag names

Required repository secrets:

- `DOCKERHUB_USERNAME`
- `DOCKERHUB_TOKEN`

To run with the published image, use [docker-compose.deploy.yml](docker-compose.deploy.yml):

```bash
docker compose -f docker-compose.deploy.yml up -d
```

Set `SERVER_IMAGE` in your `.env` if you want a specific image/tag.

---

## Environment Variables

| Variable            | Default           | Description                    |
|---------------------|-------------------|--------------------------------|
| `POSTGRES_USER`     | `ant_user`        | PostgreSQL username            |
| `POSTGRES_PASSWORD` | `ant_password`    | PostgreSQL password            |
| `POSTGRES_DB`       | `ant_db`          | PostgreSQL database name       |
| `DATABASE_URL`      | (constructed)     | Full SQLAlchemy connection URL |
| `HOST`              | `0.0.0.0`         | Server bind host               |
| `PORT`              | `8000`            | Server bind port               |
| `DEBUG`             | `false`           | Enable reload/debug logging    |
