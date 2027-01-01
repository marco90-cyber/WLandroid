#!/bin/bash
# Confronto di fluidità con la build 54: tempo del thread dell'interfaccia per fotogramma, stessi gesti.
P=com.marco.wlandroid
curl -sL -o vecchia.apk https://github.com/marco90-cyber/wlandroid/releases/download/build-54/WLandroid-build-54.apk
tempi() {
  adb shell dumpsys gfxinfo $P framestats | python3 -c "
import sys
rows=[];h=None
for l in sys.stdin:
    c=l.strip().split(',')
    if 'HandleInputStart' in l: h={n:i for i,n in enumerate(c)}
    elif h and len(c)>=len(h)-1 and c[0].isdigit():
        v=[int(x or 0) for x in c]
        if v[0]&1==0: rows.append((v[h['SyncQueued']]-v[h['HandleInputStart']])/1e6)
rows=sorted(r for r in rows if 0<r<5000)
n=len(rows)
print('MISURA $1 $2: fotogrammi',n,*( ['mediana %.1f ms'%rows[n//2],'90%% %.1f ms'%rows[int(n*.9)],'max %.1f ms'%rows[-1]] if n else []))"
}
azzera() { adb shell dumpsys gfxinfo $P reset >/dev/null; }
prova() {
  adb install -r "$2" >/dev/null; adb root >/dev/null; sleep 2
  adb shell pm grant $P android.permission.ACCESS_COARSE_LOCATION
  adb shell cmd package set-home-activity $P/.MainActivity
  adb shell am force-stop $P; python3 .github/start_lunga.py > wl.xml
  D=/data/data/$P/shared_prefs; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
  adb shell mkdir -p $D; adb push wl.xml $D/wl.xml >/dev/null; adb shell "chown -R $U:$U $D; restorecon -R $D"
  adb shell cmd package compile -m speed -f $P >/dev/null
  adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
  adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME | grep -i time | tr '\n' ' '; sleep 12
  for g in 1 2; do
    azzera; for i in 1 2 3; do adb shell input swipe 540 1800 540 700 250; sleep 1; adb shell input swipe 540 700 540 1800 250; sleep 1; done; tempi $1 scorrimento
    azzera; adb shell input swipe 950 1200 100 1200 250; sleep 2; tempi $1 apri-lista
    azzera; adb shell input swipe 100 1200 950 1200 250; sleep 2; tempi $1 torna-alla-Start
  done
  adb shell input swipe 154 1312 154 1312 900; sleep 2
  azzera; adb shell input swipe 154 1312 900 700 2500; sleep 1; tempi $1 sposta-tile
  azzera; adb shell input swipe 900 700 154 1312 2500; sleep 1; tempi $1 sposta-tile
  adb shell input keyevent KEYCODE_BACK; sleep 1
}
prova vecchia vecchia.apk
prova nuova "$1"
adb shell pm clear $P >/dev/null
