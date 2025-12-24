package com.adbvision.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

public class AdbPathResolver {

    private static final Logger log = LoggerFactory.getLogger(AdbPathResolver.class);
    private static Path extractedAdbPath;

    public static synchronized Path getAdbPath() throws IOException {
        if (extractedAdbPath != null && Files.exists(extractedAdbPath)) {
            return extractedAdbPath;
        }

        String os = System.getProperty("os.name").toLowerCase();
        String resourcePath;
        String adbFileName;

        if (os.contains("mac") || os.contains("darwin")) {
            resourcePath = "/adb/mac/adb";
            adbFileName = "adb";
        } else if (os.contains("win")) {
            resourcePath = "/adb/windows/adb.exe";
            adbFileName = "adb.exe";
        } else {
            resourcePath = "/adb/linux/adb";
            adbFileName = "adb";
        }

        // Try bundled ADB first
        try (InputStream is = AdbPathResolver.class.getResourceAsStream(resourcePath)) {
            if (is != null) {
                Path tempDir = Files.createTempDirectory("adb-vision");
                extractedAdbPath = tempDir.resolve(adbFileName);
                Files.copy(is, extractedAdbPath, StandardCopyOption.REPLACE_EXISTING);

                // Make executable on Unix systems
                if (!os.contains("win")) {
                    Files.setPosixFilePermissions(extractedAdbPath, Set.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE
                    ));
                }

                log.info("Extracted bundled ADB to: {}", extractedAdbPath);
                return extractedAdbPath;
            }
        }

        // Fallback to system ADB
        log.warn("Bundled ADB not found, falling back to system PATH");
        return findSystemAdb();
    }

    private static Path findSystemAdb() throws IOException {
        String os = System.getProperty("os.name").toLowerCase();
        String adbName = os.contains("win") ? "adb.exe" : "adb";

        // Check common locations
        String[] commonPaths = os.contains("win") ? new String[]{
                System.getenv("LOCALAPPDATA") + "\\Android\\Sdk\\platform-tools\\adb.exe",
                System.getenv("USERPROFILE") + "\\AppData\\Local\\Android\\Sdk\\platform-tools\\adb.exe",
                "C:\\Android\\sdk\\platform-tools\\adb.exe"
        } : new String[]{
                System.getProperty("user.home") + "/Library/Android/sdk/platform-tools/adb",
                System.getProperty("user.home") + "/Android/Sdk/platform-tools/adb",
                "/usr/local/bin/adb",
                "/usr/bin/adb"
        };

        for (String pathStr : commonPaths) {
            Path path = Path.of(pathStr);
            if (Files.exists(path) && Files.isExecutable(path)) {
                log.info("Found system ADB at: {}", path);
                return path;
            }
        }

        // Try PATH
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String separator = os.contains("win") ? ";" : ":";
            for (String dir : pathEnv.split(separator)) {
                Path path = Path.of(dir, adbName);
                if (Files.exists(path) && Files.isExecutable(path)) {
                    log.info("Found ADB in PATH: {}", path);
                    return path;
                }
            }
        }

        throw new IOException("ADB not found. Please install Android SDK platform-tools or bundle ADB with the application.");
    }

    public static void cleanup() {
        if (extractedAdbPath != null) {
            try {
                Path parent = extractedAdbPath.getParent();
                Files.deleteIfExists(extractedAdbPath);
                if (parent != null) {
                    Files.deleteIfExists(parent);
                }
            } catch (IOException e) {
                log.warn("Failed to cleanup extracted ADB: {}", e.getMessage());
            }
        }
    }
}
