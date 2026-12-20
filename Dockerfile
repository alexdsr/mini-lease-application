# Stage 1: build the React app.
FROM node:26.15.1 AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json frontend/.npmrc ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# Stage 2: build the Spring Boot jar with the React build as static resources.
FROM maven:3.9-eclipse-temurin-17 AS backend
WORKDIR /backend
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /frontend/dist ./src/main/resources/static
# Tests run through ./test.sh (they need Docker for Testcontainers), not during the image build.
RUN mvn -q -B package -DskipTests

# Stage 3: runtime image.
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=backend /backend/target/lease-demo-app-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
