#!/bin/bash
# Geçici deneme: APK'yı emülatöre kurar, dikey/yatay ekran görüntüsü alır, hataları kaydeder.
set -x
mkdir -p kontrol
APK=ekran/app/build/outputs/apk/debug/app-debug.apk
adb install -r "$APK"
adb shell settings put system screen_off_timeout 1800000
adb shell settings put global time_zone Europe/Istanbul || true
adb shell setprop persist.sys.timezone Europe/Istanbul || true
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c
adb shell am start -n com.muhsin.japonyaekrani/.MainActivity --ez gece false
sleep 25
adb exec-out screencap -p > kontrol/1-dikey.png
# Aynı yerde fotoğraf dönüşü (75 sn)
sleep 62
adb exec-out screencap -p > kontrol/1b-dikey-foto2.png
# Sonraki yere geç (sola kaydır)
adb shell input swipe 900 1200 200 1200 150
sleep 6
adb exec-out screencap -p > kontrol/2-dikey-sonraki.png
# Dokun: düğmeler
adb shell input tap 540 1300
sleep 2
adb exec-out screencap -p > kontrol/3-dugmeler.png
sleep 7
# Yatay
adb emu rotate
sleep 8
adb exec-out screencap -p > kontrol/4-yatay.png
adb shell input swipe 1800 600 400 600 150
sleep 6
adb exec-out screencap -p > kontrol/5-yatay-sonraki.png
adb shell input swipe 1800 600 400 600 150
sleep 6
adb exec-out screencap -p > kontrol/6-yatay-sonraki2.png
# Uzun bas: ayarlar
adb shell input swipe 1200 500 1200 500 1200
sleep 2
adb exec-out screencap -p > kontrol/7-ayarlar.png
adb shell input keyevent KEYCODE_BACK
sleep 2
# Uygulamayı kapatıp aç: yer korunmalı
adb shell am force-stop com.muhsin.japonyaekrani
adb shell am start -n com.muhsin.japonyaekrani/.MainActivity --ez gece false
sleep 8
adb exec-out screencap -p > kontrol/8-yeniden-acilis.png
adb shell am force-stop com.muhsin.japonyaekrani
adb shell am start -n com.muhsin.japonyaekrani/.MainActivity
sleep 8
adb exec-out screencap -p > kontrol/10-gece.png
adb shell am force-stop com.muhsin.japonyaekrani
adb shell am start -n com.muhsin.japonyaekrani/.MainActivity --ez gece false
sleep 8
# Çift dokun: yalnız fotoğraf
adb shell input tap 1200 500; adb shell input tap 1200 500
sleep 3
adb exec-out screencap -p > kontrol/9-yalniz-foto.png
adb logcat -d -v time > kontrol/logcat.txt
grep -E "AndroidRuntime|FATAL|japonyaekrani" kontrol/logcat.txt | head -100 > kontrol/hatalar.txt
adb shell dumpsys meminfo com.muhsin.japonyaekrani | head -30 > kontrol/bellek.txt
exit 0
