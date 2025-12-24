package com.adbvision.service;

import com.adbvision.model.Device;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class DeviceDiscovery {

    private static final Logger log = LoggerFactory.getLogger(DeviceDiscovery.class);
    private static final int ADB_PORT = 5555;
    private static final int SOCKET_TIMEOUT_MS = 200;
    private static final int SCAN_THREADS = 50;

    private final AdbService adbService;
    private volatile boolean scanning = false;

    public DeviceDiscovery(AdbService adbService) {
        this.adbService = adbService;
    }

    public interface ScanCallback {
        void onDeviceFound(Device device);
        void onProgress(int scanned, int total);
        void onComplete(List<Device> devices);
        void onError(String message);
    }

    public void scanNetwork(ScanCallback callback) {
        if (scanning) {
            callback.onError("Scan already in progress");
            return;
        }

        scanning = true;

        new Thread(() -> {
            try {
                String subnet = detectSubnet();
                if (subnet == null) {
                    callback.onError("Could not detect network subnet");
                    scanning = false;
                    return;
                }

                log.info("Scanning subnet: {}", subnet);
                List<Device> foundDevices = scanSubnet(subnet, callback);
                callback.onComplete(foundDevices);

            } catch (Exception e) {
                log.error("Scan failed", e);
                callback.onError("Scan failed: " + e.getMessage());
            } finally {
                scanning = false;
            }
        }).start();
    }

    public void stopScan() {
        scanning = false;
    }

    public boolean isScanning() {
        return scanning;
    }

    private String detectSubnet() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (ni.isLoopback() || !ni.isUp()) {
                    continue;
                }

                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    String hostAddress = addr.getHostAddress();
                    // Only IPv4 addresses
                    if (hostAddress.contains(".") && !hostAddress.startsWith("127.")) {
                        // Return subnet prefix (e.g., "192.168.1")
                        int lastDot = hostAddress.lastIndexOf('.');
                        return hostAddress.substring(0, lastDot);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to detect subnet", e);
        }
        return null;
    }

    private List<Device> scanSubnet(String subnetPrefix, ScanCallback callback) {
        List<Device> foundDevices = new CopyOnWriteArrayList<>();
        AtomicInteger scanned = new AtomicInteger(0);
        int total = 254;

        ExecutorService executor = Executors.newFixedThreadPool(SCAN_THREADS);

        for (int i = 1; i <= 254 && scanning; i++) {
            final String ip = subnetPrefix + "." + i;

            executor.submit(() -> {
                if (!scanning) return;

                if (isPortOpen(ip, ADB_PORT)) {
                    log.info("Found device at: {}", ip);
                    Device device = new Device(ip, ADB_PORT);

                    // Try to connect and verify
                    try {
                        if (adbService.connect(ip, ADB_PORT)) {
                            device.setStatus(Device.Status.ONLINE);
                        }
                    } catch (IOException e) {
                        device.setStatus(Device.Status.UNKNOWN);
                    }

                    foundDevices.add(device);
                    callback.onDeviceFound(device);
                }

                int current = scanned.incrementAndGet();
                callback.onProgress(current, total);
            });
        }

        executor.shutdown();
        try {
            executor.awaitTermination(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }

        return new ArrayList<>(foundDevices);
    }

    private boolean isPortOpen(String ip, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ip, port), SOCKET_TIMEOUT_MS);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public Device connectManually(String ipAddress) throws IOException {
        return connectManually(ipAddress, ADB_PORT);
    }

    public Device connectManually(String ipAddress, int port) throws IOException {
        log.info("Attempting manual connection to {}:{}", ipAddress, port);

        Device device = new Device(ipAddress, port);

        if (adbService.connect(ipAddress, port)) {
            device.setStatus(Device.Status.ONLINE);
            log.info("Successfully connected to {}", device.getConnectionString());
        } else {
            device.setStatus(Device.Status.OFFLINE);
            throw new IOException("Failed to connect to " + device.getConnectionString());
        }

        return device;
    }
}
