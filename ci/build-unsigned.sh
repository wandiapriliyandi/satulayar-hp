#!/usr/bin/env bash
# Build SatuLayar HP di GitHub Actions: hasil APK BELUM ditandatangani.
# Penandatanganan memakai keystore yang sama dengan rilis sebelumnya dan
# dilakukan di luar CI (keystore tidak pernah masuk repo publik ini),
# supaya update tetap bisa menimpa aplikasi terpasang tanpa kehilangan data.
set -euo pipefail

VERSION_CODE="${VERSION_CODE:-16}"
VERSION_NAME="${VERSION_NAME:-1.7.4}"
PROJ="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BT="$SDK/build-tools/34.0.0"
D8="$SDK/build-tools/35.0.0/d8"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
WORK="$(mktemp -d)"
OUT_DIR="$PROJ/out"
OUT="$OUT_DIR/SatuLayarHP-v${VERSION_NAME}-unsigned.apk"
mkdir -p "$WORK/res" "$WORK/gen" "$WORK/classes" "$WORK/dex" \
  "$WORK/pair/androidx/core/util" "$WORK/wireguard" "$WORK/deps" "$OUT_DIR"

echo "== unduh dependensi AndroidX dari Google Maven =="
BASE="https://dl.google.com/dl/android/maven2"
curl -fsSL -o "$WORK/deps/webkit.aar"     "$BASE/androidx/webkit/webkit/1.9.0/webkit-1.9.0.aar"
curl -fsSL -o "$WORK/deps/core.aar"       "$BASE/androidx/core/core/1.12.0/core-1.12.0.aar"
curl -fsSL -o "$WORK/deps/annotation.jar" "$BASE/androidx/annotation/annotation/1.7.0/annotation-1.7.0.jar"
curl -fsSL -o "$WORK/deps/collection.jar" "$BASE/androidx/collection/collection/1.2.0/collection-1.2.0.jar"
(cd "$WORK/deps" && unzip -o -q webkit.aar classes.jar && mv classes.jar webkit-classes.jar \
  && unzip -o -q core.aar classes.jar && mv classes.jar core-classes.jar)
WEBKIT="$WORK/deps/webkit-classes.jar"
ANNOTATION="$WORK/deps/annotation.jar"
COLLECTION="$WORK/deps/collection.jar"

echo "== aapt2 compile + link =="
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$WORK/res/app.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  --java "$WORK/gen" \
  -I "$ANDROID_JAR" \
  --auto-add-overlay \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -R "$WORK/res/app.zip"

echo "== kelas Pair saja dari androidx.core =="
cd "$WORK/pair"
unzip -o -q "$WORK/deps/core-classes.jar" 'androidx/core/util/Pair.class' \
  'androidx/core/util/ObjectsCompat.class' 'androidx/core/util/ObjectsCompat$Api19Impl.class'
jar cf "$WORK/pair.jar" -C "$WORK/pair" androidx
cd "$PROJ"

echo "== ekstrak library tunnel WireGuard =="
cd "$WORK/wireguard" && unzip -o -q "$PROJ/deps/tunnel-1.0.20260102.aar" \
  classes.jar 'jni/arm64-v8a/*' 'jni/armeabi-v7a/*' && cd "$PROJ"

echo "== javac =="
find "$PROJ/app/src/main/java" -name '*.java' > "$WORK/sources.txt"
find "$WORK/gen" -name 'R.java' >> "$WORK/sources.txt"
javac -nowarn -encoding UTF-8 -source 17 -target 17 \
  -cp "$ANDROID_JAR:$WEBKIT:$ANNOTATION:$COLLECTION:$WORK/pair.jar:$WORK/wireguard/classes.jar" \
  -d "$WORK/classes" @"$WORK/sources.txt"

echo "== d8 =="
(cd "$WORK/classes" && jar cf "$WORK/app-classes.jar" .)
"$D8" --release --min-api 24 \
  --lib "$ANDROID_JAR" --output "$WORK/dex" \
  "$WORK/app-classes.jar" "$WEBKIT" "$ANNOTATION" "$COLLECTION" \
  "$WORK/pair.jar" "$WORK/wireguard/classes.jar"

echo "== paket + zipalign (tanpa tanda tangan) =="
cp "$WORK/unsigned.apk" "$WORK/work.apk"
python3 - "$WORK/work.apk" "$WORK/dex" "$WORK/wireguard/jni" <<'EOF'
import os, sys, zipfile
apk, dexdir, jnidir = sys.argv[1:4]
z = zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED)
for d in sorted(os.listdir(dexdir)):
    if d.endswith('.dex'):
        z.write(os.path.join(dexdir, d), d, compress_type=zipfile.ZIP_DEFLATED)
for abi in sorted(os.listdir(jnidir)):
    folder = os.path.join(jnidir, abi)
    for f in sorted(os.listdir(folder)):
        if f.endswith('.so'):
            z.write(os.path.join(folder, f), 'lib/' + abi + '/' + f,
                    compress_type=zipfile.ZIP_DEFLATED)
            print('native:', abi, f)
z.close()
print('dex + native lib terkemas')
EOF
"$BT/zipalign" -f -p 4 "$WORK/work.apk" "$OUT"
"$BT/aapt" dump badging "$OUT" | head -n 8
ls -la "$OUT"
sha256sum "$OUT" | tee "$OUT.sha256"
echo "== SELESAI (unsigned) =="
