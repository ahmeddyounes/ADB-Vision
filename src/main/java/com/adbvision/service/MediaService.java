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

        // Send interrupt to stop screenrecord
        adbService.executeShellCommand(recordingDevice, "pkill", "-INT", "screenrecord");

        // Wait a moment for the file to be finalized
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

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

        // Clean up device file
        adbService.executeShellCommand(recordingDevice, "rm", DEVICE_RECORDING_PATH);

        recording = false;
        recordingDevice = null;

        log.info("Recording saved to: {}", localPath);
        return localPath;
    }

    public boolean isRecording() {
        return recording;
    }

    public Device getRecordingDevice() {
        return recordingDevice;
    }
}
