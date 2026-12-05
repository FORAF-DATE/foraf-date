FROM maven:3.9.13-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml ./
COPY services/ms-auth/pom.xml services/ms-auth/pom.xml
COPY services/ms-auth/src services/ms-auth/src
RUN mvn -B -f services/ms-auth/pom.xml -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/ms-auth/target/ms-auth-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
