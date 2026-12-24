import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kover)
    `maven-publish`
    `java-library`
}

group = "io.github.manamiproject"
version = project.findProperty("release.version") as String? ?: ""

val moduleName = "modb-core"
// "owner/repo" the packages are published to. GitHub Actions sets GITHUB_REPOSITORY itself; elsewhere set it as
// environment variable or Gradle property (-PGITHUB_REPOSITORY=owner/repo). Only needed for publishing.
val githubRepository = parameter("GITHUB_REPOSITORY")
val kotlinVersion = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4 // most recent stable kotlin version for language and std lib

repositories {
    mavenCentral()
}

dependencies {
    api(libs.kotlin.stdlib)
    api(libs.kotlinx.coroutines.core.jvm)

    implementation(libs.okhttp)
    implementation(libs.slf4j.api)
    implementation(libs.slf4j.jul.to.slf4j)
    implementation(libs.moshi)
    implementation(libs.jsonpathkt)
    implementation(libs.jsoup)
    implementation(libs.tomlj)
    implementation(libs.zstandard)

    testImplementation(libs.logback.classic)
    testImplementation(project(":test"))
}

kotlin {
    explicitApi()
    jvmToolchain(JavaVersion.VERSION_25.toString().toInt())
}

kover {
    reports {
        filters {
            excludes {
                annotatedBy("io.github.manamiproject.modb.core.coverage.KoverIgnore")
            }
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        apiVersion.set(kotlinVersion)
        languageVersion.set(kotlinVersion)
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    // zstd-jni loads a native library, which JDK 24+ only allows silently with this flag.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    reports.html.required.set(false)
    reports.junitXml.required.set(true)
    maxParallelForks = rootProject.extra["maxParallelForks"] as Int
    systemProperty("junit.jupiter.execution.parallel.enabled", "true")
    systemProperty("junit.jupiter.execution.parallel.mode.default", "concurrent")
}

val sourcesJar = tasks.register<Jar>("sourcesJar") {
    archiveClassifier.set("sources")
    from(sourceSets.main.get().allSource)
}

val javaDoc = tasks.register<Jar>("javaDoc") {
    archiveClassifier.set("javadoc")
    from(sourceSets.main.get().allSource)
}

publishing {
    repositories {
        maven {
            name = moduleName
            url = uri("https://maven.pkg.github.com/$githubRepository")
            credentials {
                username = parameter("GH_USERNAME", githubRepository.substringBefore('/'))
                password = parameter("GH_PACKAGES_RELEASE_TOKEN")
            }
        }
    }
    publications {
        create<MavenPublication>("maven") {
            groupId = project.group.toString()
            artifactId = moduleName
            version = project.version.toString()

            from(components["java"])
            artifact(sourcesJar.get())
            artifact(javaDoc.get())

            pom {
                packaging = "jar"
                name.set(moduleName)
                description.set("This lib is the base for every specific metadata provider module. It contains the API for downloaders and converters, defines the anime model and provides basic functionality.")
                url.set("https://github.com/$githubRepository")

                licenses {
                    license {
                        name.set("AGPL-V3")
                        url.set("https://www.gnu.org/licenses/agpl-3.0.txt")
                    }
                }

                scm {
                    connection.set("scm:git@github.com:$githubRepository.git")
                    developerConnection.set("scm:git:ssh://github.com:$githubRepository.git")
                    url.set("https://github.com/$githubRepository")
                }
            }
        }
    }
}

tasks.withType<PublishToMavenRepository>().configureEach {
    val repository = githubRepository
    doFirst {
        check(Regex("[^/\\s]+/[^/\\s]+").matches(repository)) {
            "Set GITHUB_REPOSITORY to the owner/repo to publish to, as environment variable or -PGITHUB_REPOSITORY=owner/repo (got \"$repository\")."
        }
    }
}

fun parameter(name: String, default: String = ""): String {
    val env = System.getenv(name) ?: ""
    if (env.isNotBlank()) {
        return env
    }

    val property = project.findProperty(name) as String? ?: ""
    if (property.isNotBlank()) {
        return property
    }

    return default
}