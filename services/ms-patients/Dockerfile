FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
COPY pom.xml ./
COPY services/ms-patients/pom.xml services/ms-patients/pom.xml
COPY services/ms-patients/mvnw services/ms-patients/mvnw
COPY services/ms-patients/.mvn services/ms-patients/.mvn
COPY services/ms-patients/src services/ms-patients/src
RUN chmod +x services/ms-patients/mvnw && \
    cd services/ms-patients && ./mvnw -B -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/ms-patients/target/ms-patients-*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java","-jar","/app/app.jar"]
