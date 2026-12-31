plugins { alias(libs.plugins.kotlin.jvm) }

kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    // O Android já traz o org.json; aqui ele serve para compilar e testar
    compileOnly(libs.org.json)
    testImplementation(libs.org.json)
    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }
