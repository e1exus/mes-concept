plugins {
  `java-library`
  kotlin("jvm")
  id("com.google.protobuf")
}

val grpcVersion = "1.83.1"
val grpcKotlinVersion = "1.4.3"
val protobufVersion = "4.35.1"

dependencies {
  api(platform("org.springframework.boot:spring-boot-dependencies:4.1.1"))
  api("org.springframework:spring-r2dbc")
  api("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
  api("org.jetbrains.kotlinx:kotlinx-coroutines-jdk8")
  api("io.grpc:grpc-protobuf:$grpcVersion")
  api("io.grpc:grpc-stub:$grpcVersion")
  api("io.grpc:grpc-kotlin-stub:$grpcKotlinVersion")
  api("com.google.protobuf:protobuf-java:$protobufVersion")
  compileOnly("javax.annotation:javax.annotation-api:1.3.2")
}

protobuf {
  protoc { artifact = "com.google.protobuf:protoc:$protobufVersion" }
  plugins {
    create("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:$grpcVersion" }
    create("grpckt") { artifact = "io.grpc:protoc-gen-grpc-kotlin:$grpcKotlinVersion:jdk8@jar" }
  }
  generateProtoTasks {
    all().forEach {
      it.plugins {
        create("grpc")
        create("grpckt")
      }
    }
  }
}
