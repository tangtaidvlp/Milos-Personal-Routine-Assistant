# Build the jar inside the image, so Railway can build straight from the repository.
FROM eclipse-temurin:25-jdk AS build
RUN apt-get update && apt-get install -y --no-install-recommends git && rm -rf /var/lib/apt/lists/*
WORKDIR /src
# Railway passes the commit as a build argument; other builds read it from .git.
ARG RAILWAY_GIT_COMMIT_SHA
COPY . .
RUN chmod +x gradlew && ./gradlew bootJar --no-daemon

FROM eclipse-temurin:25-jre
LABEL authors="tommtang2106"
COPY --from=build /src/build/libs/routinemanager-1.0.0-beta.jar /opt/app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/opt/app/app.jar"]
