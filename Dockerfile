# Multi-stage build: a JDK image compiles the app, a smaller JRE image runs it.
# Build:  docker build -t hardwarestore-api .
# Run:    docker compose --profile app up -d --build   (see compose.yaml)

# ---------- Stage 1: build ----------
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# Download dependencies first, in their own layer: it is reused until pom.xml changes,
# so changing only the source code does not download everything again.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# Tests are not run here: CI runs them (they need Docker for Testcontainers).
COPY src/ src/
RUN ./mvnw -B -q package -DskipTests -Djacoco.skip=true \
    && cp target/hardwarestore-*.jar app.jar \
    # Split the jar into layers (libraries, Spring Boot loader, our code), so an image rebuilt
    # after a code change only replaces the small "application" layer.
    && java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---------- Stage 2: run ----------
FROM eclipse-temurin:25-jre

# curl is only for the HEALTHCHECK below.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    # Never run the app as root.
    && useradd --system --uid 10001 --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
# Least-often-changed layers first.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER app
EXPOSE 8080

# The JVM sizes its heap from the container memory limit, not the host's RAM.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
