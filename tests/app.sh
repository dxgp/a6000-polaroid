#!/bin/bash
# app.sh PHOTO.jpg WORKDIR   Runs the real app code on this Mac against a pretend camera; screens are drawn into WORKDIR.
set -euo pipefail; cd "$(dirname "$0")/.."; W=$2; rm -rf "$W/appt"; mkdir -p "$W/appt/c"; W="$W/appt"
. ./paths.sh; export JAVA_HOME="$T/jdk/Contents/Home"
CM="$T/sdk/cmake/3.6.4111459/bin"; N=build-mac      # libjpeg for this java (Intel)
SRC="$TURBO"
[ -f $N/libjpeg.a ] || { "$CM/cmake" -H"$SRC" -B$N -GNinja -DCMAKE_MAKE_PROGRAM="$CM/ninja" -DCMAKE_OSX_ARCHITECTURES=x86_64 -DCMAKE_BUILD_TYPE=Release -DENABLE_SHARED=OFF -DWITH_SIMD=OFF -DWITH_JPEG8=ON >/dev/null && "$CM/ninja" -C $N jpeg-static >/dev/null; }
clang++ -std=c++11 -O2 -w -dynamiclib -arch x86_64 -I$SRC -I$N -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" native/polaroid_jni.cpp $N/libjpeg.a -o $W/libpolaroid.dylib &
clang++ -std=c++11 -O2 -w -arch x86_64 -I$SRC -I$N tests/engine.cpp $N/libjpeg.a -o $W/engine & 
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 -d $W/c -cp "$STUBS" -sourcepath tests/fake:src tests/AppTest.java $(find tests/fake src -name '*.java') 2>&1 | grep -v '^Note' || true
wait; "$JAVA_HOME/bin/java" -Djava.awt.headless=true -Djava.library.path=$W -cp "$W/c:$STUBS" com.polaroidcam.AppTest $W "$1" $W/engine
