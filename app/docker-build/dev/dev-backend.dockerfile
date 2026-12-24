# The JDK image plus the Maven wrapper: Java's version is the tag's own version, which Dependabot can follow,
# and Maven's version is the one in .mvn/wrapper/maven-wrapper.properties (decisions/0034).
FROM docker.io/library/eclipse-temurin:27.0.1.1_4-jdk
WORKDIR /opt/arbitaja/
COPY ./mvnw ./pom.xml /opt/arbitaja/
COPY ./.mvn /opt/arbitaja/.mvn
RUN ./mvnw -B -q dependency:copy-dependencies

CMD [ "./mvnw", "spring-boot:run" ]
