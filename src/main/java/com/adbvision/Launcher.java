package com.adbvision;

/**
 * Launcher class for jpackage compatibility.
 * JavaFX applications need a non-Application class as entry point for jpackage.
 */
public class Launcher {
    public static void main(String[] args) {
        App.main(args);
    }
}
