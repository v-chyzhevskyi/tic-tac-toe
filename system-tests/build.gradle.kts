// Black-box tests: boot both real bootJars as separate processes and talk to them over HTTP.
dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.assertj:assertj-core")
}

val engineJar = project(":engine-service").tasks.named<Jar>("bootJar")
val sessionJar = project(":session-service").tasks.named<Jar>("bootJar")

tasks.named<Test>("test") {
    inputs.files(engineJar, sessionJar).withPropertyName("serviceJars")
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
