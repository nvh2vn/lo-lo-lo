#!/bin/sh
# Test tích hợp trên thẻ thật. Cần simulator JCIDE đang chạy với applet đã cài và thẻ MỚI.
JDK="${JDK17:-/c/Program Files/Eclipse Adoptium/jdk-17.0.21.10002-hotspot}"
cd "$(dirname "$0")/.." || exit 1
./scripts/build.sh || exit 1
mkdir -p tests/out
"$JDK/bin/javac" -encoding UTF-8 -cp "host-application/out;host-application/lib/*" -d tests/out tests/CardFlowTest.java || exit 1
"$JDK/bin/java" -Dfile.encoding=UTF-8 -cp "tests/out;host-application/out;host-application/lib/*" CardFlowTest
