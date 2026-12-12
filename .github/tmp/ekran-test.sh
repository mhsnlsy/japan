#!/bin/bash
# Geçici deneme: yazı boyutu ayarı (varsayılan Büyük, Küçük, En büyük), sayfalama, ayarlar.
set -x
mkdir -p kontrol
APK=ekran/app/build/outputs/apk/debug/app-debug.apk
A=com.muhsin.japonyaekrani/.MainActivity
adb install -r "$APK"
adb shell settings put system screen_off_timeout 1800000
adb shell settings put global time_zone Europe/Istanbul || true
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c
adb shell am start -n $A --ez gece false
sleep 25
adb exec-out screencap -p > kontrol/1-dikey-buyuk.png
sleep 62
adb exec-out screencap -p > kontrol/1b-dikey-buyuk-foto2.png
adb shell input swipe 900 1200 200 1200 150
sleep 6
adb exec-out screencap -p > kontrol/2-dikey-buyuk-sonraki.png
adb emu rotate
sleep 8
adb exec-out screencap -p > kontrol/3-yatay-buyuk.png
adb shell input swipe 1800 600 400 600 150
sleep 6
adb exec-out screencap -p > kontrol/4-yatay-buyuk-sonraki.png
sleep 62
adb exec-out screencap -p > kontrol/4b-yatay-buyuk-foto2.png
adb shell input swipe 1200 500 1200 500 1200
sleep 2
adb exec-out screencap -p > kontrol/5-ayarlar.png
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell am force-stop com.muhsin.japonyaekrani
adb shell am start -n $A --ez gece false --ei yazi 200
sleep 10
adb exec-out screencap -p > kontrol/6-yatay-enbuyuk.png
adb emu rotate
sleep 8
adb exec-out screencap -p > kontrol/7-dikey-enbuyuk.png
adb shell am force-stop com.muhsin.japonyaekrani
adb shell am start -n $A --ez gece false --ei yazi 100
sleep 10
adb exec-out screencap -p > kontrol/8-dikey-kucuk.png
adb logcat -d -v time > kontrol/logcat.txt
grep -E "AndroidRuntime|FATAL|japonyaekrani" kontrol/logcat.txt | head -100 > kontrol/hatalar.txt
exit 0
