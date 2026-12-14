# Debian image: the protoc plugin does not run on Alpine.
FROM maven:3.9.13-eclipse-temurin-21 AS build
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
COPY services/ms-medical-professionals/pom.xml services/ms-medical-professionals/pom.xml
COPY services/ms-medical-professionals/src services/ms-medical-professionals/src
# Maven Central fails now and then; -U retries artifacts that could not be downloaded.
RUN for attempt in 1 2 3; do \
        mvn -B -U -f services/ms-medical-professionals/pom.xml -Dmaven.test.skip=true clean package && exit 0; \
        echo "Maven build failed (attempt $attempt)"; sleep 20; \
    done; exit 1

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /workspace/services/ms-medical-professionals/target/ms-medical-professionals-*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java","-jar","/app/app.jar"]
