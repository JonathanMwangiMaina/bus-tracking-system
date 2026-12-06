package com.kirinyaga.bustracking.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kirinyaga.bustracking.dto.HealthResponse;
import com.kirinyaga.bustracking.util.DatabaseManager;
import jakarta.servlet.http.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.Connection;
import java.time.OffsetDateTime;

public class HealthCheckServlet extends HttpServlet {
    private static final Logger log = LoggerFactory.getLogger(HealthCheckServlet.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String pathInfo = req.getPathInfo();

        if (pathInfo == null || pathInfo.equals("/") || pathInfo.equals("/live")) {
            handleLiveness(resp);
        } else if (pathInfo.equals("/ready")) {
            handleReadiness(resp);
        } else {
            sendError(resp, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Unknown health endpoint");
        }
    }

    private void handleLiveness(HttpServletResponse resp) throws IOException {
        HealthResponse response = new HealthResponse(
                "UP",
                new HealthResponse.Checks("UNKNOWN", false),
                OffsetDateTime.now().toString()
        );
        resp.setStatus(HttpServletResponse.SC_OK);
        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), response);
    }

    private void handleReadiness(HttpServletResponse resp) throws IOException {
        boolean dbHealthy = DatabaseManager.isHealthy();
        boolean dbWritable = false;

        if (dbHealthy) {
            try (Connection conn = DatabaseManager.getConnection()) {
                try (var stmt = conn.createStatement()) {
                    stmt.execute("SELECT 1");
                    dbWritable = true;
                }
            } catch (Exception e) {
                log.warn("Database write check failed", e);
                dbHealthy = false;
            }
        }

        String status = (dbHealthy && dbWritable) ? "UP" : "DOWN";
        int httpStatus = (dbHealthy && dbWritable) ? HttpServletResponse.SC_OK : HttpServletResponse.SC_SERVICE_UNAVAILABLE;

        HealthResponse response = new HealthResponse(
                status,
                new HealthResponse.Checks(dbHealthy ? "UP" : "DOWN", dbWritable),
                OffsetDateTime.now().toString()
        );

        resp.setStatus(httpStatus);
        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), response);
    }

    private void sendError(HttpServletResponse resp, int status, String errorCode, String message) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(),
                new com.kirinyaga.bustracking.dto.ErrorResponse(errorCode, message, OffsetDateTime.now().toString()));
    }
}