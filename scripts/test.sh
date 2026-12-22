#!/bin/sh
# Test applet qua PC/SC (JCIDE dang chay, applet da cai, the MOI). Test bang the gia lap: scripts/test.bat
JDK="${JDK17:-/c/Program Files/Microsoft/jdk-17.0.20.101-hotspot}"
cd "$(dirname "$0")/.." || exit 1
./scripts/build.sh || exit 1
mkdir -p tests/out
"$JDK/bin/javac" -encoding UTF-8 -cp "host-application/out;host-application/lib/*" -d tests/out tests/CardFlowTest.java || exit 1
"$JDK/bin/java" -Dfile.encoding=UTF-8 -cp "tests/out;host-application/out;host-application/lib/*" CardFlowTest pcsc
