# ============================================================================
# CampusResolve — Java Spring Boot 3.4.5 Backend Dockerfile (Multi-Stage)
# Build from project root: docker build -f backend/Dockerfile -t campusresolve-backend .
# ============================================================================

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace/backend

# Copy Maven wrapper & descriptor first for layer caching
COPY backend/mvnw.cmd backend/pom.xml ./
COPY backend/.mvn ./.mvn
RUN apk add --no-cache maven && mvn -B -q dependency:go-offline

# Copy Java source & compile production JAR (skip tests during image build; run in CI)
COPY backend/src ./src
RUN mvn -B -q clean package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# Create non-root runtime user and persistent mount directories
RUN addgroup -S campusresolve && adduser -S campusresolve -G campusresolve \
    && mkdir -p /app/data /app/uploads \
    && chown -R campusresolve:campusresolve /app

COPY --from=build --chown=campusresolve:campusresolve /workspace/backend/target/campus-complaint-backend-1.0.0.jar /app/app.jar

USER campusresolve

ENV SERVER_PORT=8080 \
    DB_URL="jdbc:h2:file:/app/data/campusresolve_vault;CIPHER=AES;FILE_LOCK=FS" \
    VAULT_FILE_PATH="/app/data/campusresolve-vault.enc" \
    UPLOADS_DIR="/app/uploads" \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

EXPOSE 8080

VOLUME ["/app/data", "/app/uploads"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
    CMD wget -qO- http://localhost:8080/api/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
