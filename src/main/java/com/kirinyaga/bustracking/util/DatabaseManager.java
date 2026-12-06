package com.kirinyaga.bustracking.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

public class DatabaseManager {
    private static final Logger log = LoggerFactory.getLogger(DatabaseManager.class);
    private static final String DB_PATH = System.getenv().getOrDefault("DB_PATH", "data/bus_tracking.db");
    private static final String URL = "jdbc:sqlite:" + DB_PATH;
    private static volatile boolean initialized = false;

    static {
        initialize();
    }

    public static synchronized void initialize() {
        if (initialized) {
            return;
        }
        try {
            Path dbPath = Paths.get(DB_PATH);
            Path parentDir = dbPath.getParent();
            if (parentDir != null && !Files.exists(parentDir)) {
                Files.createDirectories(parentDir);
                log.info("Created database directory: {}", parentDir);
            }

            try (Connection conn = DriverManager.getConnection(URL);
                 Statement stmt = conn.createStatement()) {

                stmt.execute("PRAGMA journal_mode=WAL;");
                stmt.execute("PRAGMA synchronous=NORMAL;");
                stmt.execute("PRAGMA foreign_keys=ON;");
                stmt.execute("PRAGMA busy_timeout=5000;");

                runMigrations(conn);

                log.info("Database initialized at: {} (WAL mode enabled)", DB_PATH);
                initialized = true;
            }
        } catch (SQLException | IOException e) {
            log.error("Failed to initialize database", e);
            throw new IllegalStateException("Database initialization failed", e);
        }
    }

    private static void runMigrations(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS schema_version (
                    version INTEGER PRIMARY KEY,
                    applied_at TEXT NOT NULL DEFAULT (datetime('now'))
                )
            """);
        }

        int currentVersion = getCurrentVersion(conn);

        if (currentVersion < 1) {
            migrateV1(conn);
            setVersion(conn, 1);
        }
        if (currentVersion < 2) {
            migrateV2(conn);
            setVersion(conn, 2);
        }
        if (currentVersion < 3) {
            migrateV3(conn);
            setVersion(conn, 3);
        }
        if (currentVersion < 4) {
            migrateV4(conn);
            setVersion(conn, 4);
        }
    }

    private static int getCurrentVersion(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_version")) {
            return rs.getInt(1);
        } catch (SQLException e) {
            return 0;
        }
    }

    private static void setVersion(Connection conn, int version) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO schema_version (version) VALUES (?)")) {
            ps.setInt(1, version);
            ps.executeUpdate();
        }
    }

    private static void migrateV1(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    username TEXT UNIQUE NOT NULL,
                    password_hash TEXT NOT NULL,
                    role TEXT NOT NULL CHECK (role IN ('STUDENT', 'DRIVER', 'ADMIN')),
                    assigned_bus_id TEXT,
                    created_at TEXT NOT NULL DEFAULT (datetime('now')),
                    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
                )
            """);
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_users_username ON users(username)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_users_assigned_bus ON users(assigned_bus_id)");
            log.info("Migration V1 applied: users table created");
        }
    }

    private static void migrateV2(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS buses (
                    id TEXT PRIMARY KEY,
                    route_id TEXT,
                    driver_id INTEGER,
                    latitude REAL NOT NULL DEFAULT 0,
                    longitude REAL NOT NULL DEFAULT 0,
                    passengers INTEGER NOT NULL DEFAULT 0,
                    capacity INTEGER NOT NULL DEFAULT 50,
                    status TEXT NOT NULL DEFAULT 'OFF_DUTY',
                    heading_deg REAL,
                    speed_mps REAL,
                    accuracy_m REAL,
                    recorded_at TEXT,
                    updated_at TEXT NOT NULL DEFAULT (datetime('now')),
                    FOREIGN KEY (driver_id) REFERENCES users(id)
                )
            """);
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_buses_driver ON buses(driver_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_buses_route ON buses(route_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_buses_recorded_at ON buses(recorded_at)");
            log.info("Migration V2 applied: buses table created");
        }
    }

    private static void migrateV3(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS bus_locations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    bus_id TEXT NOT NULL,
                    latitude REAL NOT NULL,
                    longitude REAL NOT NULL,
                    accuracy_m REAL,
                    speed_mps REAL,
                    heading_deg REAL,
                    recorded_at TEXT NOT NULL,
                    received_at TEXT NOT NULL DEFAULT (datetime('now')),
                    FOREIGN KEY (bus_id) REFERENCES buses(id)
                )
            """);
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_bus_locations_bus_id ON bus_locations(bus_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_bus_locations_recorded_at ON bus_locations(recorded_at)");
            log.info("Migration V3 applied: bus_locations table created");
        }
    }

    private static void migrateV4(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS routes (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    color TEXT,
                    created_at TEXT NOT NULL DEFAULT (datetime('now'))
                )
            """);
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS stops (
                    id TEXT PRIMARY KEY,
                    route_id TEXT NOT NULL,
                    name TEXT NOT NULL,
                    latitude REAL NOT NULL,
                    longitude REAL NOT NULL,
                    stop_order INTEGER NOT NULL,
                    distance_from_previous REAL,
                    travel_time_from_previous INTEGER,
                    FOREIGN KEY (route_id) REFERENCES routes(id)
                )
            """);
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_stops_route ON stops(route_id)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_stops_order ON stops(route_id, stop_order)");
            log.info("Migration V4 applied: routes and stops tables created");
        }
    }

    public static Connection getConnection() throws SQLException {
        if (!initialized) {
            initialize();
        }
        Connection conn = DriverManager.getConnection(URL);
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys=ON;");
            stmt.execute("PRAGMA busy_timeout=5000;");
        }
        return conn;
    }

    public static String nowUtc() {
        return Instant.now().atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public static boolean isHealthy() {
        try (Connection conn = getConnection()) {
            return conn.isValid(2);
        } catch (SQLException e) {
            log.warn("Database health check failed", e);
            return false;
        }
    }
}