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

## Mappa

La funzione è `it.scatti.map.SprintMap(results: List<SprintResult>, selectedNumber: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier)`.
Il numero parte da uno. Un valore nullo mostra l’intera serie.
La schermata passa alla mappa il numero selezionato e un’altezza esplicita.
La mappa evidenzia lo scatto selezionato e consente di selezionarlo toccando la traccia.
Il modulo della mappa non richiede la posizione del dispositivo.


La [mappa dello scatto](../app/src/main/java/it/scatti/map/LiveSprintMap.kt) riceve origine, direzione, percorso e distanza residua.
La direzione è in gradi in senso orario dal nord. Il tocco modifica la direzione senza alterare la misura GPS.
La [schermata di anteprima](../app/src/main/java/it/scatti/ui/Preview.kt) può usare una zona approssimativa per centrare la vista.
L’attività Android interrompe le richieste di anteprima quando passa in secondo piano o mostra la simulazione.
La cartografia segue le [regole dei riquadri di OpenStreetMap](https://operations.osmfoundation.org/policies/tiles/).
