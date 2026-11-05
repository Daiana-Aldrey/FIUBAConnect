plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    java
}

group = "ar.edu.uba.fiuba.connect"
version = "0.0.1-SNAPSHOT"

java {
    // LTS. El plugin foojay descarga el toolchain automáticamente si no está local.
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }

    sourceSets {
        main {
            resources.srcDir("src/seeds")
        }
    }
}

dependencies {
    // --- Persistencia ---
    implementation(libs.spring.boot.starter.data.jpa)
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)

    // --- Web / API ---
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.springdoc.openapi.starter.webmvc.ui)

    // --- Almacenamiento / MinIO & Optimización de Imágenes ---
    implementation(libs.aws.s3)
    implementation(libs.thumbnailator)
    implementation(libs.imageio.webp)

    // --- Seguridad / Auth (Google OAuth2 + validación de dominio GSuite) ---
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.client)
    implementation(libs.spring.boot.starter.oauth2.resource.server)

    // --- Utilidades ---
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    implementation(libs.jsoup)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstruct.processor)
    annotationProcessor(libs.spring.boot.configuration.processor)
    developmentOnly(libs.spring.boot.devtools)

    // --- Test ---
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.data.jpa.test)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.spring.security.test)
    testImplementation(platform(libs.testcontainers.bom))
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
    options.compilerArgs.add("--enable-preview")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Los tests de integración levantan un PostgreSQL efímero vía Testcontainers
    systemProperty("file.encoding", "UTF-8")
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = false
    }
}
