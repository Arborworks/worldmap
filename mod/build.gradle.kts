// Arbor worldmap mod. Run Gradle on a JDK 25 (JAVA_HOME); the mod itself targets Java 21 like every Arbor mod.
//
// The mod compiles against the Arbor API jar only (it is not bundled; Arbor provides it at run time). Point the
// build at it with either
//   -ParborApi=/path/to/api-0.7.0-SNAPSHOT.jar          (a jar), or
//   -ParborDir=/path/to/arbor                           (a checkout; its api/build/libs jar is used)
// and with neither it looks for a sibling checkout at ../arbor. Build the jar in the checkout with `./gradlew :api:jar`.
plugins { java }

val arborApi: Provider<File> = providers.provider {
    val explicit = providers.gradleProperty("arborApi").orNull
    if (explicit != null) {
        file(explicit).also { require(it.isFile) { "arborApi=$explicit is not a file" } }
    } else {
        val dir = file(providers.gradleProperty("arborDir").orElse("../arbor").get())
        val libs = File(dir, "api/build/libs")
        libs.listFiles { f -> f.name.startsWith("api-") && f.name.endsWith(".jar") }?.maxByOrNull { it.name }
            ?: throw GradleException(
                "Arbor API jar not found in $libs. Build it with `./gradlew :api:jar` in an Arbor checkout (0.7.0 or later), " +
                    "then pass -ParborDir=<checkout> or -ParborApi=<jar>.")
    }
}

java {
    sourceSets {
        main {
            java.setSrcDirs(listOf("src"))
            resources.setSrcDirs(listOf("resources"))
        }
        test {
            java.setSrcDirs(listOf("test"))
            resources.setSrcDirs(emptyList<String>())
        }
    }
}

dependencies {
    compileOnly(files(arborApi))
    testImplementation(files(arborApi))
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.jar {
    archiveFileName.set("arbor-worldmap.jar")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.test { enabled = false }
tasks.check { dependsOn(tasks.jar) }

// The plain-main checks under test/ (no game): run as part of `check`.
val unitChecks = listOf("dev.danielstephenson.arbor.worldmap.WorldmapModTest", "dev.danielstephenson.arbor.worldmap.WorldmapServerTest")
val unitTasks = unitChecks.map { cls ->
    tasks.register<JavaExec>("run" + cls.substringAfterLast('.')) {
        classpath = sourceSets.test.get().runtimeClasspath
        mainClass.set(cls)
    }
}
tasks.check { dependsOn(unitTasks) }
