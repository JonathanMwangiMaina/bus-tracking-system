# Multi-stage Dockerfile for Bus Tracking System
# Build stage
FROM maven:3.9.6-eclipse-temurin-17-alpine AS builder

WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Runtime stage
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

# Create non-root user
RUN addgroup -g 1000 -S appgroup && \
    adduser -u 1000 -S appuser -G appgroup

# Install curl for health checks
RUN apk add --no-cache curl

# Copy the built jar
COPY --from=builder /app/target/bus-tracking-system-1.0.0-SNAPSHOT.jar /app/app.jar

# Create data directory with proper permissions
RUN mkdir -p /app/data && chown -R appuser:appgroup /app

USER appuser

# Environment variables with defaults
ENV PORT=8080 \
    DB_PATH=/app/data/bus_tracking.db \
    ENV=prod \
    ENABLE_SIMULATOR=false

# Expose port
EXPOSE 8080

# Health checks
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD curl -f http://localhost:${PORT}/ready || exit 1

# Run the application
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]