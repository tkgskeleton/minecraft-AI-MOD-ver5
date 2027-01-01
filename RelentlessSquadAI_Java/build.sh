#!/usr/bin/env sh
set -eu

if ! command -v java >/dev/null 2>&1; then
  echo "Java 21 is required." >&2
  exit 1
fi
if ! java -version 2>&1 | grep -q 'version "21'; then
  echo "This project targets Java 21. Select a Java 21 JDK." >&2
  exit 1
fi
if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle 8.12+ is required. Install Gradle, then rerun this script." >&2
  exit 1
fi

gradle --no-daemon clean build
echo "Built: build/libs/relentless-squad-ai-0.4.0.jar"
