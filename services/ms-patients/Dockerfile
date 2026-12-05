FROM maven:3.9.13-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml ./
COPY services/ms-patients/pom.xml services/ms-patients/pom.xml
COPY services/ms-patients/src services/ms-patients/src
RUN mvn -B -f services/ms-patients/pom.xml -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/ms-patients/target/ms-patients-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java","-jar","/app/app.jar"]
