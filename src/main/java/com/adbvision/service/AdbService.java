package com.adbvision.service;

import com.adbvision.model.Device;
import com.adbvision.util.AdbPathResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class AdbService {

    private static final Logger log = LoggerFactory.getLogger(AdbService.class);
    private static final int DEFAULT_PORT = 5555;
    private static final int COMMAND_TIMEOUT_SECONDS = 30;

    private Path adbPath;

    public AdbService() throws IOException {
        this.adbPath = AdbPathResolver.getAdbPath();
        startServer();
    }

    private void startServer() throws IOException {
        executeCommand("start-server");
        log.info("ADB server started");
    }

    public void stopServer() throws IOException {
        executeCommand("kill-server");
        log.info("ADB server stopped");
    }

    public boolean connect(String ipAddress) throws IOException {
        return connect(ipAddress, DEFAULT_PORT);
    }

    public boolean connect(String ipAddress, int port) throws IOException {
        String target = ipAddress + ":" + port;
        CommandResult result = executeCommand("connect", target);

        if (result.output.contains("connected") || result.output.contains("already connected")) {
            log.info("Connected to device: {}", target);
            return true;
        }

        log.warn("Failed to connect to {}: {}", target, result.output);
        return false;
    }

    public boolean disconnect(Device device) throws IOException {
        return disconnect(device.getConnectionString());
    }

    public boolean disconnect(String target) throws IOException {
        CommandResult result = executeCommand("disconnect", target);

        if (result.output.contains("disconnected") || result.exitCode == 0) {
            log.info("Disconnected from device: {}", target);
            return true;
        }

        log.warn("Failed to disconnect from {}: {}", target, result.output);
        return false;
    }

    public List<Device> listDevices() throws IOException {
        List<Device> devices = new ArrayList<>();
        CommandResult result = executeCommand("devices", "-l");

        String[] lines = result.output.split("\n");
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("List of devices")) {
                continue;
            }

            String[] parts = line.split("\\s+");
            if (parts.length >= 2) {
                String id = parts[0];
                String statusStr = parts[1];

                Device.Status status = parseStatus(statusStr);

                // Parse IP and port from device ID (format: ip:port)
                if (id.contains(":")) {
                    String[] ipPort = id.split(":");
                    String ip = ipPort[0];
                    int port = Integer.parseInt(ipPort[1]);
                    devices.add(new Device(id, ip, port, status));
                }
            }
        }

        log.debug("Found {} devices", devices.size());
        return devices;
    }

    private Device.Status parseStatus(String status) {
        return switch (status.toLowerCase()) {
            case "device" -> Device.Status.ONLINE;
            case "offline" -> Device.Status.OFFLINE;
            case "unauthorized" -> Device.Status.UNAUTHORIZED;
            default -> Device.Status.UNKNOWN;
        };
    }

    public CommandResult executeShellCommand(Device device, String... shellArgs) throws IOException {
        String[] args = new String[shellArgs.length + 3];
        args[0] = "-s";
        args[1] = device.getId();
        args[2] = "shell";
        System.arraycopy(shellArgs, 0, args, 3, shellArgs.length);
        return executeCommand(args);
    }

    public CommandResult executeDeviceCommand(Device device, String... cmdArgs) throws IOException {
        String[] args = new String[cmdArgs.length + 2];
        args[0] = "-s";
        args[1] = device.getId();
        System.arraycopy(cmdArgs, 0, args, 2, cmdArgs.length);
        return executeCommand(args);
    }

    public CommandResult executeCommand(String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(adbPath.toString());
        command.addAll(List.of(args));

        log.debug("Executing: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);

        Process process = pb.start();
        StringBuilder output = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
        }

        try {
            boolean finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("Command timed out after " + COMMAND_TIMEOUT_SECONDS + " seconds");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Command interrupted", e);
        }

        int exitCode = process.exitValue();
        String outputStr = output.toString().trim();

        log.debug("Command output (exit {}): {}", exitCode, outputStr);
        return new CommandResult(exitCode, outputStr);
    }

    public record CommandResult(int exitCode, String output) {
        public boolean isSuccess() {
            return exitCode == 0;
        }
    }
}
