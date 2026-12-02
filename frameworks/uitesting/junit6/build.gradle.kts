description = "Kensa UI Testing — JUnit 6 adapter"

val fixtures = sourceSets.create("fixtures") {
    kotlin.srcDir("../junit-common/src/fixtures/kotlin")
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

configurations[fixtures.implementationConfigurationName].extendsFrom(configurations.implementation.get())

dependencies {
    api(project(":core"))
    api(project(":framework-uitesting"))
    api(project(":framework-junit6"))

    compileOnly(platform(libs.junit6Bom))
    compileOnly(libs.junit6JupiterApi)

    testImplementation(platform(libs.junit6Bom))
    testImplementation(libs.junit6JupiterApi)
    testImplementation(libs.junit6JupiterEngine)
    testImplementation(libs.junit6JupiterParams)
    testImplementation(libs.junit6PlatformTestKit)
    testImplementation(platform(libs.kotestBom))
    testImplementation(libs.kotestAssertionsCoreJvm)
    testImplementation(fixtures.output)

    "fixturesImplementation"(platform(libs.junit6Bom))
    "fixturesImplementation"(libs.junit6JupiterApi)
    "fixturesImplementation"(libs.junit6JupiterParams)
}

// Shared sources with framework-uitesting-junit5; canonical copy in ../junit-common.
sourceSets.main { kotlin.srcDir("../junit-common/src/main/kotlin") }
sourceSets.test { kotlin.srcDir("../junit-common/src/test/kotlin") }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
