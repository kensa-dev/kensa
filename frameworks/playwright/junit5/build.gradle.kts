description = "Kensa Playwright UI testing for JUnit 5"

// Shared sources with framework-playwright-junit6; canonical copy in ../junit-common.
sourceSets.main { kotlin.srcDir("../junit-common/src/main/kotlin") }
sourceSets.test {
    kotlin.srcDir("../junit-common/src/test/kotlin")
    java.srcDir("../junit-common/src/test/java")
}

dependencies {
    api(project(":framework-playwright"))
    api(project(":framework-uitesting-junit5"))

    testImplementation(platform(libs.junit5Bom))
    testImplementation(libs.junit5JupiterApi)
    testImplementation(libs.junit5JupiterEngine)
    testRuntimeOnly(libs.junit5PlatformLauncher)
    testImplementation(platform(libs.kotestBom))
    testImplementation(libs.kotestAssertionsCoreJvm)
    testImplementation(libs.mockitoKotlin)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
