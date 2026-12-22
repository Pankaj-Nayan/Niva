# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# The wrapper fetches Maven once and gives up on any error, such as Maven Central limiting requests
# (429). Maven itself retries those when it downloads the dependencies.
RUN --mount=type=cache,target=/root/.m2 \
    for pause in 10 30 60 none; do \
        sh mvnw -B -ntp -q --version > /dev/null && break; \
        [ "$pause" = none ] && exit 1; \
        echo "Fetching Maven failed, trying again in ${pause}s"; sleep "$pause"; \
    done
# The tests need Docker, so they run before the image is built (see backend-ci.yml).
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -ntp -q package -DskipTests \
    && java -Djarmode=tools -jar target/niva-backend-*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25-jre-alpine
# Security fixes that are newer than the base image
RUN apk upgrade --no-cache
WORKDIR /srv
RUN adduser -S -D -H -u 10001 niva
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER niva
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
# An image runs in prod unless told otherwise, and refuses to start without its settings.
ENV SPRING_PROFILES_ACTIVE=prod
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=6 \
    CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/actuator/health/readiness"]
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
