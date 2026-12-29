plugins {
    java
}

version = "1.0.0"

java {
    toolchain.languageVersion = JavaLanguageVersion.of(17)
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    // Only needed by LicensedPlugin. Remove it, and that class, if your program is not a plugin.
    compileOnly("io.papermc.paper:paper-api:1.20.4-R0.1-SNAPSHOT")
}

tasks.jar {
    manifest.attributes("Main-Class" to "example.Main")
    // One jar with everything inside, so there is a single file to hash and protect.
    from(configurations.runtimeClasspath.map { files -> files.map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/versions/**", "META-INF/maven/**", "META-INF/proguard/**", "module-info.class")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-g:none") // no variable names or line numbers in the program you ship
}

tasks.processResources {
    filesMatching("plugin.yml") { expand("version" to version) }
}
