FROM maven:3.10.2-eclipse-temurin-25
WORKDIR /opt/arbitaja/
COPY ./pom.xml /opt/arbitaja/
RUN mvn dependency:copy-dependencies

CMD [ "mvn", "spring-boot:run" ]
