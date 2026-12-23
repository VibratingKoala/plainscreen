import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures`
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kadb)
    implementation(libs.kadb.mdns)
    implementation(libs.conscrypt.uber)
    runtimeOnly(libs.slf4j.nop)
    testFixturesImplementation(project(":core"))
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform { if (!project.hasProperty("hardware")) excludeTags("hardware") }
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    systemProperty("plainscreen.tv", (project.findProperty("plainscreen.tv") ?: "").toString())
}
