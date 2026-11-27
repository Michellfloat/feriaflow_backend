# Estágio 1: Build com Maven
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
# maven.test.skip também ignora a COMPILAÇÃO dos testes (os ITs exigem Docker, que não existe no build)
RUN mvn clean package -Dmaven.test.skip=true

# Estágio 2: Execução apenas com JRE, sem root
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
