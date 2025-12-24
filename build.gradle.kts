import org.gradle.internal.os.OperatingSystem

plugins {
    java
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
    id("com.gradleup.shadow") version "9.0.0-beta4"
}

group = "com.adbvision"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

repositories {
    mavenCentral()
}

javafx {
    version = "21.0.2"
    modules = listOf("javafx.controls", "javafx.fxml")
}

val javafxVersion = "21.0.2"
val javafxModules = listOf("javafx-controls", "javafx-fxml", "javafx-graphics", "javafx-base")
val javafxPlatforms = listOf("win", "mac", "mac-aarch64", "linux")

dependencies {
    // Logging
    implementation("org.slf4j:slf4j-api:2.0.9")
    implementation("ch.qos.logback:logback-classic:1.4.14")

    // JavaFX platform-specific natives for universal JAR
    javafxPlatforms.forEach { platform ->
        javafxModules.forEach { module ->
            implementation("org.openjfx:$module:$javafxVersion:$platform")
        }
    }
}

application {
    mainClass.set("com.adbvision.Launcher")
}

tasks.jar {
    manifest {
        attributes["Main-Class"] = "com.adbvision.Launcher"
    }
}

tasks.shadowJar {
    archiveBaseName.set("ADB-Vision")
    archiveClassifier.set("")
    archiveVersion.set(project.version.toString())

    manifest {
        attributes["Main-Class"] = "com.adbvision.Launcher"
    }

    // Merge service files
    mergeServiceFiles()
}

// Universal JAR that runs on any platform with Java 17+
tasks.register<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("universalJar") {
    archiveBaseName.set("ADB-Vision")
    archiveClassifier.set("universal")
    archiveVersion.set(project.version.toString())

    from(sourceSets.main.get().output)
    configurations = listOf(project.configurations.runtimeClasspath.get())

    manifest {
        attributes(
            "Main-Class" to "com.adbvision.Launcher",
            "Multi-Release" to "true"
        )
    }

    mergeServiceFiles()

    doLast {
        println("")
        println("=".repeat(60))
        println("Universal JAR created: ${archiveFile.get().asFile.name}")
        println("Size: ${archiveFile.get().asFile.length() / 1024 / 1024} MB")
        println("")
        println("Run with: java -jar ${archiveFile.get().asFile.name}")
        println("Requires: Java 17 or later")
        println("=".repeat(60))
    }
}

tasks.register("universal") {
    dependsOn("universalJar")
    group = "distribution"
    description = "Creates a universal JAR that runs on Windows, Mac, and Linux with Java 17+"
}

// Custom jpackage task
tasks.register<Exec>("jpackage") {
    dependsOn("shadowJar")

    val os = OperatingSystem.current()
    val jarFile = layout.buildDirectory.file("libs/ADB-Vision-${project.version}.jar").get().asFile
    val outputDir = layout.buildDirectory.dir("package").get().asFile
    val inputDir = layout.buildDirectory.dir("libs").get().asFile
    val iconsDir = file("src/main/resources/icons")

    doFirst {
        outputDir.mkdirs()
    }

    val args = mutableListOf(
        "jpackage",
        "--type", when {
            os.isWindows -> "app-image"
            os.isMacOsX -> "app-image"
            else -> "app-image"
        },
        "--input", inputDir.absolutePath,
        "--dest", outputDir.absolutePath,
        "--name", "ADB-Vision",
        "--main-jar", "ADB-Vision-${project.version}.jar",
        "--main-class", "com.adbvision.Launcher",
        "--app-version", project.version.toString(),
        "--vendor", "ADB Vision",
        "--java-options", "-Xmx512m"
    )

    // Add platform-specific icon if exists
    when {
        os.isWindows -> {
            val icoFile = file("${iconsDir}/icon.ico")
            if (icoFile.exists()) {
                args.addAll(listOf("--icon", icoFile.absolutePath))
            }
        }
        os.isMacOsX -> {
            val icnsFile = file("${iconsDir}/icon.icns")
            if (icnsFile.exists()) {
                args.addAll(listOf("--icon", icnsFile.absolutePath))
            }
        }
        else -> {
            val pngFile = file("${iconsDir}/icon.png")
            if (pngFile.exists()) {
                args.addAll(listOf("--icon", pngFile.absolutePath))
            }
        }
    }

    commandLine(args)
}

// Create installer (DMG on Mac, MSI on Windows)
tasks.register<Exec>("jpackageInstaller") {
    dependsOn("shadowJar")

    val os = OperatingSystem.current()
    val jarFile = layout.buildDirectory.file("libs/ADB-Vision-${project.version}.jar").get().asFile
    val outputDir = layout.buildDirectory.dir("installer").get().asFile
    val inputDir = layout.buildDirectory.dir("libs").get().asFile
    val iconsDir = file("src/main/resources/icons")

    doFirst {
        outputDir.mkdirs()
    }

    val args = mutableListOf(
        "jpackage",
        "--type", when {
            os.isWindows -> "msi"
            os.isMacOsX -> "dmg"
            else -> "deb"
        },
        "--input", inputDir.absolutePath,
        "--dest", outputDir.absolutePath,
        "--name", "ADB-Vision",
        "--main-jar", "ADB-Vision-${project.version}.jar",
        "--main-class", "com.adbvision.Launcher",
        "--app-version", project.version.toString(),
        "--vendor", "ADB Vision",
        "--java-options", "-Xmx512m"
    )

    // Add platform-specific options
    when {
        os.isWindows -> {
            args.addAll(listOf(
                "--win-dir-chooser",
                "--win-menu",
                "--win-shortcut"
            ))
            val icoFile = file("${iconsDir}/icon.ico")
            if (icoFile.exists()) {
                args.addAll(listOf("--icon", icoFile.absolutePath))
            }
        }
        os.isMacOsX -> {
            args.addAll(listOf(
                "--mac-package-name", "ADB Vision"
            ))
            val icnsFile = file("${iconsDir}/icon.icns")
            if (icnsFile.exists()) {
                args.addAll(listOf("--icon", icnsFile.absolutePath))
            }
        }
        else -> {
            args.addAll(listOf(
                "--linux-shortcut",
                "--linux-menu-group", "Utility"
            ))
            val pngFile = file("${iconsDir}/icon.png")
            if (pngFile.exists()) {
                args.addAll(listOf("--icon", pngFile.absolutePath))
            }
        }
    }

    commandLine(args)
}

tasks.register("package") {
    dependsOn("jpackage")
    group = "distribution"
    description = "Creates a standalone application package for the current platform"
}

tasks.register("installer") {
    dependsOn("jpackageInstaller")
    group = "distribution"
    description = "Creates an installer (DMG/MSI/DEB) for the current platform"
}
