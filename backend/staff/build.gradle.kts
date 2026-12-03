plugins {
  kotlin("jvm")
  kotlin("plugin.spring")
  id("org.springframework.boot")
}

dependencies {
  implementation(project(":shared"))
  implementation("org.springframework.boot:spring-boot-starter-grpc-server")
  implementation("org.springframework.boot:spring-boot-starter-data-r2dbc")
  implementation("org.springframework.boot:spring-boot-starter-flyway")
  implementation("org.springframework.boot:spring-boot-starter-kafka")
  implementation("org.flywaydb:flyway-database-postgresql")
  implementation("org.jetbrains.kotlin:kotlin-reflect")
  runtimeOnly("org.postgresql:r2dbc-postgresql")
  runtimeOnly("org.postgresql:postgresql")
}

tasks.bootJar { archiveFileName.set("app.jar") }
