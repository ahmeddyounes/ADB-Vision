package com.adbvision.model;

import java.util.Objects;

public class Device {

    public enum Status {
        ONLINE, OFFLINE, UNAUTHORIZED, UNKNOWN
    }

    private final String id;
    private final String ipAddress;
    private final int port;
    private String name;
    private Status status;

    public Device(String ipAddress, int port) {
        this.ipAddress = ipAddress;
        this.port = port;
        this.id = ipAddress + ":" + port;
        this.name = "STB-" + ipAddress.substring(ipAddress.lastIndexOf('.') + 1);
        this.status = Status.UNKNOWN;
    }

    public Device(String id, String ipAddress, int port, Status status) {
        this.id = id;
        this.ipAddress = ipAddress;
        this.port = port;
        this.name = "STB-" + ipAddress.substring(ipAddress.lastIndexOf('.') + 1);
        this.status = status;
    }

    public String getId() {
        return id;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public int getPort() {
        return port;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public boolean isConnected() {
        return status == Status.ONLINE;
    }

    public String getConnectionString() {
        return ipAddress + ":" + port;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Device device = (Device) o;
        return Objects.equals(id, device.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return name + " (" + ipAddress + ":" + port + ") - " + status;
    }
}
