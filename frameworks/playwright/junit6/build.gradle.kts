description = "Kensa Playwright UI testing for JUnit 6"

// Shared sources with framework-playwright-junit5; canonical copy in ../junit-common.
sourceSets.main { kotlin.srcDir("../junit-common/src/main/kotlin") }
sourceSets.test {
    kotlin.srcDir("../junit-common/src/test/kotlin")
    java.srcDir("../junit-common/src/test/java")
}

dependencies {
    api(project(":framework-playwright"))
    api(project(":framework-uitesting-junit6"))

    testImplementation(platform(libs.junit6Bom))
    testImplementation(libs.junit6JupiterApi)
    testImplementation(libs.junit6JupiterEngine)
    testRuntimeOnly(libs.junit6PlatformLauncher)
    testImplementation(platform(libs.kotestBom))
    testImplementation(libs.kotestAssertionsCoreJvm)
    testImplementation(libs.mockitoKotlin)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
