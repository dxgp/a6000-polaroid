# Where the build finds other people's code and the signing key. On the author's Mac they sit in a neighbouring folder;
# everywhere else they go in deps/ (see "Build it yourself" in the readme).
T="$HOME/Library/Caches/SonyFuji-build-tools"
KEY="$PWD/../double-exposure/signing/.android/debug.keystore"
JPEGCAM="$PWD/../double-exposure/jpegcam"; TURBO="$JPEGCAM/app/src/main/cpp/libjpeg-turbo"
[ -d "$JPEGCAM" ] || { JPEGCAM="$PWD/deps/jpegcam"; TURBO="$PWD/deps/libjpeg-turbo"; KEY="$PWD/deps/debug.keystore"; }
STUBS="$JPEGCAM/app/libs/stubs-master-SNAPSHOT.jar"     # Sony camera classes; not packed into the app
[ -f "$STUBS" ] && [ -f "$TURBO/CMakeLists.txt" ] || { echo "ERROR: missing libraries: see 'Build it yourself' in the readme"; exit 1; }
