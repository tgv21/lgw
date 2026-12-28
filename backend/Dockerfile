# Loup Garou World — backend (Spring Boot REST API, client of the core).
#   docker build -t lgw-backend backend
#   docker run -p 8080:8080 -e CORE_SOCKET_HOST=core -e LGW_CORE_PORT=9000 \
#     -e DISCORD_CLIENT_ID=... -e DISCORD_CLIENT_SECRET=... lgw-backend

# --- Build ---
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
# Dependencies first, so they stay cached while only the code changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# --- Run ---
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/target/lgw-backend-0.0.1-SNAPSHOT.jar /app/lgw-backend.jar
RUN useradd --system --no-create-home lgw
USER lgw

# Where the core is (the backend keeps retrying until it answers), and the HTTP port.
ENV CORE_SOCKET_HOST=core \
    LGW_CORE_PORT=9000 \
    BACKEND_PORT=8080 \
    SERVER_FORWARD_HEADERS_STRATEGY=native
# native: Tomcat takes the client's scheme from X-Forwarded-Proto, from proxies on private networks only
# (the frontend's nginx). Behind HTTPS, the backend then builds https:// Discord redirect URIs and secure
# cookies.
# Also read from the environment: DISCORD_CLIENT_ID, DISCORD_CLIENT_SECRET, FRONTEND_URL,
# SPRING_PROFILES_ACTIVE (dev: no Discord, dev login).
EXPOSE 8080

# Healthy once Spring answers UP (no curl in the image: plain HTTP over bash's /dev/tcp).
HEALTHCHECK --interval=3s --timeout=3s --start-period=20s --retries=40 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/$BACKEND_PORT && printf "GET /actuator/health HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3 && grep -q "\"UP\"" <&3'

ENTRYPOINT ["java", "-jar", "/app/lgw-backend.jar"]
