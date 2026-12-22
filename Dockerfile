# syntax=docker/dockerfile:1
# One Dockerfile for every service: docker build --build-arg MODULE=auth-service .
# The build stage compiles all modules once and is shared by every image.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY api-gateway api-gateway
COPY auth-service auth-service
COPY user-brand-service user-brand-service
COPY content-service content-service
COPY ai-generation-service ai-generation-service
COPY notification-service notification-service
COPY social-integration-service social-integration-service
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
ARG MODULE
RUN addgroup -S crewmate && adduser -S crewmate -G crewmate
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/*.jar app.jar
USER crewmate
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]
