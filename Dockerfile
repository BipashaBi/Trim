FROM alpine:3.24 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2 \
    apk add --no-cache openjdk21-jdk maven && \
    JAVA_HOME=/usr/lib/jvm/java-21-openjdk mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine
COPY --from=build --chown=10001:10001 /build/target/trim-*.jar /trim.jar
USER 10001
EXPOSE 3000
HEALTHCHECK --interval=10s --timeout=5s --start-period=120s --retries=6 CMD wget -Y off -q -O - "http://127.0.0.1:${PORT:-3000}/actuator/health/readiness" || exit 1
ENTRYPOINT ["java","-XX:MaxRAMPercentage=65","-jar","/trim.jar"]
