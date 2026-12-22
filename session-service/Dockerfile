# Build context: repository root (see docker-compose.yml).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY engine-service engine-service
COPY session-service session-service
COPY system-tests/build.gradle.kts system-tests/build.gradle.kts
RUN ./gradlew --no-daemon -q :session-service:bootJar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/session-service/build/libs/session-service.jar app.jar
ENV PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=20s --retries=10 \
  CMD bash -c 'exec 3<>/dev/tcp/localhost/$PORT && printf "GET /actuator/health HTTP/1.0\r\n\r\n" >&3 && grep -q UP <&3'
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
