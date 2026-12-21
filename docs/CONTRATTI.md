# Integrazione

L’orchestratore mantiene i [modelli comuni](../core/src/main/kotlin/it/scatti/core/Models.kt)
e il [contratto delle schermate](../app/src/main/java/it/scatti/UiContract.kt).
Ogni agente mantiene il codice e i test della propria area.

## Cronometro

Il modulo Kotlin `core` espone `it.scatti.core.SessionEngine(config: WorkoutConfig)`.
I metodi seguenti restituiscono `SessionUpdate`.

- `tick(nowMs: Long)` aggiorna scadenze, ricezione del GPS e cronometro.
- `onFix(fix: GpsFix, nowMs: Long)` elabora una posizione.
- `pause(nowMs: Long)` interrompe lo scatto corrente.
- `resume(nowMs: Long)` attende il GPS e avvia un nuovo conto alla rovescia.
- `finish(nowMs: Long)` termina la serie.
- `gpsLost(nowMs: Long)` segnala la disattivazione del GPS.

Il servizio serializza le chiamate sul thread principale.
I tempi derivano da `SystemClock.elapsedRealtime()`, esclusa la data dell’archivio.
La fase iniziale è `SEEKING`. Il servizio emette ogni segnale acustico una volta.
Durante il recupero, `currentRep` indica lo scatto successivo e `secondsLeft` include il conto alla rovescia.
Durante la corsa il servizio aggiorna lo stato ogni 100 ms circa.
`SessionState.livePath` contiene la traccia dello scatto attivo. `lastFix` identifica l’ultima posizione accettata dal motore.
Pausa e fine serie svuotano entrambi i campi.

## Schermate

Il punto di ingresso è `it.scatti.ui.ScattiApp(state: AppState, actions: AppActions)` in Jetpack Compose.
La schermata della serie ha la precedenza mentre `session` è presente.
Al termine, il servizio azzera `session` e imposta `openResultId` per aprire il riepilogo salvato.
La schermata consuma la richiesta con `resultShown()`.
L’archivio ordina le serie dalla più recente.
Il pulsante di avvio controlla le autorizzazioni e mostra eventuali avvisi audio prima della partenza.
Il servizio gestisce il conto alla rovescia anche a schermo spento.
Il [generatore dei segnali](../app/src/main/java/it/scatti/service/CueAudio.kt) produce due toni da 740 ms separati da 440 ms per `ARRIVAL`.
Il segnale `COMPLETE` usa tre note ascendenti. Entrambi durano 1,92 s.
Il telefono riceve una richiesta di vibrazione indipendente dall’audio, con due impulsi per l’arrivo e tre per la fine.

## Mappa

La funzione è `it.scatti.map.SprintMap(results: List<SprintResult>, selectedNumber: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier)`.
Il numero parte da uno. Un valore nullo mostra l’intera serie.
La schermata passa alla mappa il numero selezionato e un’altezza esplicita.
La mappa evidenzia lo scatto selezionato e consente di selezionarlo toccando la traccia.
Il modulo della mappa riceve le posizioni dall’app.

La [mappa dello scatto](../app/src/main/java/it/scatti/map/LiveSprintMap.kt) riceve origine, direzione, percorso e distanza residua.
La direzione è in gradi in senso orario dal nord. Il tocco modifica la direzione senza alterare la misura GPS.
La [schermata di anteprima](../app/src/main/java/it/scatti/ui/Preview.kt) può usare una zona approssimativa per centrare la vista.
L’attività Android interrompe le richieste di anteprima quando passa in secondo piano o mostra la simulazione.
La [direzione del movimento](../core/src/main/kotlin/it/scatti/core/WalkingHeading.kt) alimenta `GpsStatus.movementBearing`.
In assenza di una scelta esplicita, `lastMovementBearing` mantiene l’ultimo orientamento durante una sosta.
In modalità strada, ogni nuova ripetizione ripristina la scelta automatica.

Il [lettore dei riquadri](../app/src/main/java/it/scatti/map/StreetTile.kt) estrae le strade e i nomi dal [formato Shortbread](https://shortbread-tiles.org/schema/1.1/).
`RoadNetwork.choices` propone fino a due percorsi. `RoadCourse.lengthM` indica la distanza coperta dalla geometria disponibile.
La bandiera appare quando il percorso copre la distanza residua. Il motore registra solo le posizioni misurate.
La cartografia segue le regole di OpenStreetMap per [sfondi](https://operations.osmfoundation.org/policies/tiles/) e [dati vettoriali](https://operations.osmfoundation.org/policies/vector/).

## Archivio e condivisione

Lo [storico](../app/src/main/java/it/scatti/ui/WorkoutHistory.kt) raggruppa i record esistenti per distanza e data locale di partenza.
Ogni gruppo occupa un giorno anche quando contiene più serie. Le prime cinque date compongono la settimana della distanza corrispondente.
Il calcolo riutilizza il formato di archivio della versione 1.

`share(record)` usa `exportText()` senza coordinate.
Dopo la conferma, `shareImage(record)` genera un [PNG della serie](../app/src/main/java/it/scatti/map/WorkoutCard.kt) in memoria e lo scrive nella cache privata.
Il [provider](../app/src/main/java/it/scatti/storage/CardShare.kt) concede la lettura temporanea della sola immagine tramite [FileProvider](https://developer.android.com/reference/androidx/core/content/FileProvider).
L’app elimina le copie della serie alla cancellazione e i file più vecchi di 24 ore al prossimo avvio o alla successiva esportazione.
