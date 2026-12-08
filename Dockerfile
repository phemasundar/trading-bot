# ============================================================
# Stage 1: Build — Maven + JDK 21 to produce the JAR
# ============================================================
FROM maven:3.9.6-eclipse-temurin-21 AS builder

WORKDIR /build

# Copy dependency manifests first (improves layer caching)
COPY pom.xml .
RUN mvn dependency:go-offline -q

# Copy full source and build the JAR
COPY src ./src
RUN mvn package -Dmaven.test.skip=true -q

# ============================================================
# Stage 2: Runtime — slim JRE 21 image
# ============================================================
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Copy the fat JAR from build stage
COPY --from=builder /build/target/trading-bot-1.0-SNAPSHOT.jar app.jar

# Cloud Run injects PORT env var; Spring Boot uses server.port
ENV SERVER_PORT=8080
EXPOSE 8080

# Memory-friendly JVM flags and America/Chicago timezone for Cloud Run 1Gi containers
ENTRYPOINT ["java", \
  "-XX:MaxRAMPercentage=75.0", \
  "-Xms128m", \
  "-XX:+UseContainerSupport", \
  "-Duser.timezone=America/Chicago", \
  "-Dspring.profiles.active=production", \
  "-jar", "app.jar"]
