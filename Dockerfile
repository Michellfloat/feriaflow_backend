# Estágio 1: Build com Maven
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn clean package -Dmaven.test.skip=true

# Estágio 2: Execução apenas com JRE, sem root
FROM eclipse-temurin:25-jre-alpine
RUN apk add --no-cache fontconfig ttf-dejavu tzdata \
    && addgroup -S app && adduser -S app -G app
ENV TZ=America/Sao_Paulo \
    SERVER_PORT=8080
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
RUN chown -R app:app /app
USER app
EXPOSE 8080 28481
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD sh -c 'wget -qO- "http://localhost:${SERVER_PORT:-8080}/api/auth/config" > /dev/null || exit 1'
ENTRYPOINT ["java", \
    "-XX:MaxRAMPercentage=75.0", \
    "-Djava.awt.headless=true", \
    "-Dfile.encoding=UTF-8", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-jar", "app.jar"]