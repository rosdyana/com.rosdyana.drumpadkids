#!/bin/sh
# Plain-JVM tests for Synth (no android.* imports).
set -e
cd "$(dirname "$0")/.."
rm -rf build/test && mkdir -p build/test
javac -encoding UTF-8 -d build/test app/src/main/java/com/pemudajawa/drumpadkids/Synth.java test/SynthTest.java
java -cp build/test SynthTest
