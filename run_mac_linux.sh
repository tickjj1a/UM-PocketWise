#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
find src -name "*.java" > sources.txt
javac -d out @sources.txt
rm -f sources.txt
echo "Starting UM PocketWise on http://localhost:8085 ..."
java -cp out server.AppServer 8085
