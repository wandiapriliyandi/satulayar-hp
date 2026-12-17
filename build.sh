#!/usr/bin/env bash
# Build manual SatuLayar HP v1.7.3 — pipeline yang sama dengan aplikasi Wandi
# lain di VM ini (Gradle tidak dipakai): aapt2 -> javac -> d8 -> zipalign ->
# apksigner. Aplikasi native murni (tanpa Capacitor), hanya androidx.webkit
# untuk API profil terpisah (ProfileStore / WebViewCompat.setProfile) dan
# library tunnel resmi WireGuard (deps/, Apache-2.0) untuk VPN khusus aplikasi.
set -euo pipefail
export JAVA_HOME=/home/hatch/tools/jdk-17.0.21.1+2
export PATH="$JAVA_HOME/bin:/home/hatch/android-sdk/build-tools/34.0.0:$PATH"
SDK=/home/hatch/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
PROJ=/home/hatch/workspace/satulayar-hp
MB=/home/hatch/mbuild
WORK=$MB/satulayarhp173
OUT="$PROJ/SatuLayarHP-v1.7.3.apk"

WEBKIT=$MB/aars/webkit-1.9.0/classes.jar
ANNOTATION=$MB/deps/annotation-1.7.0.jar
COLLECTION=$MB/deps/collection-1.2.0.jar
WG_AAR=$PROJ/deps/tunnel-1.0.20260102.aar
WG_DIR=$WORK/wireguard

mkdir -p "$WORK/res" "$WORK/gen" "$WORK/classes" "$WORK/dex" "$WORK/pair/androidx/core/util" "$WG_DIR"

echo "== 0. ikon =="
python3 "$PROJ/tools/buat_ikon.py"

echo "== 1. aapt2 compile + link =="
"$BT/aapt2" compile --dir "$PROJ/app/src/main/res" -o "$WORK/res/app.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  --java "$WORK/gen" \
  -I "$ANDROID_JAR" \
  --auto-add-overlay \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 15 --version-name 1.7.3 \
  -R "$WORK/res/app.zip"

echo "== 2. kelas Pair saja dari androidx.core (satu-satunya rujukan core dari webkit) =="
cd "$WORK/pair"
unzip -o -q "$MB/aars/core-1.12.0/classes.jar" 'androidx/core/util/Pair.class' 'androidx/core/util/ObjectsCompat.class' 'androidx/core/util/ObjectsCompat$Api19Impl.class'
"$JAVA_HOME/bin/jar" cf "$WORK/pair.jar" -C "$WORK/pair" androidx
cd "$PROJ"

echo "== 2b. ekstrak library tunnel WireGuard =="
cd "$WG_DIR" && unzip -o -q "$WG_AAR" classes.jar 'jni/arm64-v8a/*' 'jni/armeabi-v7a/*' && cd "$PROJ"
ls -la "$WG_DIR/jni/arm64-v8a/" "$WG_DIR/jni/armeabi-v7a/"

echo "== 3. javac =="
find "$PROJ/app/src/main/java" -name '*.java' > "$WORK/sources.txt"
find "$WORK/gen" -name 'R.java' >> "$WORK/sources.txt"
cat "$WORK/sources.txt"
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 -source 17 -target 17 \
  -cp "$ANDROID_JAR:$WEBKIT:$ANNOTATION:$COLLECTION:$WORK/pair.jar:$WG_DIR/classes.jar" \
  -d "$WORK/classes" @"$WORK/sources.txt"

echo "== 4. d8 =="
rm -f "$WORK/dex/"*.dex
(cd "$WORK/classes" && "$JAVA_HOME/bin/jar" cf "$WORK/app-classes.jar" .)
# d8 build-tools 34 crash (NPE) pada kelas enum library tunnel WireGuard;
# d8 35.0.0 di ~/tools berhasil. aapt2/zipalign/apksigner tetap 34.
"$HOME/tools/build-tools-35.0.0/d8" --release --min-api 24 \
  --lib "$ANDROID_JAR" --output "$WORK/dex" \
  "$WORK/app-classes.jar" "$WEBKIT" "$ANNOTATION" "$COLLECTION" "$WORK/pair.jar" "$WG_DIR/classes.jar"
ls -la "$WORK/dex/"

echo "== 5. paket + zipalign + sign =="
cp "$WORK/unsigned.apk" "$WORK/work.apk"
python3 - "$WORK/work.apk" "$WORK/dex" "$WG_DIR/jni" << 'EOF'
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
"$BT/zipalign" -f -p 4 "$WORK/work.apk" "$WORK/aligned.apk"
"$BT/apksigner" sign --ks "$MB/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$WORK/aligned.apk"

echo "== 6. verifikasi =="
"$BT/apksigner" verify --print-certs "$OUT"
"$BT/aapt" dump badging "$OUT" | head -n 8
ls -la "$OUT"
sha256sum "$OUT"
echo "== SELESAI =="
