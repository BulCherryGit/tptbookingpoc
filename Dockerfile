FROM node:22-alpine AS ui-build
WORKDIR /workspace/ui
COPY ui/package.json ui/package-lock.json ./
RUN npm ci
COPY ui/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-21 AS app-build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
COPY --from=ui-build /workspace/ui/dist/ ./src/main/resources/static/
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=app-build /workspace/target/tptbookingpoc-0.0.1-SNAPSHOT.jar ./app.jar
ENV H2_CONSOLE_ENABLED=false
ENV AI_LOG_CONTENT=false
EXPOSE 10000
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 -jar /app/app.jar"]
