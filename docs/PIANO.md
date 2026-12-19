# Piano di Scatti

## Obiettivo

Durante una serie, chi corre tiene il telefono in tasca e riconosce le fasi dai bip.
La serie inizia su strada o al parco, anche senza una linea di partenza.
Il cronometro include il tempo di reazione al via.

### Serie disponibili

| Programma | Scatti | Recupero tra scatti |
| --- | ---: | ---: |
| Settimana 1 | 10 × 100 m | 60 s |
| Settimana 2 | 10 × 200 m | 60 s |
| Settimana 3 | 5 × 400 m | 60 s |

La persona sceglie il programma a ogni uscita e può modificare distanza, ripetizioni e recupero.
La preparazione, la corsa lenta e lo stretching restano fuori dalla serie.

## Regole della serie

| Evento | Comportamento verificabile |
| --- | --- |
| Prima del via | L’app offre la prova dei bip e avvisa se rileva volume nullo o cuffie. |
| Anteprima | Un tocco sceglie la direzione della corsa. La bandiera appare alla distanza impostata. |
| Prova senza GPS | La simulazione mostra lo scatto e i metri mancanti senza avviare il cronometro o salvare risultati. |
| Avvio | L’app cerca una posizione GPS prima del conto alla rovescia di 10 s. Mostra tempo di ricerca, precisione e satelliti disponibili. |
| Segnale insufficiente | Dopo 45 s, la serie si mette in pausa in attesa di **Riprendi**. |
| Via | Un bip distinto avvia insieme il cronometro e la misura della distanza. |
| Scatto | L’app stima la distanza percorsa, comprese le curve. Esclude i movimenti durante il recupero. |
| Arrivo | Un bip indica la distanza raggiunta. L’app salva tempo, traccia e qualità della misura. |
| Recupero | Gli ultimi 10 s fanno parte del recupero. Con 60 s, il via successivo arriva dopo 60 s. |
| Ultimo arrivo | L’app emette il segnale di fine serie e apre il riepilogo senza altro recupero. |
| Pausa | L’app e la notifica sospendono la serie. Uno scatto interrotto rimane da rifare. |
| Ripresa | La stessa ripetizione riparte dopo 10 s di conto alla rovescia e con GPS disponibile. |
| Fine anticipata | Lo storico conserva soltanto gli scatti conclusi e indica la serie parziale. |
| GPS debole | L’app segnala il tempo incerto e lo esclude dalla media e dal migliore. |
| GPS perso | L’app emette un avviso diverso dall’arrivo, sospende la serie e attende la ripresa manuale. |

Scatti usa il GPS e il tempo trascorso dal via.
Il movimento del telefono in tasca non anticipa il via.
Il segnale di arrivo segue la prima misura che conferma il passaggio.
Il tempo salvato può anticipare il bip grazie alla stima del passaggio tra due misure.
La [documentazione di Android](https://developer.android.com/reference/android/location/Location) descrive il tempo monotono e l’incertezza delle posizioni.

## Risultati e riservatezza

- La serie e il salvataggio funzionano senza connessione.
- Lo storico conserva data, configurazione, tempi e tracce dei soli scatti conclusi sul telefono.
- La selezione di un tempo evidenzia lo scatto corrispondente sulla mappa.
- L’anteprima, la mappa facoltativa della serie e il riepilogo usano gli sfondi di OpenStreetMap.
- Il fornitore riceve la zona visualizzata. A schermo spento la mappa sospende le richieste.
- La linea tratteggiata e la bandiera proiettano i metri mancanti nella direzione di corsa.
- Senza rete restano visibili i tempi e le linee dei percorsi.
- La condivisione manuale genera testo con i tempi e gli avvisi di qualità, senza coordinate.
- La cancellazione di una serie rimuove i risultati e le relative tracce dal dispositivo.

## Consegna e responsabilità

L’orchestratore definisce i contratti Kotlin, integra il servizio Android e verifica la versione firmata.
Gli agenti lavorano su cartelle separate dopo la pubblicazione del piano.

| Responsabile | Ambito | Prova di accettazione |
| --- | --- | --- |
| Agente del cronometro | Stati, tempi, distanza GPS e qualità | Test con posizioni simulate, pause, curve e perdita di segnale |
| Agente dell’interfaccia | Configurazione, serie attiva, storico e risultati | Controlli leggibili su telefono e collegamento fra tempo e traccia |
| Agente della mappa | Cartografia, tracce, selezione e modalità senza rete | Stesso scatto visibile con e senza sfondo stradale |
| Orchestratore | Permessi, bip, notifica, servizio GPS, archivio, firma e integrazione | Prova d’insieme sull’emulatore e installazione dell’APK scaricato |

## Verifiche prima della pubblicazione

1. Eseguire i test del cronometro, dell’archivio e della condivisione.
2. Avviare una serie simulata, bloccare lo schermo e verificare la ricezione del GPS.
3. Provare la pausa dalla notifica e la ripresa con un nuovo conto alla rovescia.
4. Distinguere il segnale debole dalla perdita di segnale.
5. Confrontare tempi, tracce e testo esportato dopo la riapertura dell’app.
6. Verificare firma e impronta SHA-256 dell’APK scaricato da GitHub Releases.

## Prova sul campo

Un emulatore verifica la logica con dati noti. La precisione sul campo richiede un telefono reale.
Su un tratto misurato, confrontare il bip con il passaggio al traguardo e annotare lo scarto.
Ripetere la prova a schermo spento, con il telefono nella tasca usata per gli allenamenti.
Verificare anche la riconoscibilità dei bip e la disponibilità dei comandi sulla schermata di blocco.
