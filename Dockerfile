# syntax=docker/dockerfile:1

# ---- 1. Build: compile and package the jar with Maven (tests run in CI / mvn test, not here) ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
# Download dependencies first: this layer is reused while pom.xml doesn't change
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && java -Djarmode=layertools -jar target/finlab-*.jar extract --destination target/layers

# ---- 2. Run: only a JRE and the app, as a non-root user ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S finlab && adduser -S finlab -G finlab
WORKDIR /app
# One layer per kind of file, from the least to the most frequently changed:
# a code change only rebuilds the last (small) layer
COPY --from=build /build/target/layers/dependencies/ ./
COPY --from=build /build/target/layers/spring-boot-loader/ ./
COPY --from=build /build/target/layers/snapshot-dependencies/ ./
COPY --from=build /build/target/layers/application/ ./
USER finlab
EXPOSE 8081
# The JVM sizes its heap from the container's memory limit, not from the host's RAM
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
    CMD wget -qO- http://localhost:8081/actuator/health | grep -q '"status":"UP"' || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
