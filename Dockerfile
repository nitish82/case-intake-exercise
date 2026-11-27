# One service that serves the review screen and the API together, for hosting (see render.yaml).
# Secrets are not part of the image: ANTHROPIC_API_KEY and APP_UPLOAD_PASSWORD come from the host's environment.

# 1. Build the review screen.
FROM node:22-slim AS screen
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# 2. Build the backend.
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /src/backend
COPY backend/ ./
RUN chmod +x mvnw && ./mvnw -B -q package -DskipTests

# 3. Run it: the backend serves the built screen as static files next to /api, from one address.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend /src/backend/target/caseintake.jar app.jar
COPY --from=screen /src/frontend/dist static/
COPY catalog catalog
COPY documents documents
COPY out out
COPY fixtures fixtures
ENV SPRING_WEB_RESOURCES_STATIC_LOCATIONS=file:/app/static/
# Free hosting plans give about 512 MB; let the JVM size itself to the container.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
