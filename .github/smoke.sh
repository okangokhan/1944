#!/usr/bin/env bash
# Emülatörde debug APK'yı kurar, her ekranı demo verisiyle açar, ekran görüntüsü ve logcat toplar.
set -u
mkdir -p shots
APK=$(ls apk/*-debug.apk | head -1)
adb install -r "$APK" || exit 1
adb shell settings put system accelerometer_rotation 0 || true
adb logcat -c || true
adb shell am start -W -n com.finanskokpit/.MainActivity --ez demo true
sleep 15
for s in cockpit daily calendar more cash analysis reports settings; do
  adb shell am start -W -n com.finanskokpit/.MainActivity --es screen "$s"
  sleep 5
  adb exec-out screencap -p > "shots/$s.png"
done
# Uygulamayı kapatıp yeniden aç (veri kalıcılığı ve açılış ekranı)
adb shell am force-stop com.finanskokpit
adb shell am start -W -n com.finanskokpit/.MainActivity --es screen cockpit
sleep 8
adb exec-out screencap -p > "shots/relaunch.png"
adb logcat -d > shots/logcat.txt
if grep -E "FATAL EXCEPTION|AndroidRuntime: Process: com.finanskokpit" shots/logcat.txt; then
  echo "UYGULAMA ÇÖKTÜ"
  grep -A 40 "FATAL EXCEPTION" shots/logcat.txt | head -80
  exit 1
fi
echo "Çökme yok"
