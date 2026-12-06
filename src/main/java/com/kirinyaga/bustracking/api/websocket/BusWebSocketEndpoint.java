package com.kirinyaga.bustracking.api.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kirinyaga.bustracking.api.BusServlet;
import com.kirinyaga.bustracking.util.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

@ServerEndpoint(value = "/ws/v1/buses", configurator = BusWebSocketConfigurator.class)
public class BusWebSocketEndpoint {
    private static final Logger log = LoggerFactory.getLogger(BusWebSocketEndpoint.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    private static final Map<Session, Set<String>> sessionSubscriptions = new ConcurrentHashMap<>();
    private static final Map<Session, Consumer<String>> sessionCallbacks = new ConcurrentHashMap<>();

    @OnOpen
    public void onOpen(Session session, EndpointConfig config) {
        HttpServletRequest req = (HttpServletRequest) config.getUserProperties().get("request");
        String queryString = req != null ? req.getQueryString() : "";
        String busId = extractBusId(queryString);

        String token = extractToken(queryString);
        if (token == null && req != null) {
            String authHeader = req.getHeader("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                token = authHeader.substring(7);
            }
        }

        var claimsOpt = JwtUtil.validateToken(token);
        if (claimsOpt.isEmpty()) {
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.CANNOT_ACCEPT, "Invalid or missing token"));
            } catch (IOException e) {
                log.debug("Failed to close session", e);
            }
            return;
        }

        var claims = claimsOpt.get();
        String role = JwtUtil.getRole(claims);
        String assignedBusId = JwtUtil.getAssignedBusId(claims);

        if ("DRIVER".equals(role) && busId != null && !busId.equals(assignedBusId)) {
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.CANNOT_ACCEPT, "Driver can only subscribe to assigned bus"));
            } catch (IOException e) {
                log.debug("Failed to close session", e);
            }
            return;
        }

        Consumer<String> callback = json -> {
            if (session.isOpen()) {
                try {
                    session.getBasicRemote().sendText(json);
                } catch (IOException e) {
                    log.debug("Failed to send WebSocket message", e);
                }
            }
        };

        sessionCallbacks.put(session, callback);

        if (busId != null) {
            subscribe(session, busId);
        } else {
            BusServlet.subscribeAll(callback);
            sessionSubscriptions.put(session, Set.of("*"));
        }

        log.info("WebSocket connected: session={}, busId={}, role={}", session.getId(), busId, role);
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        try {
            var msg = mapper.readTree(message);
            String action = msg.has("action") ? msg.get("action").asText() : "";
            String busId = msg.has("busId") ? msg.get("busId").asText() : null;

            switch (action) {
                case "subscribe" -> {
                    if (busId != null) {
                        subscribe(session, busId);
                        sendAck(session, "subscribed", busId);
                    }
                }
                case "unsubscribe" -> {
                    if (busId != null) {
                        unsubscribe(session, busId);
                        sendAck(session, "unsubscribed", busId);
                    }
                }
                case "ping" -> sendAck(session, "pong", null);
                default -> log.debug("Unknown WebSocket action: {}", action);
            }
        } catch (Exception e) {
            log.debug("Failed to parse WebSocket message", e);
        }
    }

    @OnClose
    public void onClose(Session session, CloseReason reason) {
        Consumer<String> callback = sessionCallbacks.remove(session);
        if (callback != null) {
            BusServlet.unsubscribeAll(callback);
        }

        Set<String> subscriptions = sessionSubscriptions.remove(session);
        if (subscriptions != null) {
            for (String busId : subscriptions) {
                if (!"*".equals(busId)) {
                    BusServlet.unsubscribe(busId, callback);
                }
            }
        }

        log.info("WebSocket disconnected: session={}, reason={}", session.getId(), reason.getReasonPhrase());
    }

    @OnError
    public void onError(Session session, Throwable throwable) {
        log.warn("WebSocket error: session={}", session.getId(), throwable);
    }

    private void subscribe(Session session, String busId) {
        Consumer<String> callback = sessionCallbacks.get(session);
        if (callback != null) {
            BusServlet.subscribe(busId, callback);
            sessionSubscriptions.computeIfAbsent(session, k -> ConcurrentHashMap.newKeySet()).add(busId);
        }
    }

    private void unsubscribe(Session session, String busId) {
        Consumer<String> callback = sessionCallbacks.get(session);
        if (callback != null) {
            BusServlet.unsubscribe(busId, callback);
            Set<String> subs = sessionSubscriptions.get(session);
            if (subs != null) {
                subs.remove(busId);
            }
        }
    }

    private void sendAck(Session session, String action, String busId) {
        try {
            var node = mapper.createObjectNode();
            node.put("action", action);
            if (busId != null) node.put("busId", busId);
            session.getBasicRemote().sendText(node.toString());
        } catch (IOException e) {
            log.debug("Failed to send ack", e);
        }
    }

    private String extractBusId(String queryString) {
        if (queryString == null) return null;
        for (String param : queryString.split("&")) {
            if (param.startsWith("busId=")) {
                return param.substring(6);
            }
        }
        return null;
    }

    private String extractToken(String queryString) {
        if (queryString == null) return null;
        for (String param : queryString.split("&")) {
            if (param.startsWith("token=")) {
                return param.substring(6);
            }
        }
        return null;
    }
}