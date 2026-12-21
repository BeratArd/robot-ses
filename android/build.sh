#!/bin/bash
# Robot Ses APK derleme betiği (aapt + javac + dx + zipalign + apksigner)
set -euo pipefail
cd "$(dirname "$0")"
SDK=/usr/lib/android-sdk
JAR=$SDK/platforms/android-23/android.jar
BT=$(ls -d $SDK/build-tools/* | tail -1)
rm -rf build && mkdir -p build/classes build/apk
aapt package -f -M AndroidManifest.xml -S res -A assets -I "$JAR" -F build/unsigned.apk \
  --min-sdk-version 21 --target-sdk-version 34
javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options -bootclasspath "$JAR" \
  -d build/classes $(find src -name '*.java')
dalvik-exchange --dex --min-sdk-version=21 --output=build/apk/classes.dex build/classes
cp build/unsigned.apk build/with-dex.apk
(cd build/apk && aapt add ../with-dex.apk classes.dex >/dev/null)
zipalign -f -p 4 build/with-dex.apk build/aligned.apk
KS=${KEYSTORE:-robotses.keystore}
if [ ! -f "$KS" ]; then
  echo "İmza anahtarı bulunamadı: $KS" >&2
  echo "Yeni anahtarla imzalanan APK eski sürümün üzerine kurulamaz. Eski anahtarı geri yükleyin ya da KEYSTORE değişkenini ayarlayın." >&2
  exit 1
fi
apksigner sign --ks "$KS" --ks-pass pass:robotses --key-pass pass:robotses --ks-key-alias robotses \
  --min-sdk-version 21 --out RobotSes.apk build/aligned.apk
apksigner verify --min-sdk-version 21 RobotSes.apk
ls -la RobotSes.apk
