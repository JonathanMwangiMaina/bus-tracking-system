package com.kirinyaga.bustracking.api.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kirinyaga.bustracking.util.JwtUtil;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public class AuthFilter implements Filter {
    private static final Logger log = LoggerFactory.getLogger(AuthFilter.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/api/v1/login",
            "/api/v1/register",
            "/live",
            "/ready",
            "/health"
    );

    private static final List<String> ADMIN_ONLY_PREFIXES = List.of(
            "/api/v1/admin"
    );

    private static final List<String> DRIVER_OR_ADMIN_PREFIXES = List.of(
            "/api/v1/buses/"
    );

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String path = req.getRequestURI();

        if (isPublicPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        String authHeader = req.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            sendError(resp, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid Authorization header");
            return;
        }

        String token = authHeader.substring(7);
        var claimsOpt = JwtUtil.validateToken(token);
        if (claimsOpt.isEmpty()) {
            sendError(resp, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Token is invalid or expired");
            return;
        }

        var claims = claimsOpt.get();
        long userId = JwtUtil.getUserId(claims);
        String role = JwtUtil.getRole(claims);
        String assignedBusId = JwtUtil.getAssignedBusId(claims);

        req.setAttribute("userId", userId);
        req.setAttribute("role", role);
        req.setAttribute("assignedBusId", assignedBusId);
        req.setAttribute("claims", claims);

        if (!authorize(path, req.getMethod(), role, assignedBusId)) {
            sendError(resp, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN", "Insufficient permissions for this resource");
            return;
        }

        chain.doFilter(request, response);
    }

    private boolean isPublicPath(String path) {
        if (PUBLIC_PATHS.contains(path)) {
            return true;
        }
        if (path.startsWith("/ws/")) {
            return true;
        }
        return false;
    }

    private boolean authorize(String path, String method, String role, String assignedBusId) {
        if ("ADMIN".equals(role)) {
            return true;
        }

        if (path.startsWith("/api/v1/buses/")) {
            String busId = extractBusId(path);
            if (busId != null) {
                if ("DRIVER".equals(role) && busId.equals(assignedBusId)) {
                    return "GET".equals(method) || "POST".equals(method);
                }
                if ("STUDENT".equals(role)) {
                    return "GET".equals(method);
                }
            }
        }

        if (path.startsWith("/api/v1/admin")) {
            return false;
        }

        return "STUDENT".equals(role) || "DRIVER".equals(role);
    }

    private String extractBusId(String path) {
        String prefix = "/api/v1/buses/";
        if (!path.startsWith(prefix)) return null;
        String remainder = path.substring(prefix.length());
        int slashIndex = remainder.indexOf('/');
        if (slashIndex > 0) {
            return remainder.substring(0, slashIndex);
        }
        return remainder.isEmpty() ? null : remainder;
    }

    private void sendError(HttpServletResponse resp, int status, String errorCode, String message) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        ErrorResponse error = new ErrorResponse(errorCode, message, java.time.OffsetDateTime.now().toString());
        mapper.writeValue(resp.getWriter(), error);
    }

    private record ErrorResponse(String error, String message, String timestamp) {}
}