package com.kirinyaga.bustracking.api.websocket;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpointConfig;

public class BusWebSocketConfigurator extends ServerEndpointConfig.Configurator {
    @Override
    public void modifyHandshake(ServerEndpointConfig sec, HandshakeRequest request, HandshakeResponse response) {
        HttpServletRequest httpReq = (HttpServletRequest) request.getHttpServletRequest();
        if (httpReq != null) {
            sec.getUserProperties().put("request", httpReq);
        }
        super.modifyHandshake(sec, request, response);
    }
}