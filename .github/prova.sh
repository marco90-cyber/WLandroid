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
if [ "$FOTO" = true ]; then
  # Start di esempio con tutte le tile dinamiche
  adb root >/dev/null; sleep 3
  adb shell pm grant $P android.permission.ACCESS_COARSE_LOCATION
  adb shell am force-stop $P; python3 .github/start_esempio.py > wl.xml
  D=/data/data/$P/shared_prefs; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
  adb push wl.xml $D/wl.xml; adb shell "chown $U:$U $D/wl.xml; restorecon $D/wl.xml"
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME
  sleep 6; foto tile1; sleep 4; foto tile2; vivo tile
  adb shell input tap 400 900; sleep 2; foto gruppo; adb shell input keyevent KEYCODE_BACK; sleep 2
  adb shell input swipe 150 1250 150 1250 900; sleep 2; foto modifica
  adb shell input swipe 150 1250 700 1250 900; sleep 2; foto spostata; vivo sposta
  adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell input swipe 950 1700 100 1700 250; sleep 3; adb shell input tap 848 2243; sleep 3; foto opzioni
  adb shell input tap 500 1230; sleep 2; adb shell input swipe 500 1900 500 300 400; sleep 2; foto stile; vivo opzioni
  adb shell input keyevent KEYCODE_HOME; sleep 3; foto casa
fi
echo "Prova riuscita"
