#!/usr/bin/env bash
cd "$(dirname "$0")"
if command -v java >/dev/null 2>&1; then
  exec java -jar ./LINKCTRL-Desktop.jar
else
  echo "Java not found. Install Java 8+ (e.g. sudo apt install openjdk-17-jre) and try again."
  read -p "Press Enter to exit..."
fi
