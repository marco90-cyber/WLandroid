"""Preferenze di esempio per la prova sull'emulatore: una Start con tutte le tile dinamiche."""
import json, sys, time
from xml.sax.saxutils import escape

G = "com.google.android."
APP = {
    "tel": G + "dialer/" + G + "dialer.extensions.GoogleDialtactsActivity",
    "chrome": "com.android.chrome/com.google.android.apps.chrome.Main",
    "gmail": G + "gm/" + G + "gm.ConversationListActivityGmail",
    "file": G + "documentsui/com.android.documentsui.LauncherActivity",
    "maps": G + "apps.maps/com.google.android.maps.MapsActivity",
    "yt": G + "youtube/" + G + "youtube.app.honeycomb.Shell$HomeActivity",
    "cal": G + "calendar/com.android.calendar.AllInOneActivity",
    "set": "com.android.settings/com.android.settings.Settings",
}
T = [
    ("live:weather", 2, 2, 0, 0), ("live:calendar", 2, 1, 2, 0), ("live:clock", 2, 1, 2, 1),
    ("live:music", 2, 1, 0, 2), ("group:prova", 2, 1, 2, 2),
    (APP["chrome"], 1, 1, 0, 3), (APP["maps"], 1, 1, 1, 3), (APP["yt"], 2, 2, 2, 3), (APP["file"], 1, 1, 0, 4),
    ("live:calendar#", 1, 1, 1, 4), ("hdr:a|Altro", 4, 1, 0, 5),
    (APP["set"], 1, 1, 0, 6), (APP["cal"], 1, 1, 1, 6), ("live:notif", 2, 1, 2, 6), ("sys:add", 1, 1, 0, 7),
]
if "foto=1" in sys.argv:
    T = [("live:photos", *t[1:]) if t[0] == APP["yt"] else t for t in T]
tiles = [dict(k=k, w=w, h=h, x=x, y=y) for k, w, h, x, y in T if not k.endswith("#")]
meteo = dict(t=7, c=61, u=int(time.time() * 1000), d=[[2, 9], [1, 8], [-1, 6]])
prefs = {
    "tiles": json.dumps(tiles), "weather": json.dumps(meteo),
    "x:group:prova": json.dumps(dict(name="Gruppo", apps=[APP[a] for a in ("gmail", "chrome", "yt", "maps", "cal")])),
}
print("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>")
for k, v in prefs.items():
    print(f'<string name="{k}">{escape(v)}</string>')
# opzioni: nome=valore (numeri e true/false); foto=1 mette la tile Foto al posto di YouTube
for a in sys.argv[1:]:
    k, v = a.split("=")
    if k != "foto":
        kind = "boolean" if v in ("true", "false") else "int"
        print(f'<{kind} name="{k}" value="{v}" />')
print("</map>")
