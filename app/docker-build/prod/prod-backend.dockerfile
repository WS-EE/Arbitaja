FROM maven:3.10.2-eclipse-temurin-25 AS build
WORKDIR /app
COPY ./pom.xml /app
COPY ./src /app/src
# package stops before failsafe: since failsafe 3.6, -DskipTests no longer skips the integration tests
RUN mvn clean package -DskipTests

FROM eclipse-temurin:25.0.5.1_2-jre-alpine
WORKDIR /opt/arbitaja/
COPY --from=build /app/target/*.jar /opt/arbitaja/backend.jar
CMD ["java", "-jar", "backend.jar"]
