# Compilazione e verifiche

## Ambiente

- JDK 21
- Android SDK con piattaforma 36 e Build Tools 35.0.0
- Gradle 8.13 tramite il wrapper incluso
- Dispositivo o emulatore Android 8.0 o successivo

Impostare `JAVA_HOME` e `ANDROID_HOME` prima di compilare.
Il [progetto Android](../app/build.gradle.kts) usa Kotlin e Jetpack Compose.
Il [motore](../core/src/main/kotlin/it/scatti/core) funziona sulla JVM senza dispositivi Android.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

L’APK di sviluppo si trova in `app/build/outputs/apk/debug/app-debug.apk`.
La variante debug ha un identificatore distinto e uno storico separato.

## Test delle schermate

Avviare un emulatore dedicato e impostare `ANDROID_SERIAL` sul relativo identificatore.
Le prove usano allenamenti fittizi. Il dispositivo deve essere sbloccato.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$ANDROID_SERIAL" shell am instrument -w it.scatti.android.debug.test/androidx.test.runner.AndroidJUnitRunner
```

I [test Compose](../app/src/androidTest/java/it/scatti/ui/ScattiAppTest.kt) simulano le azioni dell’app.
Per verificare il servizio servono anche posizioni GPS inviate all’emulatore.

## APK firmato

Lo [script di rilascio](../scripts/release.sh) esegue i test JVM, Android Lint e la compilazione ottimizzata.
Lo script controlla l’allineamento, firma l’APK e verifica la firma.

Impostare le variabili sul computer di compilazione.

| Variabile | Valore |
| --- | --- |
| `SCATTI_KEYSTORE` | Percorso assoluto del keystore privato, esterno al repository |
| `SCATTI_PASSWORD_FILE` | Percorso assoluto del file della password comune al keystore e alla chiave |
| `SCATTI_ALIAS` | Alias della chiave, predefinito `scatti` |

```sh
./scripts/release.sh
```

La cartella `build/release` contiene l’APK e il file SHA-256.
La pubblicazione su GitHub è separata dalla firma.
Gli aggiornamenti diretti richiedono la stessa chiave di firma e un nuovo codice di versione.
Conservare una copia protetta dei materiali di firma fuori dal repository.
La [guida di Android alla firma](https://developer.android.com/studio/publish/app-signing) descrive la gestione della chiave.

## Coordinamento

Le [istruzioni di progetto](../AGENTS.md) assegnano l’integrazione alla sessione principale.
I [ruoli Codex](../.codex/agents) separano cronometro, schermate e cartografia.
I ruoli seguono il [formato degli agenti di progetto](https://developers.openai.com/codex/subagents).
I [contratti Kotlin](CONTRATTI.md) indicano quali file e comportamenti condividono i ruoli.

## Prove della versione 1.0.0

| Ambiente | Verifica |
| --- | --- |
| JVM | Test del cronometro, della distanza, dei segnali audio, dello storico, del testo condiviso e della mappa |
| Emulatore Android 8 | Installazione, avvio e richiesta della posizione |
| Emulatore Android 15 | Serie da 10 × 100 m senza rete, con schermo spento e recuperi da 60 s |
| Emulatore Android 15 | Pausa e ripresa dalla notifica, perdita del GPS, serie parziale e riapertura dello storico |
| Emulatore Android 15 | Schermate compatte in verticale e orizzontale con caratteri ingranditi |
| Emulatore Android 16 | APK firmato, serie da 3 × 100 m con recuperi da 15 s e un tempo con GPS debole |

Le prove usano posizioni simulate. I test audio verificano i campioni generati.
La [prova all’aperto](MISURA.md#verifica-allaperto) serve a misurare lo scarto del GPS e a verificare il volume in tasca.

## Prove della versione 1.1.0

- Su Android 15, una posizione di rete con raggio di 5 m ha centrato l’anteprima. La serie è rimasta in attesa del GPS.
- Dopo 45 secondi, l’app ha chiesto la ripresa manuale. Un nuovo segnale valido ha avviato il conto alla rovescia di 10 s.
- Su Android 16, posizioni GPS coerenti con raggio di 13 m hanno avviato la serie. Il tempo è rimasto contrassegnato come incerto.
- Su Android 8, il conto alla rovescia è partito con misure coerenti da 20 m. La simulazione ha funzionato anche negando la posizione.
- Una traccia simulata con curva a 90° ha completato i 100 m senza rete. Lo schermo era spento all’arrivo.
- I test Compose verificano tocco sulla mappa, inversione, passaggio dalla prova alla serie e messaggi GPS.
- Le prove includono schermi da 320 × 570 dp e 570 × 320 dp, con caratteri al 165%.

Per riprodurre le condizioni usare un emulatore dedicato e coordinate fittizie.
Verificare il [comportamento sul campo](MISURA.md#verifica-allaperto) con il telefono destinato alla corsa.
