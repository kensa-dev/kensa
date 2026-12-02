description = "Kensa UI Testing — JUnit 5 adapter"

val fixtures = sourceSets.create("fixtures") {
    kotlin.srcDir("../junit-common/src/fixtures/kotlin")
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

configurations[fixtures.implementationConfigurationName].extendsFrom(configurations.implementation.get())

dependencies {
    api(project(":core"))
    api(project(":framework-uitesting"))
    api(project(":framework-junit5"))

    compileOnly(platform(libs.junit5Bom))
    compileOnly(libs.junit5JupiterApi)

    testImplementation(platform(libs.junit5Bom))
    testImplementation(libs.junit5JupiterApi)
    testImplementation(libs.junit5JupiterEngine)
    testImplementation(libs.junit5JupiterParams)
    testImplementation(libs.junit5PlatformTestKit)
    testImplementation(platform(libs.kotestBom))
    testImplementation(libs.kotestAssertionsCoreJvm)
    testImplementation(fixtures.output)

    "fixturesImplementation"(platform(libs.junit5Bom))
    "fixturesImplementation"(libs.junit5JupiterApi)
    "fixturesImplementation"(libs.junit5JupiterParams)
}

// Shared sources with framework-uitesting-junit6; canonical copy in ../junit-common.
sourceSets.main { kotlin.srcDir("../junit-common/src/main/kotlin") }
sourceSets.test { kotlin.srcDir("../junit-common/src/test/kotlin") }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
