FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN adduser -D -H agri
WORKDIR /app
COPY --from=build /src/target/agriledger-0.1.0.jar app.jar
USER agri
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
