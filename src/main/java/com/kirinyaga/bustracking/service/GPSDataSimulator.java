package com.kirinyaga.bustracking.service;

import com.kirinyaga.bustracking.util.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.Random;
import java.util.concurrent.*;

public class GPSDataSimulator {
    private static final Logger log = LoggerFactory.getLogger(GPSDataSimulator.class);
    private static final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "gps-simulator");
        t.setDaemon(true);
        return t;
    });
    private static final Random random = new Random();
    private static volatile boolean running = false;

    public static void startSimulation() {
        String enabled = System.getenv().getOrDefault("ENABLE_SIMULATOR", "false");
        if (!"true".equalsIgnoreCase(enabled)) {
            log.info("GPS Data Simulator disabled (set ENABLE_SIMULATOR=true to enable)");
            return;
        }

        if (running) {
            log.warn("GPS Data Simulator already running");
            return;
        }

        running = true;
        log.info("Starting GPS Data Simulator");

        scheduler.scheduleAtFixedRate(() -> {
            try (Connection conn = DatabaseManager.getConnection()) {
                String selectSql = "SELECT id, latitude, longitude FROM buses WHERE status != 'OFF_DUTY'";
                try (PreparedStatement ps = conn.prepareStatement(selectSql);
                     ResultSet rs = ps.executeQuery()) {

                    while (rs.next()) {
                        String busId = rs.getString("id");
                        double lat = rs.getDouble("latitude");
                        double lon = rs.getDouble("longitude");

                        double newLat = lat + (random.nextDouble() - 0.5) * 0.0002;
                        double newLon = lon + (random.nextDouble() - 0.5) * 0.0002;
                        float speed = (float) (random.nextDouble() * 15);
                        float heading = (float) (random.nextDouble() * 360);
                        float accuracy = (float) (5 + random.nextDouble() * 10);
                        String recordedAt = DatabaseManager.nowUtc();

                        String updateSql = """
                            UPDATE buses SET
                                latitude = ?, longitude = ?,
                                speed_mps = ?, heading_deg = ?, accuracy_m = ?,
                                recorded_at = ?, updated_at = ?
                            WHERE id = ?
                        """;

                        try (PreparedStatement ups = conn.prepareStatement(updateSql)) {
                            ups.setDouble(1, newLat);
                            ups.setDouble(2, newLon);
                            ups.setFloat(3, speed);
                            ups.setFloat(4, heading);
                            ups.setFloat(5, accuracy);
                            ups.setString(6, recordedAt);
                            ups.setString(7, recordedAt);
                            ups.setString(8, busId);
                            ups.executeUpdate();
                        }

                        String insertSql = """
                            INSERT INTO bus_locations (bus_id, latitude, longitude, accuracy_m, speed_mps, heading_deg, recorded_at, received_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """;

                        try (PreparedStatement ips = conn.prepareStatement(insertSql)) {
                            ips.setString(1, busId);
                            ips.setDouble(2, newLat);
                            ips.setDouble(3, newLon);
                            ips.setFloat(4, accuracy);
                            ips.setFloat(5, speed);
                            ips.setFloat(6, heading);
                            ips.setString(7, recordedAt);
                            ips.setString(8, recordedAt);
                            ips.executeUpdate();
                        }
                    }
                }
            } catch (SQLException e) {
                log.error("GPS simulation error", e);
            }
        }, 0, 2, TimeUnit.SECONDS);
    }

    public static void stopSimulation() {
        running = false;
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        log.info("GPS Data Simulator stopped");
    }

    public static boolean isRunning() {
        return running;
    }
}