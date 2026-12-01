# Step 1: Build stage using Maven and JDK 25
FROM maven:3.9-eclipse-temurin-25-alpine AS build
WORKDIR /app
# Resolve dependencies in their own layer so code changes don't re-download them.
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q clean package -DskipTests

# Step 2: Lightweight runtime stage with JRE 25, running as a non-root user
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
# The demo seeder writes its report under seed-output/, so the app user needs to own /app.
RUN chown -R app:app /app
USER app
EXPOSE 8080
# Containers run the production profile; ProductionSafetyCheck refuses to start on unsafe settings.
# docker-compose.yml overrides this to dev for running the whole stack locally.
ENV SPRING_PROFILES_ACTIVE=prod
# Container-aware heap sizing instead of the JVM's default quarter of host memory.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "-jar", "app.jar"]
