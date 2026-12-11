🚌 A Bus Tracking System

[![Build Status](https://github.com/JonathanMwangiMaina/bus-tracking-system/actions/workflows/maven.yml/badge.svg)](https://github.com/JonathanMwangiMaina/bus-tracking-system/actions)
[![Deployment: Railway](https://img.shields.io/badge/Deployment-Railway-0b0d0e?logo=railway)](https://railway.com)

A professional, real-time bus tracking and management solution designed for bus transit systems. This project demonstrates high-concurrency handling, background simulation logic, and secure RESTful communication.

## 🌟 Key Features
- **Embedded Jetty 11 Engine:** High-performance Jakarta Servlet 6.0 request handling with graceful shutdown.
- **Real-Time GPS Ingestion:** `POST /api/v1/buses/{busId}/location` endpoint for driver GPS telemetry with accuracy, speed, heading.
- **Server-Sent Events (SSE) Live Streaming:** `/api/v1/buses/stream` — HTTP/2 native, proxy/firewall friendly, auto-reconnect, no WebSocket complexity.
- **SQLite Production-Ready:** WAL mode, schema migrations (v1–v4), UTC timestamps, indexes on `bus_id`, `recorded_at`, foreign keys.
- **Hardened Authentication & RBAC:** BCrypt (cost 12), JWT with env-based secret (256-bit HS256), roles `STUDENT`, `DRIVER`, `ADMIN`, driver-bus binding.
- **Standardized REST API:** `/api/v1/*` with DTOs, structured JSON errors (`{"error","message","timestamp"}`), proper HTTP status codes.
- **Health Probes:** `/live` (liveness), `/ready` (readiness + DB write check) for Kubernetes/Docker.
- **Production Deployment Artifacts:** Multi-stage `Dockerfile` (eclipse-temurin:17-jre-alpine), `docker-compose.yml`, non-root user, HEALTHCHECK.
- **Interactive Dashboard:** Real-time map visualization using Leaflet.js and OpenStreetMap.

## 🏗️ Architecture
The system follows a strict **Layered Architecture** to ensure maintainability:
- **`api/`**: Jakarta Servlets (`BusServlet`, `AuthServlet`, `HealthCheckServlet`) handling REST logic, SSE endpoint, and JSON responses via Jackson.
- **`api/filter/`**: `AuthFilter` enforcing RBAC on `/api/v1/*`.
- **`service/`**: Business logic including `GPSDataSimulator` (optional, env-gated).
- **`util/`**: Infrastructure tools including `DatabaseManager` (SQLite, WAL, migrations) and `JwtUtil` (JWT, env-secret, role claims).
- **`dto/`**: API request/response records (decoupled from DB models).
- **`model/`**: POJO classes (`Bus`, `BusStop`, `Route`, `Schedule`) representing system data entities.
- **`config/`**: `RouteConfigLoader` for JSON-based route configuration.

## 🚀 Getting Started

### Prerequisites
- Java 17+
- Maven 3.8+

### Local Build & Run
1. Clone the repository:
   ```bash
   git clone https://github.com/JonathanMwangiMaina/bus-tracking-system.git
   ```
2. Configure environment (copy `.env.example` to `.env` and edit):
   ```bash
   cp .env.example .env
   # Set JWT_SECRET (required in prod), ADMIN_INIT_PASSWORD, etc.
   ```
3. Package the application (Uber-JAR):
   ```bash
   mvn clean package -DskipTests
   ```
4. Run the JAR:
   ```bash
   java -jar target/bus-tracking-system-1.0.0-SNAPSHOT.jar
   ```
   Server starts on `PORT` (default 8080). Health: `GET /live`, `GET /ready`.

### Docker
```bash
docker compose up --build
```
Uses `docker-compose.yml` with volume `bus_data:/app/data`.

## 🔐 Environment Variables
| Variable | Default | Required | Description |
|----------|---------|----------|-------------|
| `PORT` | `8080` | No | HTTP server port |
| `DB_PATH` | `data/bus_tracking.db` | No | SQLite file path (parent dirs auto-created) |
| `JWT_SECRET` | — | **Yes (prod)** | Base64 or raw string ≥32 bytes; dev fallback if `ENV=dev` |
| `ENV` | `prod` | No | `dev` enables ephemeral JWT key & short secret warning |
| `ENABLE_SIMULATOR` | `false` | No | Set `true` to enable 2s GPS jitter simulator |
| `ADMIN_INIT_PASSWORD` | — | No | Seeds `admin`/`ADMIN` user on first run if set |

## 📡 API Contract (Android-Ready)

**Base:** `https://<host>/api/v1`  
**Auth:** `Authorization: Bearer <jwt>`

| Method | Endpoint | Roles | Request | Response |
|--------|----------|-------|---------|----------|
| `POST` | `/login` | Public | `{"username","password"}` | `{token, user:{id,username,role,assignedBusId}}` |
| `POST` | `/register` | Public | `{"username","password","role","assignedBusId?"}` | Same as login (201) |
| `GET` | `/buses` | All | — | `[BusResponse]` |
| `GET` | `/buses/{busId}` | All | — | `BusResponse` |
| `GET` | `/buses/{busId}/location` | All | — | `BusLocationResponse` |
| `GET` | `/buses/{busId}/locations?limit=100` | All | — | `[BusLocationResponse]` |
| `GET` | `/buses/{busId}/passengers` | All | — | `{busId,passengers,capacity,occupancyPercent}` |
| `POST` | `/buses/{busId}/location` | **DRIVER (own), ADMIN** | `BusLocationRequest` | `BusLocationResponse` (201) |
| `POST` | `/buses/{busId}/passengers` | **DRIVER (own), ADMIN** | `{"delta":±1}` | Passenger info |
| `PUT` | `/buses/{busId}` | ADMIN | Partial bus update | Updated `BusResponse` |
| `DELETE` | `/buses/{busId}` | ADMIN | — | 204 |
| `GET` | `/routes` | All | — | `[RouteResponse]` |
| `GET` | `/live` | Public | — | Liveness probe |
| `GET` | `/ready` | Public | — | Readiness probe |

**Server-Sent Events (SSE):** `GET /api/v1/buses/stream?token=<jwt>&busId=BUS-001`  
Server pushes `BusLocationResponse` JSON as SSE events (`event: location`, `event: heartbeat`).  
Auto-reconnect, works through all proxies/firewalls, HTTP/2 native.

**Error Format (4xx/5xx):**
```json
{"error":"INVALID_CREDENTIALS","message":"Invalid username or password","timestamp":"2026-12-06T12:00:00Z"}
```

## ☁️ Production Deployment
Optimized for **Railway** / Kubernetes / Docker:
1. **Persistent Volume:** Mount at `/app/data` (SQLite at `DB_PATH`).
2. **Env Vars:** Set `JWT_SECRET` (32+ bytes), `ADMIN_INIT_PASSWORD`, `PORT`.
3. **Health Checks:** Container HEALTHCHECK hits `/ready`; k8s probes use `/live` + `/ready`.
4. **Graceful Shutdown:** Jetty `setStopAtShutdown(true)`, 10s stop timeout, simulator cleanup.

## 🧹 Branch History Cleanup
This `main` branch contains a complete production refactor. The following legacy patch/feature branches are **superseded** and can be deleted:
- `JonathanMwangiMaina-patch-1` through `patch-12`
- `circleci-project-setup`
- `railway/code-change-O7R4wh`
- Old `master` (renamed to `main`)

All changes are consolidated here; no history from those branches is required.

## 👨‍💻 Author
**Jonathan Mwangi Maina**  
[GitHub Profile](https://github.com/JonathanMwangiMaina)

---

### Project Status:
Production-ready backend for native Android client (Kotlin/Jetpack Compose/Retrofit/OkHttp). 

**Backend Status:** ✅ **Running in Docker** — Container healthy, all endpoints verified:
- `GET /ready` → 200 OK (DB writable)
- `GET /live` → 200 OK (liveness)  
- `POST /api/v1/login` → JWT issued
- `GET /api/v1/buses` → Auth-protected
- `GET /api/v1/buses/stream` → SSE streaming active

**Next:** Android client integration (Kotlin/Retrofit/SSE)