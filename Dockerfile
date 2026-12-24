FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src src
RUN mvn -B -DskipTests package
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /build/target/linkkar-1.0.0.jar /app/linkkar.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/linkkar.jar"]
