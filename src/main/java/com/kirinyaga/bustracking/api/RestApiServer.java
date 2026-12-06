package com.kirinyaga.bustracking.api;

import com.kirinyaga.bustracking.api.filter.AuthFilter;
import com.kirinyaga.bustracking.api.websocket.BusWebSocketEndpoint;
import com.kirinyaga.bustracking.service.GPSDataSimulator;
import com.kirinyaga.bustracking.util.DatabaseManager;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.handler.ContextHandlerCollection;
import org.eclipse.jetty.servlet.FilterHolder;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.eclipse.jetty.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.DispatcherType;
import java.util.EnumSet;

public class RestApiServer {
    private static final Logger log = LoggerFactory.getLogger(RestApiServer.class);

    private Server server;
    private final int port;

    public RestApiServer(int port) {
        this.port = port;
    }

    public void start() throws Exception {
        DatabaseManager.initialize();

        server = new Server(port);
        server.setStopAtShutdown(true);
        server.setStopTimeout(10000);

        ServletContextHandler context = new ServletContextHandler(ServletContextHandler.SESSIONS);
        context.setContextPath("/");

        ContextHandlerCollection contexts = new ContextHandlerCollection();
        contexts.setHandlers(new org.eclipse.jetty.server.Handler[]{context});
        server.setHandler(contexts);

        registerWebSocket(context);
        registerFilters(context);
        registerServlets(context);
        registerStaticResources(context);

        server.start();
        log.info("Jetty Server started on port: {}", port);

        if (shouldStartSimulator()) {
            startSimulator();
        }

        Runtime.getRuntime().addShutdownHook(new Thread(this::gracefulShutdown, "shutdown-hook"));

        server.join();
    }

    private boolean shouldStartSimulator() {
        String enabled = System.getenv().getOrDefault("ENABLE_SIMULATOR", "false");
        return "true".equalsIgnoreCase(enabled);
    }

    private void startSimulator() {
        Thread simulationThread = new Thread(() -> {
            try {
                log.info("Starting background GPS Simulation...");
                GPSDataSimulator.startSimulation();
            } catch (Exception e) {
                log.error("Critical Error in GPS Simulation", e);
            }
        }, "gps-simulator-thread");
        simulationThread.setDaemon(false);
        simulationThread.start();
    }

    private void registerWebSocket(ServletContextHandler context) {
        try {
            JakartaWebSocketServletContainerInitializer.configure(context, (servletContext, wsContainer) -> {
                wsContainer.addEndpoint(BusWebSocketEndpoint.class);
                wsContainer.setDefaultMaxTextMessageBufferSize(65536);
            });
            log.info("WebSocket endpoint registered at /ws/v1/buses");
        } catch (Exception e) {
            log.error("Failed to register WebSocket endpoint", e);
        }
    }

    private void registerFilters(ServletContextHandler context) {
        FilterHolder authFilter = new FilterHolder(new AuthFilter());
        context.addFilter(authFilter, "/api/v1/*", EnumSet.of(DispatcherType.REQUEST));
        log.info("AuthFilter registered for /api/v1/*");
    }

    private void registerServlets(ServletContextHandler context) {
        context.addServlet(new ServletHolder(new HealthCheckServlet()), "/live");
        context.addServlet(new ServletHolder(new HealthCheckServlet()), "/ready");
        context.addServlet(new ServletHolder(new HealthCheckServlet()), "/health");

        context.addServlet(new ServletHolder(new AuthServlet()), "/api/v1/login");
        context.addServlet(new ServletHolder(new AuthServlet()), "/api/v1/register");

        context.addServlet(new ServletHolder(new BusServlet()), "/api/v1/buses/*");
        context.addServlet(new ServletHolder(new BusServlet()), "/api/v1/routes");

        log.info("REST API endpoints registered under /api/v1/*");
    }

    private void registerStaticResources(ServletContextHandler context) {
        java.net.URL resourceUrl = RestApiServer.class.getClassLoader().getResource("index.html");
        if (resourceUrl != null) {
            String webRootPath = resourceUrl.toExternalForm().replace("index.html", "");
            context.setResourceBase(webRootPath);

            ServletHolder staticHolder = new ServletHolder("default", org.eclipse.jetty.servlet.DefaultServlet.class);
            staticHolder.setInitParameter("dirAllowed", "false");
            staticHolder.setInitParameter("welcomeServlets", "true");

            context.addServlet(staticHolder, "/");
            log.info("Static resources registered from: {}", webRootPath);
        } else {
            log.warn("index.html not found in resources; static file serving disabled");
        }
    }

    private void gracefulShutdown() {
        log.info("Shutdown signal received, stopping server gracefully...");
        try {
            GPSDataSimulator.stopSimulation();
            if (server != null && server.isRunning()) {
                server.stop();
            }
            log.info("Server stopped gracefully");
        } catch (Exception e) {
            log.error("Error during graceful shutdown", e);
        }
    }

    public void stop() throws Exception {
        gracefulShutdown();
    }
}