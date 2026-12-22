plugins {
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(libs.wiremock.standalone)
    // Component tests of the game page in a headless browser (test-plan.md, Component tier).
    testImplementation(libs.playwright)
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName = "session-service.jar"
}

tasks.named<Jar>("jar") { enabled = false }
