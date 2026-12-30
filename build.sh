#!/bin/bash
# Builds Polaroid-1.2.apk for the a6000 (Android 2.3.7). Tools live in one deletable folder, as for the other apps.
set -euo pipefail
cd "$(dirname "$0")"
. ./paths.sh
BT="$T/sdk/build-tools/28.0.3" JAR="$T/sdk/platforms/android-25/android.jar"
export JAVA_HOME="$T/jdk/Contents/Home" ANDROID_NDK="$T/sdk/android-ndk-r16b"; export PATH="$JAVA_HOME/bin:$PATH"
[ -f "$KEY" ] || "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEY" -storetype JKS -storepass android -alias androiddebugkey \
  -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"     # keep this key: updates only install over the same one
MINSDK=10
OUT=Polaroid-1.2.apk
[ -x "$BT/aapt" ] || { echo "ERROR: build-tools not found at $BT"; exit 1; }
command -v javac >/dev/null || { echo "ERROR: no javac"; exit 1; }

echo "== 1/6 print engine =="
N=build-native; CM="$T/sdk/cmake/3.6.4111459/bin"
"$CM/cmake" -Hnative -B$N -G"Android Gradle - Ninja" -DCMAKE_MAKE_PROGRAM="$CM/ninja" -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-14 -DANDROID_STL=gnustl_static -DCMAKE_BUILD_TYPE=Release \
  -DTURBO="$TURBO" >/dev/null
"$CM/cmake" --build $N --target polaroid | tail -2
TB="$ANDROID_NDK/toolchains/arm-linux-androideabi-4.9/prebuilt/darwin-x86_64/bin/arm-linux-androideabi"
SO=$(find $N -name libpolaroid.so | head -1)
# The a6000 has no NEON and 16 double registers: anything else halts the camera. Refuse to build it.
"$TB-objdump" -d "$SO" > $N/dis.txt
python3 -I tests/check_cpu.py $N/dis.txt || { echo "ERROR: instructions this camera does not have"; exit 1; }

rm -rf build && mkdir -p build/gen build/classes build/dex build/apk/lib/armeabi
echo "== 2/6 resources (aapt) =="
"$BT/aapt" package -f -m -M AndroidManifest.xml -S res -I "$JAR" -J build/gen -F build/app.ap_
echo "== 3/6 java (javac) =="
find src build/gen -name '*.java' > build/sources.txt
javac -nowarn -Xlint:-options -encoding UTF-8 -source 1.8 -target 1.8 \
      -bootclasspath "$JAR" -classpath "$JAR:$STUBS" -d build/classes @build/sources.txt
bad=$(for c in $(find build/classes -name '*.class'); do
        if javap -v "$c" 2>/dev/null | grep -q MethodParameters; then echo "$c"; fi; done)
[ -z "$bad" ] || { echo "ERROR: MethodParameters (d8 2.1.7 cannot dex): $bad"; exit 1; }
echo "== 4/6 dex (d8) =="
find build/classes -name '*.class' > build/classes.txt
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api "$MINSDK" --lib "$JAR" --classpath "$STUBS" --output build/dex $(cat build/classes.txt)
cp "$SO" build/apk/lib/armeabi/ && "$TB-strip" build/apk/lib/armeabi/libpolaroid.so
echo "== 5/6 package =="
cp build/app.ap_ build/unsigned.apk
cp build/dex/classes.dex build/apk/
( cd build/apk && "$BT/aapt" add -f ../unsigned.apk classes.dex lib/armeabi/libpolaroid.so >/dev/null )
echo "== 6/6 align + sign =="
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
# v1 only, SHA-1 digests (min-sdk 9): Android 2.3 cannot verify SHA-256 JAR signatures
"$BT/apksigner" sign --ks "$KEY" --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version "$MINSDK" --max-sdk-version 30 \
  --v1-signing-enabled true --v2-signing-enabled false --out "$OUT" build/aligned.apk
echo "Built: $PWD/$OUT ($(wc -c < "$OUT" | tr -d ' ') B)"
