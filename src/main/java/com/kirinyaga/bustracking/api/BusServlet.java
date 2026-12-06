package com.kirinyaga.bustracking.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kirinyaga.bustracking.dto.*;
import com.kirinyaga.bustracking.util.DatabaseManager;
import com.kirinyaga.bustracking.util.JwtUtil;
import jakarta.servlet.http.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.*;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class BusServlet extends HttpServlet {
    private static final Logger log = LoggerFactory.getLogger(BusServlet.class);
    private final ObjectMapper mapper = new ObjectMapper();

    private static final Map<String, Set<Consumer<String>>> busSubscribers = new ConcurrentHashMap<>();
    private static final Set<Consumer<String>> allBusSubscribers = ConcurrentHashMap.newKeySet();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/")) {
            handleListBuses(req, resp);
        } else if (pathInfo.equals("/routes")) {
            handleListRoutes(req, resp);
        } else if (pathInfo.startsWith("/")) {
            String busId = pathInfo.substring(1);
            if (busId.contains("/")) {
                String[] parts = busId.split("/", 2);
                busId = parts[0];
                String subPath = parts[1];
                if ("location".equals(subPath)) {
                    handleGetBusLocation(req, resp, busId);
                } else if ("locations".equals(subPath)) {
                    handleGetBusLocationHistory(req, resp, busId);
                } else if ("passengers".equals(subPath)) {
                    handleGetBusPassengers(req, resp, busId);
                } else {
                    sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown endpoint: " + subPath);
                }
            } else {
                handleGetBus(req, resp, busId);
            }
        } else {
            sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown endpoint");
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "BAD_REQUEST", "Missing path");
            return;
        }

        if (pathInfo.startsWith("/") && pathInfo.contains("/location")) {
            String busId = pathInfo.substring(1, pathInfo.indexOf("/location"));
            handlePostBusLocation(req, resp, busId);
        } else if (pathInfo.startsWith("/") && pathInfo.contains("/passengers")) {
            String busId = pathInfo.substring(1, pathInfo.indexOf("/passengers"));
            handlePostBusPassengers(req, resp, busId);
        } else {
            sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown endpoint");
        }
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo != null && pathInfo.startsWith("/") && !pathInfo.contains("/")) {
            String busId = pathInfo.substring(1);
            handlePutBus(req, resp, busId);
        } else {
            sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown endpoint");
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo != null && pathInfo.startsWith("/") && !pathInfo.contains("/")) {
            String busId = pathInfo.substring(1);
            handleDeleteBus(req, resp, busId);
        } else {
            sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown endpoint");
        }
    }

    private void handleListBuses(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String sql = "SELECT * FROM buses ORDER BY id";
        List<BusResponse> buses = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                buses.add(mapBus(rs));
            }
        } catch (SQLException e) {
            log.error("Failed to list buses", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve buses");
            return;
        }

        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), buses);
    }

    private void handleGetBus(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        String sql = "SELECT * FROM buses WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, busId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    resp.setContentType("application/json");
                    mapper.writeValue(resp.getWriter(), mapBus(rs));
                } else {
                    sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                }
            }
        } catch (SQLException e) {
            log.error("Failed to get bus: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve bus");
        }
    }

    private void handleGetBusLocation(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        String sql = "SELECT * FROM buses WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, busId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BusLocationResponse location = new BusLocationResponse(
                            rs.getString("id"),
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            getFloat(rs, "accuracy_m"),
                            getFloat(rs, "speed_mps"),
                            getFloat(rs, "heading_deg"),
                            rs.getString("recorded_at"),
                            rs.getString("updated_at")
                    );
                    resp.setContentType("application/json");
                    mapper.writeValue(resp.getWriter(), location);
                } else {
                    sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                }
            }
        } catch (SQLException e) {
            log.error("Failed to get bus location: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve bus location");
        }
    }

    private void handleGetBusLocationHistory(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        int limit = Math.min(1000, Math.max(1, parseInt(req.getParameter("limit"), 100)));
        String sql = "SELECT * FROM bus_locations WHERE bus_id = ? ORDER BY recorded_at DESC LIMIT ?";
        List<BusLocationResponse> locations = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, busId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    locations.add(new BusLocationResponse(
                            rs.getString("bus_id"),
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            getFloat(rs, "accuracy_m"),
                            getFloat(rs, "speed_mps"),
                            getFloat(rs, "heading_deg"),
                            rs.getString("recorded_at"),
                            rs.getString("received_at")
                    ));
                }
            }
        } catch (SQLException e) {
            log.error("Failed to get bus location history: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve location history");
            return;
        }

        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), locations);
    }

    private void handleGetBusPassengers(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        String sql = "SELECT passengers, capacity FROM buses WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, busId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Map<String, Object> data = new HashMap<>();
                    data.put("busId", busId);
                    data.put("passengers", rs.getInt("passengers"));
                    data.put("capacity", rs.getInt("capacity"));
                    data.put("occupancyPercent", rs.getInt("capacity") > 0
                            ? (rs.getInt("passengers") * 100.0 / rs.getInt("capacity")) : 0);
                    resp.setContentType("application/json");
                    mapper.writeValue(resp.getWriter(), data);
                } else {
                    sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                }
            }
        } catch (SQLException e) {
            log.error("Failed to get bus passengers: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve passenger count");
        }
    }

    private void handlePostBusLocation(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        BusLocationRequest request;
        try {
            request = mapper.readValue(req.getReader(), BusLocationRequest.class);
        } catch (Exception e) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Invalid JSON body: " + e.getMessage());
            return;
        }

        if (request.latitude() == null || request.longitude() == null) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Latitude and longitude are required");
            return;
        }

        String recordedAt = request.recordedAt() != null ? request.recordedAt() : DatabaseManager.nowUtc();
        String receivedAt = DatabaseManager.nowUtc();

        String updateBusSql = """
            INSERT INTO buses (id, latitude, longitude, accuracy_m, speed_mps, heading_deg, recorded_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET
                latitude = excluded.latitude,
                longitude = excluded.longitude,
                accuracy_m = excluded.accuracy_m,
                speed_mps = excluded.speed_mps,
                heading_deg = excluded.heading_deg,
                recorded_at = excluded.recorded_at,
                updated_at = excluded.updated_at
        """;

        String insertLocationSql = """
            INSERT INTO bus_locations (bus_id, latitude, longitude, accuracy_m, speed_mps, heading_deg, recorded_at, received_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """;

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(updateBusSql)) {
                    ps.setString(1, busId);
                    ps.setDouble(2, request.latitude());
                    ps.setDouble(3, request.longitude());
                    setFloatOrNull(ps, 4, request.accuracyMeters());
                    setFloatOrNull(ps, 5, request.speedMetersPerSecond());
                    setFloatOrNull(ps, 6, request.headingDegrees());
                    ps.setString(7, recordedAt);
                    ps.setString(8, receivedAt);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = conn.prepareStatement(insertLocationSql)) {
                    ps.setString(1, busId);
                    ps.setDouble(2, request.latitude());
                    ps.setDouble(3, request.longitude());
                    setFloatOrNull(ps, 4, request.accuracyMeters());
                    setFloatOrNull(ps, 5, request.speedMetersPerSecond());
                    setFloatOrNull(ps, 6, request.headingDegrees());
                    ps.setString(7, recordedAt);
                    ps.setString(8, receivedAt);
                    ps.executeUpdate();
                }

                conn.commit();

                BusLocationResponse response = new BusLocationResponse(
                        busId, request.latitude(), request.longitude(),
                        request.accuracyMeters(), request.speedMetersPerSecond(),
                        request.headingDegrees(), recordedAt, receivedAt
                );

                broadcastBusUpdate(busId, response);

                resp.setStatus(HttpServletResponse.SC_CREATED);
                resp.setContentType("application/json");
                mapper.writeValue(resp.getWriter(), response);
                log.debug("Location updated for bus: {}", busId);

            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            log.error("Failed to update bus location: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to update location");
        }
    }

    private void handlePostBusPassengers(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        PassengerUpdateRequest request;
        try {
            request = mapper.readValue(req.getReader(), PassengerUpdateRequest.class);
        } catch (Exception e) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Invalid JSON body");
            return;
        }

        String sql = """
            UPDATE buses SET
                passengers = CASE
                    WHEN passengers + ? < 0 THEN 0
                    WHEN passengers + ? > capacity THEN capacity
                    ELSE passengers + ?
                END,
                updated_at = ?
            WHERE id = ?
        """;

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            int delta = request.delta();
            ps.setInt(1, delta);
            ps.setInt(2, delta);
            ps.setInt(3, delta);
            ps.setString(4, DatabaseManager.nowUtc());
            ps.setString(5, busId);

            int rows = ps.executeUpdate();
            if (rows == 0) {
                sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                return;
            }

            String selectSql = "SELECT passengers, capacity FROM buses WHERE id = ?";
            try (PreparedStatement ps2 = conn.prepareStatement(selectSql)) {
                ps2.setString(1, busId);
                try (ResultSet rs = ps2.executeQuery()) {
                    if (rs.next()) {
                        Map<String, Object> data = new HashMap<>();
                        data.put("busId", busId);
                        data.put("passengers", rs.getInt("passengers"));
                        data.put("capacity", rs.getInt("capacity"));
                        data.put("occupancyPercent", rs.getInt("capacity") > 0
                                ? (rs.getInt("passengers") * 100.0 / rs.getInt("capacity")) : 0);
                        resp.setContentType("application/json");
                        mapper.writeValue(resp.getWriter(), data);
                    }
                }
            }
        } catch (SQLException e) {
            log.error("Failed to update passengers: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to update passengers");
        }
    }

    private void handlePutBus(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        Map<String, Object> updates;
        try {
            updates = mapper.readValue(req.getReader(), Map.class);
        } catch (Exception e) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Invalid JSON body");
            return;
        }

        Set<String> allowedFields = Set.of("route_id", "driver_id", "capacity", "status");
        StringBuilder sqlBuilder = new StringBuilder("UPDATE buses SET ");
        List<Object> params = new ArrayList<>();
        boolean first = true;

        for (Map.Entry<String, Object> entry : updates.entrySet()) {
            if (!allowedFields.contains(entry.getKey())) continue;
            if (!first) sqlBuilder.append(", ");
            sqlBuilder.append(entry.getKey()).append(" = ?");
            params.add(entry.getValue());
            first = false;
        }

        if (first) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "No valid fields to update");
            return;
        }

        sqlBuilder.append(", updated_at = ? WHERE id = ?");
        params.add(DatabaseManager.nowUtc());
        params.add(busId);

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sqlBuilder.toString())) {

            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }

            int rows = ps.executeUpdate();
            if (rows == 0) {
                sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                return;
            }

            handleGetBus(req, resp, busId);
        } catch (SQLException e) {
            log.error("Failed to update bus: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to update bus");
        }
    }

    private void handleDeleteBus(HttpServletRequest req, HttpServletResponse resp, String busId) throws IOException {
        String sql = "DELETE FROM buses WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, busId);
            int rows = ps.executeUpdate();
            if (rows == 0) {
                sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Bus not found: " + busId);
                return;
            }

            resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
        } catch (SQLException e) {
            log.error("Failed to delete bus: {}", busId, e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to delete bus");
        }
    }

    private void handleListRoutes(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String sql = "SELECT * FROM routes ORDER BY id";
        List<RouteResponse> routes = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                String routeId = rs.getString("id");
                routes.add(mapRoute(conn, routeId, rs.getString("name"), rs.getString("color")));
            }
        } catch (SQLException e) {
            log.error("Failed to list routes", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Failed to retrieve routes");
            return;
        }

        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), routes);
    }

    private BusResponse mapBus(ResultSet rs) throws SQLException {
        return new BusResponse(
                rs.getString("id"),
                rs.getString("route_id"),
                getLongOrNull(rs, "driver_id"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getInt("passengers"),
                rs.getInt("capacity"),
                rs.getString("status"),
                getFloat(rs, "heading_deg"),
                getFloat(rs, "speed_mps"),
                getFloat(rs, "accuracy_m"),
                rs.getString("recorded_at"),
                rs.getString("updated_at")
        );
    }

    private RouteResponse mapRoute(Connection conn, String routeId, String name, String color) throws SQLException {
        String sql = "SELECT * FROM stops WHERE route_id = ? ORDER BY stop_order";
        List<RouteResponse.StopResponse> stops = new ArrayList<>();

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, routeId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    stops.add(new RouteResponse.StopResponse(
                            rs.getString("id"),
                            rs.getString("name"),
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            rs.getInt("stop_order"),
                            getDoubleOrNull(rs, "distance_from_previous"),
                            getIntegerOrNull(rs, "travel_time_from_previous")
                    ));
                }
            }
        }

        return new RouteResponse(routeId, name, color, stops);
    }

    private static Float getFloat(ResultSet rs, String column) throws SQLException {
        double val = rs.getDouble(column);
        return rs.wasNull() ? null : (float) val;
    }

    private static Long getLongOrNull(ResultSet rs, String column) throws SQLException {
        long val = rs.getLong(column);
        return rs.wasNull() ? null : val;
    }

    private static Double getDoubleOrNull(ResultSet rs, String column) throws SQLException {
        double val = rs.getDouble(column);
        return rs.wasNull() ? null : val;
    }

    private static Integer getIntegerOrNull(ResultSet rs, String column) throws SQLException {
        int val = rs.getInt(column);
        return rs.wasNull() ? null : val;
    }

    private static void setFloatOrNull(PreparedStatement ps, int index, Float value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.REAL);
        } else {
            ps.setFloat(index, value);
        }
    }

    private static int parseInt(String s, int defaultValue) {
        try { return Integer.parseInt(s); } catch (Exception e) { return defaultValue; }
    }

    public static void subscribe(String busId, Consumer<String> callback) {
        busSubscribers.computeIfAbsent(busId, k -> ConcurrentHashMap.newKeySet()).add(callback);
    }

    public static void unsubscribe(String busId, Consumer<String> callback) {
        Set<Consumer<String>> set = busSubscribers.get(busId);
        if (set != null) {
            set.remove(callback);
        }
    }

    public static void subscribeAll(Consumer<String> callback) {
        allBusSubscribers.add(callback);
    }

    public static void unsubscribeAll(Consumer<String> callback) {
        allBusSubscribers.remove(callback);
    }

    private void broadcastBusUpdate(String busId, BusLocationResponse location) {
        try {
            String json = mapper.writeValueAsString(location);
            Set<Consumer<String>> busSet = busSubscribers.get(busId);
            if (busSet != null) {
                for (Consumer<String> cb : busSet) {
                    try { cb.accept(json); } catch (Exception ignored) {}
                }
            }
            for (Consumer<String> cb : allBusSubscribers) {
                try { cb.accept(json); } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            log.debug("Broadcast failed", e);
        }
    }

    private void sendError(HttpServletResponse resp, int status, String errorCode, String message) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), new ErrorResponse(errorCode, message, OffsetDateTime.now().toString()));
    }
}