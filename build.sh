#!/usr/bin/env bash
# Build Remote help. No Gradle: aapt2 + javac + d8.
# Output: build/RemoteHelp.apk. Signing key: ../../Keys/remote-help.keystore (git-ignored),
# created on first run. Keep it: updates must be signed with the same key.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${LOCALAPPDATA:-$HOME}/Android/Sdk}"
BT="${ANDROID_BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)}"
JAR="$SDK/platforms/android-36/android.jar"
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
export PATH="$JAVA_HOME/bin:$PATH"
EXE=""; [[ -f "$BT/aapt2.exe" ]] && EXE=".exe"
BAT=""; [[ -f "$BT/d8.bat" ]] && BAT=".bat"
KS="../../Keys/remote-help.keystore"

rm -rf build && mkdir -p build/classes build/dex build/res
"$BT/aapt2$EXE" compile --dir res -o build/res.zip
"$BT/aapt2$EXE" link -o build/unsigned.apk -I "$JAR" --manifest AndroidManifest.xml build/res.zip
javac -encoding UTF-8 --release 8 -classpath "$JAR" -d build/classes $(find src -name '*.java') 2>&1 | grep -v 'bootstrap\|source value 8\|target value 8\|To suppress' || true
"$BT/d8$BAT" --lib "$JAR" --min-api 26 --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q -j ../unsigned.apk classes.dex 2>/dev/null) || \
  (cd build && "$JAVA_HOME/bin/jar" uf unsigned.apk -C dex classes.dex)
"$BT/zipalign$EXE" -f 4 build/unsigned.apk build/aligned.apk
if [[ ! -f "$KS" ]]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias remotehelp \
    -dname 'CN=Remote help' -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi
"$BT/apksigner$BAT" sign --ks "$KS" --ks-key-alias remotehelp --ks-pass pass:android \
  --key-pass pass:android --out build/RemoteHelp.apk build/aligned.apk
"$BT/apksigner$BAT" verify build/RemoteHelp.apk && echo "Built build/RemoteHelp.apk"
