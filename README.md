# AmpyStargate — AI Bridge 0.1.0

Progetto Android ricostruito da zero. Sostituisce il launcher sperimentale in questo branch; la cronologia precedente resta in Git. Application ID nuovo: io.ampy.stargate.bridge, installabile accanto al vecchio launcher.

## Prova dal telefono
1. Compila o scarica l'APK debug dagli artifact della workflow.
2. Apri AmpyStargate Bridge.
3. Copia dalla chat un comando JSON oppure condividi testo verso l'app.
4. Premi Verifica ed esegui, controlla il riepilogo, conferma.
5. Copia il risultato e riportalo nella chat solo se desiderato.

Comandi: `{"action":"status"}`, `{"action":"list_apps"}`, `{"action":"open_settings"}`, `{"action":"open_app","package":"com.android.chrome"}`.

Nessuna esecuzione automatica alla ricezione. Non richiede Internet, root, accessibilità, ADB, overlay, registrazione dello schermo o chiavi API. I risultati rimangono locali salvo copia/condivisione manuale. Non può essere comandato direttamente dalla sessione ChatGPT corrente. Un futuro agente API o connettore autenticato richiederà implementazione separata e verifica delle autorizzazioni.

## Build
JDK 17, Android SDK 35, Gradle 8.9.
`gradle :app:assembleDebug :app:lintDebug`
La CI pubblica un APK debug per il collaudo; non è una release firmata di produzione. Non disinstallare il launcher precedente per installare questa app.
