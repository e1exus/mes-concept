FROM gradle:9.2-jdk21 AS build
WORKDIR /app

COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY shared/build.gradle.kts shared/
COPY staff/build.gradle.kts staff/
COPY shared/src shared/src
COPY staff/src/main staff/src/main

RUN --mount=type=cache,id=mes-staff-gradle,target=/home/gradle/.gradle/caches/modules-2,sharing=locked gradle :staff:bootJar --no-daemon

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/staff/build/libs/app.jar app.jar
USER 10001
EXPOSE 9090
ENTRYPOINT ["java", "-jar", "app.jar"]
