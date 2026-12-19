# Scatti

Cronometra le ripetute su strada o al parco con il telefono in tasca.
Tocca la direzione sulla mappa per vedere dove potrebbero finire i tuoi 100, 200 o 400 metri.
Scatti misura la distanza con il GPS, segnala il via e l’arrivo con bip diversi e gestisce i recuperi a schermo spento.

**[Scarica Scatti 1.1.0 per Android](https://github.com/DenisLantero/scatti/releases/download/v1.1.0/Scatti-1.1.0.apk)** · [Note di versione e SHA-256](https://github.com/DenisLantero/scatti/releases/tag/v1.1.0)

Servono Android 8.0 o successivo e un telefono con GPS. La serie funziona senza rete.

<p align="center">
  <img src="docs/img/programma.png" width="31%" alt="Scelta della settimana, personalizzazione della serie e prova dei bip">
  <img src="docs/img/anteprima.png" width="31%" alt="Anteprima dello scatto con direzione scelta e bandiera all’arrivo stimato">
  <img src="docs/img/scatto.png" width="31%" alt="Scatto in corso con metri mancanti, traccia percorsa e traguardo stimato">
</p>

Le schermate mostrano dati simulati su emulatore. Cartografia [© OpenStreetMap e collaboratori](https://www.openstreetmap.org/copyright).

## Prova in casa

Apri **Mappa dello scatto → Prova senza GPS**. Tocca una direzione e sposta il cursore sulla [mappa di esempio](docs/img/prova.png).
La simulazione usa un parco di esempio, lascia spento il cronometro e non aggiunge attività allo storico.

## Prima uscita

1. Apri l’APK sul telefono e installa Scatti.
2. Scegli una settimana o tocca **Personalizza** per cambiare distanza, ripetizioni e recupero.
3. Tocca **Prova bip**. Verifica di sentire i segnali con il telefono in tasca.
4. All’aperto, apri **Mappa dello scatto** e consenti la posizione precisa durante l’uso.
5. Tocca la mappa nella direzione di corsa. La bandiera indica il traguardo stimato in linea retta.
6. Tocca **Avvia serie** e consenti le notifiche. Dopo il conto alla rovescia di 10 secondi, parti al bip lungo.

| Programma | Scatti | Recupero |
| --- | ---: | ---: |
| Settimana 1 | 10 × 100 m | 60 s |
| Settimana 2 | 10 × 200 m | 60 s |
| Settimana 3 | 5 × 400 m | 60 s |

Il cronometro parte al via e include il tempo di reazione.
Il recupero inizia al bip di arrivo. Gli ultimi 10 secondi includono il conto alla rovescia per lo scatto successivo.

Puoi anche premere **Avvia serie** direttamente dalla schermata iniziale e scegliere **Mostra mappa** durante la serie.
Durante il recupero puoi cambiare direzione o toccare **Inverti** per tornare indietro.

## Se compare «Ricerca GPS»

Scatti mostra i secondi trascorsi, la precisione della posizione e il numero di satelliti quando disponibile.
Una posizione recente o di rete può centrare la mappa. Per il via serve una misura GPS aggiornata.
Se dopo 45 secondi il segnale resta insufficiente, la serie va in pausa.
Spostati in un punto a cielo aperto e tocca **Riprendi**. [Come funziona la verifica del GPS](docs/MISURA.md).

## Segnali e comandi

| Suono | Cosa succede |
| --- | --- |
| Un bip breve ogni secondo | Conto alla rovescia |
| Un bip acuto e lungo | Via |
| Due bip brevi | Arrivo e inizio del recupero |
| Tre note ascendenti | Ultimo arrivo e fine della serie |
| Tre note discendenti | GPS perso e serie in pausa |

Usa **Pausa** e **Riprendi** nell’app o nella notifica sulla schermata di blocco.
Alla ripresa hai di nuovo 10 secondi. Se interrompi uno scatto, lo ripeti per intero.
Con **Termina serie** conservi gli scatti già conclusi.

## Tempi e mappa

In corsa, il tratto continuo mostra il percorso già fatto. La linea tratteggiata proietta i metri rimasti nella direzione attuale.
La bandiera può spostarsi dopo una curva. Il bip dipende dalla distanza percorsa e la mappa non calcola un itinerario stradale.

Nello **Storico**, apri il [riepilogo](docs/img/riepilogo.png) e tocca un tempo per evidenziare la traccia corrispondente.
**Condividi tempi** prepara un testo con data, programma, tempi e avvisi GPS, senza coordinate.

I tempi sono stime. Sui 100 metri, pochi metri di errore possono cambiare il risultato.
Il bip di arrivo attende la posizione che conferma il passaggio. Il tempo salvato può anticipare il bip.
Gli scatti con **GPS debole** restano nell’elenco e sono esclusi dalla media e dal miglior tempo.
Leggi [come Scatti misura la distanza e valuta il segnale](docs/MISURA.md).

L’app salva sul telefono soltanto le tracce degli scatti conclusi.
Quando visualizzi una mappa, OpenStreetMap riceve la richiesta dei riquadri della zona visibile.
Senza rete puoi ancora consultare tempi e tracce. Puoi eliminare la serie dal riepilogo.

## Progetto

- [Piano e criteri di prova](docs/PIANO.md)
- [Compilazione, test e firma dell’APK](docs/SVILUPPO.md)
- [Orchestratore e tre agenti](AGENTS.md)
- [Contratti tra i componenti](docs/CONTRATTI.md)
