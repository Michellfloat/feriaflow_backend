# Estagio 1: Build com Maven
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
# maven.test.skip tambem ignora a compilacao dos testes (os ITs exigem Docker, indisponivel no build)
RUN mvn -B clean package -Dmaven.test.skip=true

# Estagio 2: Execucao apenas com JRE, sem root, com suporte a fontes (PDF/XLSX) e timezone
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app

RUN apk add --no-cache fontconfig ttf-dejavu tzdata \
    && cp /usr/share/zoneinfo/America/Sao_Paulo /etc/localtime \
    && echo "America/Sao_Paulo" > /etc/timezone \
    && addgroup -S app \
    && adduser -S app -G app

COPY --from=build /app/target/*.jar app.jar
RUN chown -R app:app /app

USER app
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
    CMD wget -qO- http://localhost:8080/api/auth/config > /dev/null || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.awt.headless=true", "-Dfile.encoding=UTF-8", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]