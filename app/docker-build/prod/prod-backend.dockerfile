# Built with the JDK image and the Maven wrapper, like dev (decisions/0034).
FROM docker.io/library/eclipse-temurin:25.0.5.1_2-jdk AS build
WORKDIR /app
COPY ./mvnw ./pom.xml /app/
COPY ./.mvn /app/.mvn
COPY ./src /app/src
# package stops before failsafe: since failsafe 3.6, -DskipTests no longer skips the integration tests
RUN ./mvnw -B clean package -DskipTests

FROM docker.io/library/eclipse-temurin:25.0.5.1_2-jre-alpine
WORKDIR /opt/arbitaja/
COPY --from=build /app/target/*.jar /opt/arbitaja/backend.jar
CMD ["java", "-jar", "backend.jar"]
