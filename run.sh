#!/bin/bash
# Run ADB Vision universal JAR
# Requires Java 17 or later

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
JAR_FILE="$SCRIPT_DIR/build/libs/ADB-Vision-1.0.0-universal.jar"

if [ ! -f "$JAR_FILE" ]; then
    echo "JAR file not found. Building..."
    cd "$SCRIPT_DIR"
    ./gradlew universal || gradle universal
fi

java -jar "$JAR_FILE" "$@"
