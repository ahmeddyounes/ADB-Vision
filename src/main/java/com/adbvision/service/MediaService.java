package com.adbvision.service;

import com.adbvision.model.Device;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class MediaService {

    private static final Logger log = LoggerFactory.getLogger(MediaService.class);
    private static final String DEVICE_SCREENSHOT_PATH = "/sdcard/adb_screenshot.png";
    private static final String DEVICE_RECORDING_PATH = "/sdcard/adb_recording.mp4";
    private static final DateTimeFormatter FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final AdbService adbService;
    private Path saveDirectory;
    private volatile boolean recording = false;
    private Device recordingDevice;

    public MediaService(AdbService adbService) {
        this.adbService = adbService;
        this.saveDirectory = Path.of(System.getProperty("user.home"), "Desktop");
    }

    public void setSaveDirectory(Path directory) {
        this.saveDirectory = directory;
    }

    public Path getSaveDirectory() {
        return saveDirectory;
    }

    public Path takeScreenshot(Device device) throws IOException {
        if (!device.isConnected()) {
            throw new IOException("Device is not connected");
        }

        log.info("Taking screenshot from {}", device.getName());

        // Capture screenshot on device
        AdbService.CommandResult captureResult = adbService.executeShellCommand(
                device, "screencap", "-p", DEVICE_SCREENSHOT_PATH);

        if (!captureResult.isSuccess()) {
            throw new IOException("Failed to capture screenshot: " + captureResult.output());
        }

        // Generate local filename with timestamp
        String filename = "screenshot_" + LocalDateTime.now().format(FILE_TIMESTAMP) + ".png";
        Path localPath = saveDirectory.resolve(filename);

        // Ensure directory exists
        Files.createDirectories(saveDirectory);

        // Pull file from device
        AdbService.CommandResult pullResult = adbService.executeDeviceCommand(
                device, "pull", DEVICE_SCREENSHOT_PATH, localPath.toString());

        if (!pullResult.isSuccess()) {
            throw new IOException("Failed to pull screenshot: " + pullResult.output());
        }

        // Clean up device file
        adbService.executeShellCommand(device, "rm", DEVICE_SCREENSHOT_PATH);

        log.info("Screenshot saved to: {}", localPath);
        return localPath;
    }

    public void startRecording(Device device) throws IOException {
        startRecording(device, 180); // Default 3 minutes max
    }

    public void startRecording(Device device, int maxDurationSeconds) throws IOException {
        if (!device.isConnected()) {
            throw new IOException("Device is not connected");
        }

        if (recording) {
            throw new IOException("Recording already in progress");
        }

        log.info("Starting recording on {}", device.getName());

        recording = true;
        recordingDevice = device;

        // Start recording in background thread
        new Thread(() -> {
            try {
                // screenrecord has a max duration, we pass it via --time-limit
                adbService.executeShellCommand(device,
                        "screenrecord",
                        "--time-limit", String.valueOf(maxDurationSeconds),
                        DEVICE_RECORDING_PATH);
            } catch (IOException e) {
                log.error("Recording error", e);
            }
        }).start();
    }

    public Path stopRecording() throws IOException {
        if (!recording || recordingDevice == null) {
            throw new IOException("No recording in progress");
        }

        log.info("Stopping recording on {}", recordingDevice.getName());

        try {
            // Get the PID of screenrecord process
            String pid = getProcessPid(recordingDevice, "screenrecord");

            if (pid != null && !pid.isEmpty()) {
                log.info("Found screenrecord process with PID: {}", pid);

                // Send SIGINT (2) to gracefully stop screenrecord - this allows it to finalize the MP4
                adbService.executeShellCommand(recordingDevice, "kill", "-2", pid);

                // Wait for process to terminate (max 10 seconds for proper MP4 finalization)
                boolean processTerminated = waitForProcessTermination(recordingDevice, 10000);

                if (!processTerminated) {
                    log.warn("screenrecord process did not terminate gracefully, forcing kill");
                    adbService.executeShellCommand(recordingDevice, "kill", "-9", pid);
                    Thread.sleep(1000);
                }
            } else {
                log.warn("Could not find screenrecord PID, trying pkill fallback");
                adbService.executeShellCommand(recordingDevice, "pkill", "-INT", "screenrecord");
                Thread.sleep(3000);
            }

            // Additional wait for MP4 moov atom to be written and filesystem to sync
            log.info("Waiting for MP4 finalization...");
            Thread.sleep(2000);

            // Flush filesystem caches to ensure file is fully written
            adbService.executeShellCommand(recordingDevice, "sync");

            // Another small delay after sync
            Thread.sleep(500);

            // Verify file exists and has content
            long fileSize = getDeviceFileSize(recordingDevice, DEVICE_RECORDING_PATH);
            if (fileSize <= 0) {
                recording = false;
                recordingDevice = null;
                throw new IOException("Recording file is empty or does not exist on device");
            }
            log.info("Recording file size on device: {} bytes", fileSize);

            // Wait for file size to stabilize (ensure writing is complete)
            long previousSize = 0;
            int stabilityChecks = 0;
            while (stabilityChecks < 3) {
                Thread.sleep(500);
                long currentSize = getDeviceFileSize(recordingDevice, DEVICE_RECORDING_PATH);
                if (currentSize == previousSize && currentSize == fileSize) {
                    stabilityChecks++;
                } else {
                    stabilityChecks = 0;
                    fileSize = currentSize;
                }
                previousSize = currentSize;
            }
                log.info("File size stabilized at: {} bytes", fileSize);

            // Generate local filename with timestamp
            String filename = "recording_" + LocalDateTime.now().format(FILE_TIMESTAMP) + ".mp4";
            Path localPath = saveDirectory.resolve(filename);

            // Ensure directory exists
            Files.createDirectories(saveDirectory);

            // Pull file from device
            AdbService.CommandResult pullResult = adbService.executeDeviceCommand(
                    recordingDevice, "pull", DEVICE_RECORDING_PATH, localPath.toString());

            if (!pullResult.isSuccess()) {
                recording = false;
                recordingDevice = null;
                throw new IOException("Failed to pull recording: " + pullResult.output());
            }

            // Verify local file has content and matches device file size
            long localFileSize = Files.size(localPath);
            if (localFileSize <= 0) {
                recording = false;
                recordingDevice = null;
                throw new IOException("Pulled recording file is empty");
            }

            if (localFileSize != fileSize) {
                log.warn("File size mismatch! Device: {} bytes, Local: {} bytes", fileSize, localFileSize);
            }

            // Verify MP4 file has valid structure (check for moov atom)
            if (!isValidMp4(localPath)) {
                log.error("MP4 file appears to be corrupted (missing moov atom)");
                // Don't delete - user might want to try to recover it
            }

            log.info("Recording pulled successfully: {} bytes", localFileSize);

            // Clean up device file
            adbService.executeShellCommand(recordingDevice, "rm", DEVICE_RECORDING_PATH);

            recording = false;
            recordingDevice = null;

            log.info("Recording saved to: {}", localPath);
            return localPath;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            recording = false;
            recordingDevice = null;
            throw new IOException("Recording stop was interrupted", e);
        }
    }

    /**
     * Gets the PID of a process on the device.
     * @return PID as string, or null if not found
     */
    private String getProcessPid(Device device, String processName) {
        try {
            // Try pidof first (more reliable)
            AdbService.CommandResult result = adbService.executeShellCommand(
                    device, "pidof", processName);
            if (result.isSuccess() && !result.output().trim().isEmpty()) {
                return result.output().trim().split("\\s+")[0]; // Return first PID if multiple
            }

            // Fallback to ps | grep
            result = adbService.executeShellCommand(
                    device, "sh", "-c", "ps | grep " + processName + " | grep -v grep | awk '{print $2}'");
            if (result.isSuccess() && !result.output().trim().isEmpty()) {
                return result.output().trim().split("\\n")[0];
            }
        } catch (IOException e) {
            log.warn("Could not get PID for {}: {}", processName, e.getMessage());
        }
        return null;
    }

    /**
     * Waits for screenrecord process to terminate.
     * @return true if process terminated, false if timeout reached
     */
    private boolean waitForProcessTermination(Device device, int timeoutMs) {
        int elapsed = 0;
        int pollInterval = 300;

        while (elapsed < timeoutMs) {
            try {
                String pid = getProcessPid(device, "screenrecord");
                if (pid == null || pid.isEmpty()) {
                    log.info("screenrecord process terminated after {}ms", elapsed);
                    return true;
                }
                Thread.sleep(pollInterval);
                elapsed += pollInterval;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        log.warn("Timeout waiting for screenrecord to terminate after {}ms", timeoutMs);
        return false;
    }

    /**
     * Gets the size of a file on the device.
     * @return file size in bytes, or -1 if file doesn't exist
     */
    private long getDeviceFileSize(Device device, String path) {
        try {
            // Try stat with -c first (GNU coreutils style)
            AdbService.CommandResult result = adbService.executeShellCommand(
                    device, "stat", "-c", "%s", path);
            if (result.isSuccess()) {
                String output = result.output().trim();
                return Long.parseLong(output);
            }

            // Fallback to ls -l parsing
            result = adbService.executeShellCommand(
                    device, "ls", "-l", path);
            if (result.isSuccess()) {
                String[] parts = result.output().trim().split("\\s+");
                if (parts.length >= 5) {
                    return Long.parseLong(parts[4]);
                }
            }
        } catch (IOException | NumberFormatException e) {
            log.warn("Could not get file size for {}: {}", path, e.getMessage());
        }
        return -1;
    }

    /**
     * Validates that an MP4 file has a valid structure by checking for the moov atom.
     * The moov atom contains metadata required for playback.
     * @return true if valid, false if corrupted
     */
    private boolean isValidMp4(Path file) {
        try {
            byte[] buffer = new byte[8];
            long fileSize = Files.size(file);

            try (var raf = new java.io.RandomAccessFile(file.toFile(), "r")) {
                long position = 0;
                boolean foundMoov = false;
                boolean foundMdat = false;

                while (position < fileSize - 8) {
                    raf.seek(position);
                    raf.readFully(buffer);

                    // Read atom size (big-endian)
                    long atomSize = ((buffer[0] & 0xFFL) << 24) |
                                   ((buffer[1] & 0xFFL) << 16) |
                                   ((buffer[2] & 0xFFL) << 8) |
                                   (buffer[3] & 0xFFL);

                    // Read atom type
                    String atomType = new String(buffer, 4, 4);

                    if ("moov".equals(atomType)) {
                        foundMoov = true;
                        log.debug("Found moov atom at position {}, size {}", position, atomSize);
                    } else if ("mdat".equals(atomType)) {
                        foundMdat = true;
                        log.debug("Found mdat atom at position {}, size {}", position, atomSize);
                    }

                    if (atomSize < 8) {
                        log.warn("Invalid atom size {} at position {}", atomSize, position);
                        break;
                    }

                    position += atomSize;
                }

                if (!foundMoov) {
                    log.error("MP4 file is missing moov atom - file is not playable!");
                    return false;
                }

                if (!foundMdat) {
                    log.warn("MP4 file is missing mdat atom - may have no video data");
                }

                log.info("MP4 validation: moov={}, mdat={}", foundMoov, foundMdat);
                return foundMoov;
            }
        } catch (IOException e) {
            log.error("Error validating MP4 file: {}", e.getMessage());
            return false;
        }
    }

    public boolean isRecording() {
        return recording;
    }

    public Device getRecordingDevice() {
        return recordingDevice;
    }
}
