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

// Test isolation (ADR-0007): no test sees the operator's key or can resolve the real provider.
tasks.withType<Test>().configureEach {
    environment = environment.filterKeys { !it.startsWith("MODEL_") }
    systemProperty("jdk.net.hosts.file", file("src/test/resources/test-hosts").absolutePath)
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName = "session-service.jar"
}

tasks.named<Jar>("jar") { enabled = false }

// Downloads the headless Chromium the page tests use (plus its OS libraries on Linux), at the
// version pinned by the Playwright dependency. Optional locally: the first test run fetches it too.
tasks.register<JavaExec>("installPlaywrightBrowsers") {
    group = "verification"
    description = "Installs Chromium for the Playwright page tests."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.microsoft.playwright.CLI")
    args(
        listOf("install") +
            (if (System.getProperty("os.name").startsWith("Linux")) listOf("--with-deps") else emptyList()) +
            listOf("chromium"),
    )
}
