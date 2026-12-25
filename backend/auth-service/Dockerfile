# Stage 1: Build Auth Service with Maven
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

# Copy the entire multi-module backend source tree
COPY . .

# Build auth-service via trusted Google Maven Central mirror first, then Maven Central fallback, with retry + backoff to avoid HTTP 429
RUN set -e; \
    printf '%s\n' \
      '<settings>' \
      '  <mirrors>' \
      '    <mirror>' \
      '      <id>google-maven-central</id>' \
      '      <name>Google Maven Central Mirror</name>' \
      '      <url>https://maven-central.storage-download.googleapis.com/maven2</url>' \
      '      <mirrorOf>central</mirrorOf>' \
      '    </mirror>' \
      '  </mirrors>' \
      '</settings>' > /tmp/mirror-settings.xml; \
    MVN_OPTS="-Dmaven.artifact.threads=2 -Dmaven.wagon.http.retryHandler.count=5 -Dhttp.keepAlive=false"; \
    build_ok=0; \
    delay=5; \
    for attempt in 1 2 3; do \
        echo "Maven build attempt $attempt via Google Maven Central mirror..."; \
        if mvn -B -s /tmp/mirror-settings.xml $MVN_OPTS clean package -pl auth-service -am -DskipTests; then \
            build_ok=1; \
            break; \
        fi; \
        echo "Mirror attempt $attempt failed; retrying in ${delay}s..."; \
        sleep "$delay"; \
        delay=$((delay * 2)); \
    done; \
    if [ "$build_ok" -ne 1 ]; then \
        delay=10; \
        for attempt in 1 2 3; do \
            echo "Maven build fallback attempt $attempt via Maven Central..."; \
            if mvn -B $MVN_OPTS clean package -pl auth-service -am -DskipTests; then \
                build_ok=1; \
                break; \
            fi; \
            echo "Central fallback attempt $attempt failed; retrying in ${delay}s..."; \
            sleep "$delay"; \
            delay=$((delay * 2)); \
        done; \
    fi; \
    rm -f /tmp/mirror-settings.xml; \
    [ "$build_ok" -eq 1 ]

# Stage 2: Minimal JRE 21 Runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup \
    && mkdir -p /app/uploads/resumes /app/uploads/certificates \
    && chown -R appuser:appgroup /app

# Copy the exact Spring Boot executable JAR
COPY --chown=appuser:appgroup --from=builder /build/auth-service/target/auth-service-0.0.1-SNAPSHOT.jar app.jar

USER appuser

EXPOSE 8101
ENTRYPOINT ["java", "-jar", "app.jar"]
