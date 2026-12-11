# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] - 2026-12-10

### Added
- **Server-Sent Events (SSE) Real-time Streaming** — Replaced WebSocket with SSE at `/api/v1/buses/stream`
  - HTTP/2 native, works through all proxies/firewalls
  - Automatic reconnection with `EventSource` API
  - Per-bus filtering via `busId` query parameter
  - JWT authentication via query param or Authorization header
  - Heartbeat events every 30s to keep connections alive
- **Production-Ready SQLite** — WAL mode, schema migrations (v1–v4), UTC timestamps, indexes
- **Hardened Authentication & RBAC** — BCrypt (cost 12), JWT with env-based 256-bit HS256 secret
  - Roles: `STUDENT`, `DRIVER`, `ADMIN`
  - Driver-bus binding enforcement
  - Admin seeding via `ADMIN_INIT_PASSWORD` env var
- **Standardized REST API** — `/api/v1/*` with DTOs, structured JSON errors, proper HTTP status codes
- **Health Probes** — `/live` (liveness), `/ready` (readiness + DB write check)
- **Multi-stage Dockerfile** — eclipse-temurin:17-jre-alpine, non-root user, HEALTHCHECK
- **GPS Ingestion Endpoint** — `POST /api/v1/buses/{busId}/location` with accuracy, speed, heading
- **Optional GPS Simulator** — Env-gated (`ENABLE_SIMULATOR=true`) for testing

### Changed
- **Architecture Migration** — WebSocket → SSE for simpler, more maintainable real-time streaming
- **Jetty Upgrade** — 9.4 → 11.0.24 (Jakarta EE 9+ / Servlet 6.0)
- **Jakarta EE Migration** — javax.* → jakarta.* packages across all APIs
- **Validation API** — javax.validation → jakarta.validation 3.0.2 with Hibernate Validator 8.0.1
- **Database Manager** — Added WAL mode, foreign keys, busy timeout, auto-migrations

### Removed
- **WebSocket Implementation** — `BusWebSocketEndpoint`, `BusWebSocketConfigurator` (replaced by SSE)
- **Legacy javax.* Dependencies** — servlet-api 4.0.1, websocket-api 1.1, validation-api 2.0.1
- **Jetty 9.4 WebSocket Artifacts** — Replaced with standard Servlet 6.0 async SSE

### Fixed
- **Dependency Resolution** — All Maven Central artifacts verified and available
- **Build Warnings** — Only unchecked conversion warning remains (non-critical)
- **Graceful Shutdown** — Proper Jetty stop hook with simulator cleanup
- **Docker Build** — Multi-stage Dockerfile using pre-built JAR (avoids Maven network issues in CI)

### Deployed
- **Docker Container** — `bus-tracking-system` running healthy on port 8080
- **Health Checks** — `/ready` (DB writable) and `/live` (liveness) passing
- **SSE Verified** — Real-time streaming endpoint `/api/v1/buses/stream` active
- **API Tested** — Auth, buses list, GPS ingestion endpoints functional

### Security
- **JWT Secret** — Fails fast in production if `JWT_SECRET` not set (min 32 bytes)
- **BCrypt Cost** — 12 rounds for password hashing
- **RBAC Enforcement** — AuthFilter on all `/api/v1/*` endpoints
- **Driver-Bus Binding** — Drivers can only access their assigned bus

## [1.0.1] - 2026-12-11

### Added
- **Docker Deployment Verified** — Multi-stage build, non-root user, HEALTHCHECK, volume persistence
- **Container Health** — `docker compose up -d` → healthy status confirmed
- **Android Integration Ready** — Backend API contract documented for Kotlin/Retrofit/EventSource

### Changed
- **Dockerfile Optimization** — Copy pre-built JAR instead of building in container (faster, reliable)
- **README Status** — Updated with verified endpoint status and Android integration next steps

## [0.9.0] - 2026-12-06

### Added
- Initial production refactor with WebSocket real-time streaming
- JWT authentication with role claims
- SQLite with migrations
- REST API standardization
- Docker deployment artifacts

---

## Migration Guide: WebSocket → SSE

### Client-Side (Android/Kotlin)
```kotlin
// Old WebSocket
val client = OkHttpClient()
val request = Request.Builder()
    .url("ws://host/ws/v1/buses?token=$jwt&busId=BUS-001")
    .build()
client.newWebSocket(request, WebSocketListener())

// New SSE (using OkHttp EventSource or standard EventSource)
val eventSource = EventSource.Factory().newEventSource(
    HttpUrl.parse("https://host/api/v1/buses/stream?token=$jwt&busId=BUS-001").toString()
)

// Handle events
eventSource.onMessage = { event, data ->
    when (event) {
        "location" -> handleLocation(data)
        "heartbeat" -> {} // keep-alive
        "connected" -> logConnection(data)
    }
}
```

### Server-Side
- No code changes needed for REST endpoints
- SSE endpoint automatically broadcasts on location updates
- Backward-compatible subscription model via `busId` filter