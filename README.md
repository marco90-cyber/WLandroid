# WLandroid

Launcher Android in stile Windows Phone, scritto in Kotlin + Jetpack Compose.

## Funzioni ;

## Build
Ogni push su `main` compila l'APK con GitHub Actions: scaricalo da **Actions → ultimo run → Artifacts → WLandroid-debug**, poi installalo e imposta WLandroid come app Home.

Per compilare in locale serve Android Studio (JDK 17, Gradle 8.9).

## Stile e prove

- Font delle tile: [Selawik](https://github.com/microsoft/Selawik) di Microsoft, licenza SIL OFL 1.1 (`licenses/Selawik-OFL.txt`).
- L'APK è una build `release` ottimizzata con R8. Prima di pubblicarla, GitHub Actions la installa e la avvia su un emulatore (`.github/prova.sh`): se si chiude da sola, la release non esce.
- Nel testo del commit: `[prova]` non pubblica la release, `[foto]` stampa nel log le schermate dell'emulatore.
- Le regole di spostamento e ridimensionamento delle tile stanno in `GridLogic.kt` e hanno i loro test (`app/src/test`), eseguiti a ogni build. Gesti e animazioni (`StartDrag.kt`, `Motion.kt`) seguono MLauncher.
