# Loup Garou World — core (game rules), socket server for the backend.
#   docker build -t lgw-core core
#   docker run -p 9000:9000 lgw-core

# --- Build: the shaded jar (target/lgw-core.jar) ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
# Dependencies first, so they stay cached while only the code changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# --- Run ---
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/lgw-core.jar /app/lgw-core.jar
RUN useradd --system --no-create-home lgw
USER lgw

# Port of the socket the backend connects to.
ENV CORE_SOCKET_PORT=9000
EXPOSE 9000

# Healthy once the socket listens. Checked in /proc/net/tcp rather than by connecting: the core
# accepts a single backend, a probe connection would get in its way.
HEALTHCHECK --interval=2s --timeout=2s --start-period=5s --retries=30 \
  CMD sh -c 'port=$(printf "%04X" "$CORE_SOCKET_PORT"); grep -qE "^ *[0-9]+: [0-9A-F]+:$port [0-9A-F]+:0000 0A" /proc/net/tcp /proc/net/tcp6'

# exec: java is PID 1 and gets SIGTERM, so the core says CORE_SHUTDOWN to the backend before stopping.
ENTRYPOINT ["sh", "-c", "exec java -jar /app/lgw-core.jar \"$CORE_SOCKET_PORT\""]
