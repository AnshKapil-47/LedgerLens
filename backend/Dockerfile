# Stage 1: Build executable Spring Boot JAR with Maven Wrapper
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -DskipTests package

# Stage 2: Lightweight Java 25 JRE runtime tuned for Render Free (512 MB RAM)
FROM eclipse-temurin:25-jre
WORKDIR /app

RUN groupadd -r appuser && useradd -r -g appuser -d /app appuser

COPY --from=build /workspace/target/ledgerlens-backend-*.jar /app/app.jar
RUN chown -R appuser:appuser /app

USER appuser

ENV JAVA_TOOL_OPTIONS="-XX:+UseSerialGC -Xms128m -Xmx320m -XX:MaxMetaspaceSize=128m -Djava.security.egd=file:/dev/./urandom"
EXPOSE 8000

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
