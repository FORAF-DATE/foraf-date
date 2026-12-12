FROM maven:3.9.13-eclipse-temurin-21-alpine AS build
WORKDIR /workspace

# Configurar Maven con timeouts más largos para conexiones lentas
RUN mkdir -p /root/.m2 && \
    echo '<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0" \
  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \
  xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0 https://maven.apache.org/xsd/settings-1.0.0.xsd"> \
  <profiles><profile><id>default</id><properties>\
    <maven.connect.timeout>120000</maven.connect.timeout>\
    <maven.read.timeout>300000</maven.read.timeout>\
  </properties></profile></profiles>\
  <activeProfiles><activeProfile>default</activeProfile></activeProfiles>\
</settings>' > /root/.m2/settings.xml

COPY pom.xml ./
COPY services/ms-service-catalog/pom.xml services/ms-service-catalog/pom.xml
COPY services/ms-service-catalog/src services/ms-service-catalog/src
RUN mvn -B -f services/ms-service-catalog/pom.xml -Dmaven.test.skip=true clean package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/ms-service-catalog/target/ms-service-catalog-*.jar app.jar
EXPOSE 8083
ENTRYPOINT ["java","-jar","/app/app.jar"]
