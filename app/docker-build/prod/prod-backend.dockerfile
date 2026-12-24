# Built with the JDK image and the Maven wrapper, like dev (decisions/0034).
FROM docker.io/library/eclipse-temurin:27.0.1.1_4-jdk AS build
WORKDIR /app
COPY ./mvnw ./pom.xml /app/
COPY ./.mvn /app/.mvn
COPY ./src /app/src
# package stops before failsafe: since failsafe 3.6, -DskipTests no longer skips the integration tests
RUN ./mvnw -B clean package -DskipTests

FROM docker.io/library/eclipse-temurin:27.0.1.1_4-jre-alpine
# Runs unprivileged (spec 0037), like the agent's image. The backend writes only to /tmp and the built-in agent's folders; logs go to standard output.
# The built-in agent's folders (spec 0042) belong to it, mode 0700, so their volumes do too on first use.
RUN addgroup -S -g 10001 arbitaja && adduser -S -D -H -u 10001 -G arbitaja arbitaja \
 && mkdir -p /run/arbitaja-agent/keys /run/arbitaja-agent/config /run/arbitaja-agent/state \
 && chown arbitaja:arbitaja /run/arbitaja-agent/keys /run/arbitaja-agent/config /run/arbitaja-agent/state \
 && chmod 700 /run/arbitaja-agent/keys /run/arbitaja-agent/config /run/arbitaja-agent/state
WORKDIR /opt/arbitaja/
COPY --from=build --chown=arbitaja:arbitaja /app/target/*.jar /opt/arbitaja/backend.jar
USER arbitaja
CMD ["java", "-jar", "backend.jar"]
