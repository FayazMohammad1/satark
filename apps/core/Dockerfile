FROM debian:bookworm-slim AS media
RUN apt-get update && apt-get install -y --no-install-recommends espeak-ng python3-pil fonts-dejavu-core && rm -rf /var/lib/apt/lists/*
COPY eval/media /fixtures
RUN /fixtures/build.sh
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY packages/contracts/generated/java packages/contracts/generated/java
COPY apps/core apps/core
COPY --from=media /fixtures/manifest.json apps/core/src/main/resources/media-manifest.json
RUN mvn -q -f apps/core/pom.xml -Dmaven.test.skip=true package
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/apps/core/target/core-0.1.0.jar /app/core.jar
HEALTHCHECK --interval=5s --timeout=4s --start-period=40s CMD bash -c 'exec 3<>/dev/tcp/localhost/8080 && printf "GET /api/health HTTP/1.0\r\n\r\n" >&3 && head -1 <&3 | grep -q "200"'
ENTRYPOINT ["java","-jar","/app/core.jar"]
