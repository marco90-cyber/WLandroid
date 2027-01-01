#!/bin/bash
# Prova di avvio del launcher sull'emulatore: Start, lista app, opzioni, tasti Home e Indietro.
P=com.marco.wlandroid
foto() {
  adb exec-out screencap -p > "$1.png"
  if [ "$FOTO" = true ]; then
    convert "$1.png" -resize 400x -quality 70 "$1.jpg"
    echo "FOTO-INIZIO $1"; base64 -w 200 "$1.jpg"; echo "FOTO-FINE"
  fi
}
vivo() {
  if ! adb shell pidof $P >/dev/null || adb logcat -d -b crash | grep -q "$P"; then
    echo "::error::Il launcher si chiude da solo ($1)"
    adb logcat -d -b crash | head -80
    exit 1
  fi
}
[ "$FOTO" = true ] && { command -v convert >/dev/null || sudo apt-get install -y -q imagemagick >/dev/null; }
adb install -r "$1" || exit 1
adb shell pm grant $P android.permission.READ_CALENDAR
adb shell cmd package set-home-activity $P/.MainActivity
adb shell cmd notification allow_listener $P/$P.WLNotificationListener
adb logcat -b crash -c
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME
sleep 12; vivo avvio; foto start
adb shell input keyevent KEYCODE_BACK; sleep 2; vivo indietro
adb shell input swipe 950 1200 100 1200 250; sleep 4; vivo lista; foto lista
adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3
adb shell input keyevent KEYCODE_HOME; sleep 4; vivo home; foto ritorno
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky|percentile" | head -8
echo "Prova riuscita"
