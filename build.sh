#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
python3 tools/prepare_model.py
TOOLS="${TOOLS:-../sdk/android-16}"
export JAVA_HOME="${JAVA_HOME:-$PWD/../sdk/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
JAR="${JAR:-../sdk/android-36/android.jar}"
KS="${KS:-../sdk/appkey.p12}"
PASS="${PASS:-../sdk/pkey}"
OUT="${OUT:-$PWD/WAiNK-1.0.apk}"
rm -rf out && mkdir -p out/classes out/dex
javac --release 8 -encoding UTF-8 -cp "$JAR:libs/*" -d out/classes src/*.java
jar cf out/app.jar -C out/classes .
"$TOOLS/d8" --min-api 26 --lib "$JAR" --output out/dex out/app.jar libs/*.jar
"$TOOLS/aapt2" compile --dir res -o out/res.zip
"$TOOLS/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o out/unsigned.apk out/res.zip
python3 - <<'PY'
import zipfile,pathlib
with zipfile.ZipFile("out/unsigned.apk","a",compression=zipfile.ZIP_DEFLATED,compresslevel=5) as z:
 for f in sorted(pathlib.Path("out/dex").glob("*.dex")): z.write(f,f.name)
 for root in ['assets','lib']:
  for f in sorted(pathlib.Path(root).rglob('*')):
   if f.is_file(): z.write(f,str(f),compress_type=0 if f.suffix=='.tflite' else 8)
PY
"$TOOLS/zipalign" -f -P 16 4 out/unsigned.apk out/aligned.apk
"$TOOLS/apksigner" sign --ks "$KS" --ks-pass "file:$PASS" --v4-signing-enabled false --out "$OUT" out/aligned.apk
"$TOOLS/apksigner" verify --verbose "$OUT"
"$TOOLS/zipalign" -c -P 16 4 "$OUT" && sha256sum "$OUT"
