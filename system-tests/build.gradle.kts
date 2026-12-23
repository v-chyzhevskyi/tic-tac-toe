// Black-box tests: boot both real bootJars as separate processes and talk to them over HTTP.
dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
}

val engineJar = project(":engine-service").tasks.named<Jar>("bootJar")
val sessionJar = project(":session-service").tasks.named<Jar>("bootJar")

tasks.named<Test>("test") {
    inputs.files(engineJar, sessionJar).withPropertyName("serviceJars")
    // Test isolation (ADR-0007): no test (nor a service it starts) sees the operator's key or can
    // resolve the real provider.
    environment = environment.filterKeys { !it.startsWith("MODEL_") }
    systemProperty("jdk.net.hosts.file", file("src/test/resources/test-hosts").absolutePath)
    doFirst {
        systemProperty(
            "engine.jar",
            engineJar
                .get()
                .archiveFile
                .get()
                .asFile.absolutePath,
        )
        systemProperty(
            "session.jar",
            sessionJar
                .get()
                .archiveFile
                .get()
                .asFile.absolutePath,
        )
    }
}
