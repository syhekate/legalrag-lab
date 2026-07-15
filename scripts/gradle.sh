#!/usr/bin/env bash
# Gradle wrapper for machines without a local JDK/Gradle install.
# Runs Gradle inside the official gradle:8.10-jdk21 Docker image, mounting
# the api/ project directory and caching the Gradle home in a named volume.
#
# Usage: scripts/gradle.sh <gradle args...>
#   scripts/gradle.sh wrapper --gradle-version 8.10
#   scripts/gradle.sh test
#   scripts/gradle.sh bootRun
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

exec docker run --rm \
  -v "$REPO_ROOT/api":/home/gradle/project \
  -v gradle-cache:/home/gradle/.gradle \
  -w /home/gradle/project \
  --network host \
  -e DB_URL \
  -e DB_USER \
  -e DB_PASSWORD \
  gradle:8.10-jdk21 gradle "$@"
