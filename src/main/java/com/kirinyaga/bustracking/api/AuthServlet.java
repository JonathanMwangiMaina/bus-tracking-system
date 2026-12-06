package com.kirinyaga.bustracking.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kirinyaga.bustracking.dto.ErrorResponse;
import com.kirinyaga.bustracking.dto.LoginRequest;
import com.kirinyaga.bustracking.dto.LoginResponse;
import com.kirinyaga.bustracking.util.DatabaseManager;
import com.kirinyaga.bustracking.util.JwtUtil;
import jakarta.servlet.http.*;
import org.mindrot.jbcrypt.BCrypt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.*;
import java.time.OffsetDateTime;

public class AuthServlet extends HttpServlet {
    private static final Logger log = LoggerFactory.getLogger(AuthServlet.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void init() {
        seedAdminUser();
    }

    private void seedAdminUser() {
        String adminPassword = System.getenv("ADMIN_INIT_PASSWORD");
        if (adminPassword == null || adminPassword.isBlank()) {
            log.info("ADMIN_INIT_PASSWORD not set; skipping admin user seeding");
            return;
        }

        String sql = "INSERT OR IGNORE INTO users (username, password_hash, role, assigned_bus_id) VALUES (?, ?, ?, ?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            String hash = BCrypt.hashpw(adminPassword, BCrypt.gensalt(12));
            ps.setString(1, "admin");
            ps.setString(2, hash);
            ps.setString(3, "ADMIN");
            ps.setString(4, null);
            int rows = ps.executeUpdate();
            if (rows > 0) {
                log.info("Seeded default admin user");
            } else {
                log.info("Admin user already exists");
            }
        } catch (SQLException e) {
            log.error("Failed to seed admin user", e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo();
        if (path != null && path.equals("/register")) {
            handleRegister(req, resp);
        } else {
            handleLogin(req, resp);
        }
    }

    private void handleLogin(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        LoginRequest request;
        try {
            request = mapper.readValue(req.getReader(), LoginRequest.class);
        } catch (Exception e) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Invalid JSON body");
            return;
        }

        if (request.username() == null || request.password() == null) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_REQUEST", "Username and password are required");
            return;
        }

        String sql = "SELECT id, username, password_hash, role, assigned_bus_id FROM users WHERE username = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, request.username());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && BCrypt.checkpw(request.password(), rs.getString("password_hash"))) {
                    long userId = rs.getLong("id");
                    String username = rs.getString("username");
                    String role = rs.getString("role");
                    String assignedBusId = rs.getString("assigned_bus_id");

                    String token = JwtUtil.generateToken(userId, username, role, assignedBusId);

                    LoginResponse response = new LoginResponse(token,
                            new LoginResponse.UserInfo(userId, username, role, assignedBusId));

                    resp.setStatus(HttpServletResponse.SC_OK);
                    resp.setContentType("application/json");
                    mapper.writeValue(resp.getWriter(), response);
                    log.info("User logged in: {} ({})", username, role);
                } else {
                    sendError(resp, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid username or password");
                }
            }
        } catch (SQLException e) {
            log.error("Login failed", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Authentication service unavailable");
        }
    }

    private void handleRegister(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        var request = mapper.readValue(req.getReader(), com.kirinyaga.bustracking.dto.CreateUserRequest.class);

        if (!java.util.Set.of("STUDENT", "DRIVER", "ADMIN").contains(request.role())) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "INVALID_ROLE", "Role must be STUDENT, DRIVER, or ADMIN");
            return;
        }

        if ("DRIVER".equals(request.role()) && (request.assignedBusId() == null || request.assignedBusId().isBlank())) {
            sendError(resp, HttpServletResponse.SC_BAD_REQUEST, "MISSING_BUS_ID", "DRIVER role requires assignedBusId");
            return;
        }

        String hash = BCrypt.hashpw(request.password(), BCrypt.gensalt(12));
        String sql = "INSERT INTO users (username, password_hash, role, assigned_bus_id) VALUES (?, ?, ?, ?)";

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, request.username());
            ps.setString(2, hash);
            ps.setString(3, request.role());
            ps.setString(4, request.assignedBusId());

            int rows = ps.executeUpdate();
            if (rows == 0) {
                sendError(resp, HttpServletResponse.SC_CONFLICT, "USER_EXISTS", "Username already exists");
                return;
            }

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long userId = keys.getLong(1);
                    LoginResponse.UserInfo userInfo = new LoginResponse.UserInfo(
                            userId, request.username(), request.role(), request.assignedBusId());
                    String token = JwtUtil.generateToken(userId, request.username(), request.role(), request.assignedBusId());

                    resp.setStatus(HttpServletResponse.SC_CREATED);
                    resp.setContentType("application/json");
                    mapper.writeValue(resp.getWriter(), new LoginResponse(token, userInfo));
                    log.info("User registered: {} ({})", request.username(), request.role());
                }
            }
        } catch (SQLIntegrityConstraintViolationException e) {
            sendError(resp, HttpServletResponse.SC_CONFLICT, "USER_EXISTS", "Username already exists");
        } catch (SQLException e) {
            log.error("Registration failed", e);
            sendError(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SERVER_ERROR", "Registration service unavailable");
        }
    }

    private void sendError(HttpServletResponse resp, int status, String errorCode, String message) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        mapper.writeValue(resp.getWriter(), new ErrorResponse(errorCode, message, OffsetDateTime.now().toString()));
    }
}