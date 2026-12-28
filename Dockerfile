FROM node:24-alpine AS ui
WORKDIR /ui
COPY web/package*.json ./
RUN npm ci
COPY web/ ./
RUN npm run build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /project
COPY pom.xml ./
COPY src/ src/
COPY --from=ui /ui/dist/ web/dist/
RUN mvn -B -ntp clean package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /project/target/agent-in-depth.jar app.jar
USER 10001:10001
ENTRYPOINT ["java","-jar","app.jar"]
