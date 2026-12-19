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

## Soglie della prima versione

Queste soglie descrivono il comportamento del software. La loro efficacia su strada richiede prove all’aperto.

| Condizione | Azione |
| --- | --- |
| Primo campione con raggio di incertezza fino a 8 m | Inizia il conto alla rovescia di 10 s |
| Ricerca iniziale senza posizione idonea per 90 s | Avviso e pausa |
| Raggio oltre 8 m e fino a 20 m durante lo scatto | Usa la posizione e segnala il tempo incerto |
| Raggio oltre 20 m, posizione non valida o salto incompatibile con la corsa | Scarta la misura e segnala il problema |
| Campione già ricevuto, fuori ordine o vecchio di oltre 2 s | Ignora il campione |
| Oltre 2,5 s senza una misura utilizzabile | Segnala GPS debole e impedisce il via da una posizione obsoleta |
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
