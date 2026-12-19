# Come leggere i tempi

Il bip del via avvia il cronometro. Il tempo comprende la reazione.
Il telefono non deve rilevare il primo passo. L’accelerometro non interviene nella misura.

Il [motore della serie](../core/src/main/kotlin/it/scatti/core/SessionEngine.kt) usa il tempo monotono di Android.
Un cambio dell’ora di sistema non modifica la durata dello scatto.
Ogni posizione porta il momento della misura, distinto dal momento in cui l’app la riceve.

## Distanza stimata

Il [calcolo del percorso](../core/src/main/kotlin/it/scatti/core/SprintTrack.kt) misura tratti successivi.
Lo spostamento tra la partenza e l’arrivo da solo perderebbe le curve.
Un nuovo tratto inizia dopo uno spostamento sufficiente o un cambio di direzione sostenuto dalle misure precedenti.

Il [calcolo della velocità](../core/src/main/kotlin/it/scatti/core/SpeedEstimate.kt) usa soltanto dati accompagnati da una stima dell’incertezza.
Android descrive le misure di posizione e velocità nella [guida a Location](https://developer.android.com/reference/android/location/Location#getSpeed()).
In assenza di velocità utilizzabile, Scatti continua con le posizioni.

Quando due campioni racchiudono il traguardo, Scatti stima l’istante del passaggio fra quei campioni.
Il bip arriva quando il telefono riceve la misura che conferma il passaggio.
Il recupero parte dal segnale acustico di arrivo. Un ritardo del GPS può quindi far correre qualche metro in più.

## Posizione e traguardo sulla mappa

Il [ricevitore GPS](../app/src/main/java/it/scatti/service/GpsReceiver.kt) fornisce le misure al cronometro.
Android descrive i [diversi fornitori di posizione](https://developer.android.com/reference/android/location/LocationManager#GPS_PROVIDER).
Al chiuso, il segnale dei satelliti può mancare anche se il telefono sa stimare la zona.

La [posizione per la mappa](../app/src/main/java/it/scatti/service/MapLocation.kt) può provenire dalla rete o da una lettura recente.
Scatti accetta suggerimenti di zona vecchi al massimo dieci minuti, con raggio di incertezza entro due chilometri.
La schermata distingue queste indicazioni da una misura GPS attuale. Soltanto i campioni GPS freschi possono far partire il conto alla rovescia.

Il tocco indica la direzione. La distanza dipende sempre dal programma.
La [proiezione del traguardo](../app/src/main/java/it/scatti/map/LiveGeometry.kt) usa la direzione dei tratti recenti e i metri rimasti.
La bandiera spiega dove si arriverebbe proseguendo in linea retta, anche se la posizione cade fuori dalla strada.
La stima si aggiorna durante una curva. Il cronometro considera il percorso misurato.

## Soglie della versione 1.1

Queste soglie descrivono il comportamento del software. La loro efficacia su strada richiede prove all’aperto.

| Condizione | Azione |
| --- | --- |
| Primo campione con raggio di incertezza fino a 8 m | Inizia il conto alla rovescia di 10 s |
| Avvio con incertezza oltre 8 m e fino a 20 m | Richiede almeno tre posizioni a non più di 12 m l’una dall’altra, distribuite su almeno 2 s entro una finestra di 3,5 s |
| Ricerca iniziale o ripresa senza posizione idonea per 45 s | Avviso e pausa. Toccare **Riprendi** per riprovare |
| Ultimo campione valido vecchio di oltre 2 s al via, o ultima lettura scartata per precisione o salto | Sospende la partenza |
| Segnale ancora debole al via o tornato buono da meno di 1 s | Contrassegna il tempo come incerto |
| Raggio oltre 8 m e fino a 20 m durante lo scatto | Usa la posizione e segnala il tempo incerto |
| Raggio oltre 20 m, posizione non valida o salto incompatibile con la corsa | Scarta la misura e segnala il problema |
| Campione già ricevuto, fuori ordine o vecchio di oltre 2 s | Ignora il campione |
| Oltre 2,5 s senza una misura utilizzabile | Segnala GPS debole durante la serie |
| Almeno 5 s senza una misura utilizzabile dopo l’acquisizione | Avviso, pausa e ripetizione manuale |
| Velocità GPS con incertezza fino a 0,65 m/s e campioni entro 2 s | Combina velocità e spostamento |
| Disaccordo prolungato fra distanza e velocità oltre la tolleranza | Segnala il tempo incerto |

## Verifica all’aperto

1. Scegliere un tratto con distanza conosciuta e cielo libero.
2. Provare i bip con il telefono in tasca.
3. Avviare una serie breve e spegnere lo schermo.
4. Partire al segnale e confrontare il bip di arrivo con la linea di riferimento.
5. Ripetere la prova nei due sensi e annotare lo scarto.
6. Verificare che gli scatti incerti siano esclusi dalla media e dal miglior tempo.

I decimi visualizzati esprimono l’arrotondamento del cronometro.
Il GPS del telefono non garantisce una precisione al decimo.
[GPS.gov](https://www.gps.gov/gps-accuracy) descrive l’effetto di alberi ed edifici sulle misure.
