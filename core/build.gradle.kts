import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.util.zip.ZipFile

apply(plugin = "com.gradleup.shadow")

description = "A BDD testing framework for Kotlin & Java"

sourceSets {
    create("hooks", Action {
        java.srcDir("src/hooks/java")
        kotlin.srcDir("src/hooks/kotlin")

        compileClasspath += sourceSets["main"].output
    })

    create("example", Action {
        java.srcDir("src/example/java")
        kotlin.srcDir("src/example/kotlin")

        compileClasspath += sourceSets["main"].output
        runtimeClasspath += sourceSets["main"].output
    })

    create("agent", Action {
        kotlin.srcDir("src/agent/kotlin")

        compileClasspath += sourceSets["main"].output
    })

    create("testSupport", Action {
        kotlin.srcDir("src/testSupport/kotlin")

        compileClasspath += sourceSets["test"].output
    })
}

// Kensa's own markers exist to guard consumers, not core itself. Opting in module-wide keeps the
// intra-core call sites free of @OptIn noise while consumer modules still have to acknowledge them.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(
            listOf(
                "-opt-in=dev.kensa.KensaInternalApi",
                "-opt-in=dev.kensa.KensaExperimental",
            )
        )
    }
}

extensions.getByType(JavaPluginExtension::class.java).registerFeature("hooks") {
    usingSourceSet(sourceSets.getByName("hooks"))
}

extensions.getByType(JavaPluginExtension::class.java).registerFeature("agent") {
    usingSourceSet(sourceSets.getByName("agent"))
}

extensions.getByType(JavaPluginExtension::class.java).registerFeature("testSupport") {
    usingSourceSet(sourceSets.getByName("testSupport"))
    capability("dev.kensa", "core-test-support", "$version")
}

// Private configuration used solely to resolve the plantuml JAR for bundling into
// the shadow JAR. Kept separate from compileOnly so the shadow task has an explicit
// list of JARs to merge (rather than the full runtimeClasspath).
val plantUmlBundle: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isVisible = false
}

// plantuml's jar already bundles ELK, EMF, guava and friends; its POM would pull them again, one with an open guava range (#311).
val plantUmlExcludes: ExternalModuleDependency.() -> Unit = {
    listOf(
        "org.eclipse.elk", "org.eclipse.emf", "com.google.guava", "com.google.errorprone", "com.google.j2objc",
        "org.jspecify", "com.github.librepdf", "com.aayushatharva.brotli4j", "org.scilab.forge"
    ).forEach { exclude(group = it) }
}

dependencies {
    compileOnly(project(":antlr"))
    // Only for KensaThreadContextElement, which exists for the assertion bridges. They bring coroutines
    // themselves, so core does not force it on consumers that never poll.
    compileOnly(libs.kotlinCoroutines)
    implementation(libs.antlrRuntime)
    implementation(libs.kotlinReflect)
    implementation(libs.minimalJson)
    compileOnly(libs.plantuml, plantUmlExcludes)
    plantUmlBundle(libs.plantuml, plantUmlExcludes)
    "agentImplementation"(libs.byteBuddyCore)

    testImplementation(libs.kotlinCoroutines)
    testImplementation(platform(libs.junit6Bom))
    testImplementation(project(":antlr"))
    testImplementation(libs.junit6PlatformLauncher)
    testImplementation(libs.junit6JupiterApi)
    testImplementation(libs.junit6JupiterEngine)
    testImplementation(libs.junit6JupiterParams)

    testImplementation(platform(libs.kotestBom))
    testImplementation(libs.kotestAssertionsCoreJvm)
    testImplementation(libs.hamcrestCore)
    testImplementation(libs.mockitoKotlin)
    testImplementation(libs.plantuml, plantUmlExcludes)
    testImplementation(libs.kotlinCompilerEmbeddable)
    testImplementation(sourceSets["example"].output)

    "testSupportImplementation"(project(":core"))
}

afterEvaluate {
    val shadowJarTask = tasks.named<ShadowJar>("shadowJar")
    listOf("apiElements", "runtimeElements").forEach { config ->
        configurations.named(config) {
            outgoing.artifacts.clear()
            outgoing.artifact(shadowJarTask)
        }
    }
}

tasks {
    named("agentJar", Jar::class.java) {
        archiveBaseName.set(rootProject.name)
        manifest {
            attributes(
                mapOf(
                    "Premain-Class" to "dev.kensa.agent.KensaAgent",
                    "Agent-Class" to "dev.kensa.agent.KensaAgent",
                    "Boot-Class-Path" to "",
                    "Can-Redefine-Classes" to "true",
                    "Can-Retransform-Classes" to "true",
                    "Can-Set-Native-Method-Prefix" to "true",
                    "Implementation-Title" to "Kensa Agent",
                    "Implementation-Version" to rootProject.version
                )
            )
        }
    }

    named<ShadowJar>("shadowJar") {
        archiveClassifier.set("")
        manifest {
            attributes(mapOf("Implementation-Version" to rootProject.version))
        }
        relocate("net.sourceforge.plantuml", "dev.kensa.internal.plantuml")
        relocate("net.atmp", "dev.kensa.internal.atmp")
        relocate("com.plantuml", "dev.kensa.internal.com.plantuml")
        relocate("com.google", "dev.kensa.internal.com.google")
        relocate("org.eclipse", "dev.kensa.internal.org.eclipse")
        relocate("org.jspecify", "dev.kensa.internal.org.jspecify")
        dependsOn(":ui:viteEmbedBuild")
        from(project(":antlr").sourceSets["main"].output)
        from(project(":ui").layout.buildDirectory.dir("js").get()) {
            into("/")
        }
        configurations = listOf(plantUmlBundle)
        exclude(
            "org/scilab/**",
            "org/openpdf/**",
            "com/aayushatharva/**",
            "META-INF/INDEX.LIST",
            "META-INF/*.SF",
            "META-INF/*.DSA",
            "META-INF/*.RSA",

            "**/*jlatexmath*/**",
            "**/*scilab*/**",
            "**/zxing/**",

            "docs/**",
            "jcckit/**",
            "stdlib/**",
            "schema/**",
            "svg/**",
            "themes/**",
            "sprites/**",
            "org/stathissideris//**",

            "META-INF/maven/**",
            "META-INF/versions/**",
            "META-INF/proguard/**"
        )
        mergeServiceFiles()
    }

    val verifyShadowJarPackages by registering {
        val shadowJarTask = named<ShadowJar>("shadowJar")
        dependsOn(shadowJarTask)
        val jarFile = shadowJarTask.flatMap { it.archiveFile }
        doLast {
            // plantuml bundles smetana (a Graphviz port) in these roots; left unrelocated as it already was in 1.0.4.
            val allowed = listOf("dev/kensa/", "gen/", "h/", "smetana/", "UnicodeClasses.class")
            val offenders = mutableListOf<String>()
            ZipFile(jarFile.get().asFile).use { zip ->
                zip.entries().asSequence().map { it.name }
                    .filter { it.endsWith(".class") && allowed.none { root -> it.startsWith(root) } }
                    .forEach { offenders += it }
            }
            check(offenders.isEmpty()) {
                "kensa-core jar has unrelocated classes: ${offenders.map { it.substringBeforeLast('/') }.distinct().take(10)}"
            }
        }
    }
    named("check") { dependsOn(verifyShadowJarPackages) }

    jar { enabled = false }
}