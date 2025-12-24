package com.adbvision.controller;

import com.adbvision.model.Device;
import com.adbvision.service.AdbService;
import com.adbvision.service.DeviceDiscovery;
import com.adbvision.service.MediaService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public class MainController {

    private static final Logger log = LoggerFactory.getLogger(MainController.class);

    @FXML private ListView<Device> deviceList;
    @FXML private Button scanButton;
    @FXML private Button connectButton;
    @FXML private Button disconnectButton;
    @FXML private Button screenshotButton;
    @FXML private Button recordButton;
    @FXML private TextField savePathField;
    @FXML private ProgressBar scanProgress;
    @FXML private Label connectionStatus;
    @FXML private Label statusLabel;
    @FXML private Label lastActionLabel;

    private AdbService adbService;
    private DeviceDiscovery deviceDiscovery;
    private MediaService mediaService;
    private ObservableList<Device> devices;

    @FXML
    public void initialize() {
        devices = FXCollections.observableArrayList();
        deviceList.setItems(devices);

        // Custom cell factory for device display
        deviceList.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(Device device, boolean empty) {
                super.updateItem(device, empty);
                if (empty || device == null) {
                    setText(null);
                } else {
                    setText(device.getName() + "\n" + device.getIpAddress() + ":" + device.getPort() +
                            " [" + device.getStatus() + "]");
                }
            }
        });

        // Selection listener
        deviceList.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            updateButtonStates();
        });

        // Initialize services
        try {
            adbService = new AdbService();
            deviceDiscovery = new DeviceDiscovery(adbService);
            mediaService = new MediaService(adbService);

            savePathField.setText(mediaService.getSaveDirectory().toString());
            setStatus("ADB service initialized");

        } catch (IOException e) {
            log.error("Failed to initialize ADB service", e);
            showError("Initialization Error", "Failed to initialize ADB: " + e.getMessage());
            setStatus("ADB initialization failed");
        }

        // Refresh connected devices on startup
        refreshDevices();
    }

    private void updateButtonStates() {
        Device selected = deviceList.getSelectionModel().getSelectedItem();
        boolean hasSelection = selected != null;
        boolean isConnected = hasSelection && selected.isConnected();

        connectButton.setDisable(!hasSelection || isConnected);
        disconnectButton.setDisable(!hasSelection || !isConnected);
        screenshotButton.setDisable(!isConnected);
        recordButton.setDisable(!isConnected && !mediaService.isRecording());

        if (isConnected) {
            connectionStatus.setText("Connected: " + selected.getName());
            connectionStatus.setStyle("-fx-text-fill: #4ec9b0;");
        } else {
            connectionStatus.setText("Disconnected");
            connectionStatus.setStyle("-fx-text-fill: #888888;");
        }
    }

    @FXML
    private void onScanNetwork() {
        if (deviceDiscovery.isScanning()) {
            deviceDiscovery.stopScan();
            scanButton.setText("Scan Network");
            scanProgress.setVisible(false);
            return;
        }

        devices.clear();
        scanButton.setText("Stop Scan");
        scanProgress.setVisible(true);
        scanProgress.setProgress(0);
        setStatus("Scanning network...");

        deviceDiscovery.scanNetwork(new DeviceDiscovery.ScanCallback() {
            @Override
            public void onDeviceFound(Device device) {
                Platform.runLater(() -> {
                    if (!devices.contains(device)) {
                        devices.add(device);
                    }
                });
            }

            @Override
            public void onProgress(int scanned, int total) {
                Platform.runLater(() -> {
                    scanProgress.setProgress((double) scanned / total);
                });
            }

            @Override
            public void onComplete(List<Device> foundDevices) {
                Platform.runLater(() -> {
                    scanButton.setText("Scan Network");
                    scanProgress.setVisible(false);
                    setStatus("Scan complete. Found " + foundDevices.size() + " device(s)");
                    updateButtonStates();
                });
            }

            @Override
            public void onError(String message) {
                Platform.runLater(() -> {
                    scanButton.setText("Scan Network");
                    scanProgress.setVisible(false);
                    setStatus("Scan error: " + message);
                    showError("Scan Error", message);
                });
            }
        });
    }

    @FXML
    private void onAddManual() {
        TextInputDialog dialog = new TextInputDialog("192.168.1.100");
        dialog.setTitle("Add Device Manually");
        dialog.setHeaderText("Enter device IP address");
        dialog.setContentText("IP Address:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(ip -> {
            try {
                setStatus("Connecting to " + ip + "...");
                Device device = deviceDiscovery.connectManually(ip);
                if (!devices.contains(device)) {
                    devices.add(device);
                }
                deviceList.getSelectionModel().select(device);
                setStatus("Connected to " + device.getName());
                setLastAction("Manual connection to " + ip + " successful");
                updateButtonStates();
            } catch (IOException e) {
                log.error("Failed to connect to {}", ip, e);
                showError("Connection Error", "Failed to connect to " + ip + ": " + e.getMessage());
                setStatus("Connection failed");
            }
        });
    }

    @FXML
    private void onConnect() {
        Device selected = deviceList.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        try {
            setStatus("Connecting to " + selected.getName() + "...");
            if (adbService.connect(selected.getIpAddress(), selected.getPort())) {
                selected.setStatus(Device.Status.ONLINE);
                deviceList.refresh();
                setStatus("Connected to " + selected.getName());
                setLastAction("Connected to " + selected.getConnectionString());
            } else {
                showError("Connection Error", "Failed to connect to device");
                setStatus("Connection failed");
            }
        } catch (IOException e) {
            log.error("Connection failed", e);
            showError("Connection Error", e.getMessage());
            setStatus("Connection failed");
        }
        updateButtonStates();
    }

    @FXML
    private void onDisconnect() {
        Device selected = deviceList.getSelectionModel().getSelectedItem();
        if (selected == null) return;

        try {
            if (adbService.disconnect(selected)) {
                selected.setStatus(Device.Status.OFFLINE);
                deviceList.refresh();
                setStatus("Disconnected from " + selected.getName());
                setLastAction("Disconnected from " + selected.getConnectionString());
            }
        } catch (IOException e) {
            log.error("Disconnect failed", e);
            showError("Disconnect Error", e.getMessage());
        }
        updateButtonStates();
    }

    @FXML
    private void onScreenshot() {
        Device selected = deviceList.getSelectionModel().getSelectedItem();
        if (selected == null || !selected.isConnected()) return;

        screenshotButton.setDisable(true);
        setStatus("Taking screenshot...");

        new Thread(() -> {
            try {
                Path savedPath = mediaService.takeScreenshot(selected);
                Platform.runLater(() -> {
                    setStatus("Screenshot saved");
                    setLastAction("Screenshot saved to: " + savedPath.getFileName());
                    screenshotButton.setDisable(false);
                });
            } catch (IOException e) {
                log.error("Screenshot failed", e);
                Platform.runLater(() -> {
                    showError("Screenshot Error", e.getMessage());
                    setStatus("Screenshot failed");
                    screenshotButton.setDisable(false);
                });
            }
        }).start();
    }

    @FXML
    private void onToggleRecording() {
        Device selected = deviceList.getSelectionModel().getSelectedItem();

        if (mediaService.isRecording()) {
            // Stop recording
            recordButton.setDisable(true);
            setStatus("Stopping recording...");

            new Thread(() -> {
                try {
                    Path savedPath = mediaService.stopRecording();
                    Platform.runLater(() -> {
                        recordButton.setText("Start Recording");
                        recordButton.setStyle("");
                        setStatus("Recording saved");
                        setLastAction("Recording saved to: " + savedPath.getFileName());
                        recordButton.setDisable(false);
                        updateButtonStates();
                    });
                } catch (IOException e) {
                    log.error("Failed to stop recording", e);
                    Platform.runLater(() -> {
                        showError("Recording Error", e.getMessage());
                        setStatus("Failed to stop recording");
                        recordButton.setDisable(false);
                    });
                }
            }).start();
        } else {
            // Start recording
            if (selected == null || !selected.isConnected()) return;

            try {
                mediaService.startRecording(selected);
                recordButton.setText("Stop Recording");
                recordButton.setStyle("-fx-background-color: #ff6b6b;");
                setStatus("Recording in progress...");
                setLastAction("Recording started on " + selected.getName());
            } catch (IOException e) {
                log.error("Failed to start recording", e);
                showError("Recording Error", e.getMessage());
                setStatus("Failed to start recording");
            }
        }
    }

    @FXML
    private void onBrowseSavePath() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Save Directory");
        chooser.setInitialDirectory(mediaService.getSaveDirectory().toFile());

        File selectedDir = chooser.showDialog(deviceList.getScene().getWindow());
        if (selectedDir != null) {
            mediaService.setSaveDirectory(selectedDir.toPath());
            savePathField.setText(selectedDir.getAbsolutePath());
            setLastAction("Save directory changed to: " + selectedDir.getName());
        }
    }

    private void refreshDevices() {
        try {
            List<Device> connectedDevices = adbService.listDevices();
            devices.clear();
            devices.addAll(connectedDevices);
            updateButtonStates();
        } catch (IOException e) {
            log.error("Failed to refresh devices", e);
        }
    }

    private void setStatus(String message) {
        statusLabel.setText(message);
    }

    private void setLastAction(String message) {
        lastActionLabel.setText(message);
    }

    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    public void shutdown() {
        if (mediaService != null && mediaService.isRecording()) {
            try {
                mediaService.stopRecording();
            } catch (IOException e) {
                log.error("Failed to stop recording on shutdown", e);
            }
        }
    }
}
