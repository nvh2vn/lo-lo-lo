#!/bin/sh
# Build desktop: build.sh   |  Chạy: build.sh run
JDK="${JDK17:-/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot}"
cd "$(dirname "$0")/../host-application" || exit 1
mkdir -p out
"$JDK/bin/javac" -encoding UTF-8 -cp "lib/*" -d out src/musicbox/*.java || exit 1
if [ "$1" = run ]; then exec "$JDK/bin/java" -cp "out;lib/*" musicbox.Main; fi
