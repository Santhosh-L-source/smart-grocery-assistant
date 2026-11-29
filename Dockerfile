# ===================================================
# Stage 1: Build Backend (Spring Boot 3 + Java 21)
# ===================================================
FROM maven:3.9.9-eclipse-temurin-21 AS backend-builder
WORKDIR /app

COPY backend/pom.xml .
RUN mvn dependency:go-offline -B

COPY backend/src ./src

RUN mvn clean package -DskipTests

# ===================================================
# Stage 2: Minimal Production Runtime Image
# ===================================================
FROM eclipse-temurin:21-jre-jammy
WORKDIR /app

RUN groupadd -r spring && useradd -r -g spring spring
COPY --from=backend-builder /app/target/*.jar app.jar
RUN mkdir -p /app/uploads && chown -R spring:spring /app

USER spring:spring

EXPOSE 8080
ENV PORT=8080

ENTRYPOINT ["java", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
