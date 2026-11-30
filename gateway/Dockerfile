# Dockerfile du Gateway — S2-11.
# Derive du modele fourni par Student 7 (branche origin/config).
# Le contexte de build attendu est la RACINE du depot :
#   docker build -f gateway/Dockerfile -t soa-gateway:s2-11 .
#
# Le Gateway cible Java 21 (voir gateway/pom.xml et la CI) : le stage de build
# et le stage d'execution utilisent donc la meme version majeure.
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace

COPY gateway/pom.xml ./gateway/pom.xml
COPY gateway/src ./gateway/src

WORKDIR /workspace/gateway
RUN mvn -B -ntp -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app && apk add --no-cache wget
USER app
WORKDIR /app

COPY --from=build --chown=app:app /workspace/gateway/target/*.jar app.jar

# Le port d'ecoute est fourni par SERVER_PORT : 8080 dans le compose Student 7,
# 8090 par defaut en local (voir src/main/resources/application.yml).
EXPOSE 8080 8090

HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=12 \
  CMD wget -q -O - "http://127.0.0.1:${SERVER_PORT:-8080}/actuator/health" | grep -q UP

ENTRYPOINT ["java", "-jar", "app.jar"]
