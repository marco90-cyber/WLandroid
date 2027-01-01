#!/bin/bash
# Prova di avvio del launcher sull'emulatore: Start, lista app, opzioni, tasti Home e Indietro.
P=com.marco.wlandroid
foto() {
  adb exec-out screencap -p > "$1.png"
  if [ "$FOTO" = true ]; then
    convert "$1.png" ${2:+-crop $2 +repage} -resize 400x -quality 70 "$1.jpg"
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
  C=content://com.android.calendar; S="caller_is_syncadapter=true\&account_name=prova\&account_type=LOCAL"
  adb shell "content insert --uri $C/calendars?$S --bind account_name:s:prova --bind account_type:s:LOCAL --bind name:s:prova --bind calendar_displayName:s:prova --bind calendar_access_level:i:700 --bind ownerAccount:s:prova --bind visible:i:1 --bind sync_events:i:1"
  CID=$(adb shell "content query --uri $C/calendars --projection _id" | tail -1 | sed 's/.*_id=//' | tr -d '\r'); N=$(( $(date +%s) + 7200 ))
  adb shell "content insert --uri $C/events --bind calendar_id:i:$CID --bind title:s:Cena_con_amici --bind dtstart:l:${N}000 --bind dtend:l:$((N+3600))000 --bind eventTimezone:s:Europe/Rome"
  D=/data/data/$P/shared_prefs; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
  # essendo la Home, Android la riapre appena viene chiusa: si scrive e si chiude due volte
  semina() {
    python3 .github/start_esempio.py "$@" > wl.xml
    for i in 1 2; do
      adb shell am force-stop $P; adb push wl.xml $D/wl.xml >/dev/null
      adb shell "chown $U:$U $D/wl.xml; restorecon $D/wl.xml"
    done
    adb shell am force-stop $P
    adb shell grep -q group:prova $D/wl.xml || echo "ATTENZIONE: Start di esempio sovrascritta"
  }
  semina
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME
  sleep 6; foto tile1; sleep 4; foto tile2; vivo tile
  adb shell input tap 810 790; sleep 2; foto gruppo; adb shell input keyevent KEYCODE_BACK; sleep 2
  # un gesto solo: pressione lunga, trascina, lascia
  dito() { adb shell input motionevent "$1" "$2" "$3"; }
  dito DOWN 154 1312; sleep 1; foto presa
  for x in 200 300 410; do dito MOVE $x 1312; done; sleep 1; foto libera
  for x in 500 600 700; do dito MOVE $x 1150; done; sleep 1; foto trascina; vivo trascina
  dito UP 700 1150; sleep 1; foto lasciata
  # pallino a metà del lato destro: la cornice segue il dito
  dito DOWN 791 1055; dito MOVE 850 1055; dito MOVE 1020 1055; sleep 1; foto tira; dito UP 1020 1055; sleep 1; foto tirata
  adb shell input tap 1037 1175; sleep 1; foto ciclo; vivo misura
  # vicino al bordo la Start scorre da sola
  dito DOWN 700 1055; dito MOVE 700 1400; dito MOVE 700 2290; sleep 2; foto bordo; dito UP 700 2290; sleep 1; foto fondo; vivo bordo
  adb shell input keyevent KEYCODE_BACK; sleep 1
  adb shell input swipe 950 1700 100 1700 250; sleep 3; adb shell input tap 848 2243; sleep 3; foto opzioni
  adb shell input tap 500 1230; sleep 2; adb shell input swipe 500 1900 500 300 400; sleep 2; foto stile; vivo opzioni
  adb shell input keyevent KEYCODE_HOME; sleep 3; foto casa
  # un widget vero: aggiunto dal menu, poi preso e spostato con un gesto solo
  tocca() {
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1
    python3 - "$1" <<'PY' > punto
import re, sys
x = open("u.xml", encoding="utf-8").read()
m = [b for t, b in re.findall(r'text="([^"]*)"[^>]*?bounds="([^"]*)"', x) if t == sys.argv[1]]
if m:
    a = list(map(int, re.findall(r"\d+", m[0])))
    print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
PY
    echo "tocca $1: $(cat punto)"; [ -s punto ] && adb shell input tap $(cat punto); sleep 2
  }
  adb shell appwidget grantbind --package $P --user 0
  semina
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 5
  tocca +; tocca Widget; foto sceltawidget
  # l'orologio analogico apre la sua schermata di configurazione; "At a Glance" si aggiunge subito
  tocca Analog; sleep 2; foto configura; adb shell input keyevent KEYCODE_BACK; sleep 2
  tocca +; tocca Widget; tocca "At a Glance"; sleep 3; foto widget1
  dito DOWN 200 1950; sleep 1; for y in 1900 1800 1650; do dito MOVE 260 $y; done; sleep 1; foto widget2; dito UP 260 1650; sleep 1; foto widget3; vivo widget
  # gruppi: Chrome sopra Maps, poi fuori di nuovo
  semina; adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 6
  dito DOWN 154 1053; sleep 1; for x in 250 350 410; do dito MOVE $x 1053; done; sleep 1; foto unisci
  dito UP 410 1053; sleep 1; foto unito; vivo gruppo
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input tap 410 1053; sleep 2; foto aperto
  dito DOWN 410 1312; sleep 1; for y in 1250 1150 1060; do dito MOVE 200 $y; done; sleep 1; foto fuori
  dito UP 200 1060; sleep 1; foto sciolto; vivo sciolto
  adb shell input keyevent KEYCODE_BACK; sleep 1
  # 6 colonne dalle impostazioni, e ritorno
  colonne() {
    adb shell input swipe 950 1700 100 1700 250; sleep 3; adb shell input tap 848 2243; sleep 2
    tocca "Dimensioni e stile"; adb shell input swipe 500 1900 500 300 400; sleep 1
    tocca "Mostra più riquadri"; foto "$1"; adb shell input keyevent KEYCODE_HOME; sleep 3
  }
  colonne opzioni6; foto sei; vivo colonne
  adb shell input swipe 110 400 110 400 900; sleep 2; foto sei2; adb shell input keyevent KEYCODE_BACK; sleep 1
  colonne opzioni4; foto quattro
  # vetro con uno sfondo
  convert -size 1317x2400 -seed 7 plasma:navy-orange wall.jpg
  for fx in 2 3; do
    adb push wall.jpg /data/data/$P/files/wallpaper.jpg >/dev/null
    adb shell "chown $U:$U /data/data/$P/files/wallpaper.jpg; restorecon /data/data/$P/files/wallpaper.jpg"
    semina tileFx=$fx rounded=true
    adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 5; foto vetro$fx; foto lente$fx 520x520+540+920; vivo vetro
  done
  # immagine solo dentro le tile, con le ultime foto scattate
  adb shell pm grant $P android.permission.READ_MEDIA_IMAGES
  adb shell mkdir -p /sdcard/DCIM/Camera
  for i in 1 2 3; do convert -size 1200x1600 -seed $i plasma:tomato-steelblue f$i.jpg; adb push f$i.jpg /sdcard/DCIM/Camera/f$i.jpg >/dev/null; done
  adb shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null
  semina wallTiles=true foto=1; adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 7; foto dentro
  adb shell input swipe 154 1312 154 1312 900; sleep 1; foto dentro2; vivo dentro; adb shell input keyevent KEYCODE_BACK
  semina wallTiles=true foto=1 columns=6; adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME; sleep 6; foto dentro6
fi
echo "Prova riuscita"
