# Scatti

Cronometra le ripetute su strada o al parco con il telefono in tasca.
Fai qualche passo per vedere sulla mappa dove potrebbero finire i tuoi 100, 200 o 400 metri.
Scatti segue le curve della strada, misura la distanza con il GPS e segnala l’arrivo con suoni e vibrazioni.

**[Scarica Scatti 1.2.0 per Android](https://github.com/DenisLantero/scatti/releases/download/v1.2.0/Scatti-1.2.0.apk)** · [Note di versione e SHA-256](https://github.com/DenisLantero/scatti/releases/tag/v1.2.0)

Servono Android 8.0 o successivo e un telefono con GPS. La serie funziona senza rete.
Se hai già Scatti, apri il nuovo APK e scegli **Aggiorna**. Disinstallare l’app cancella lo storico.

<p align="center">
  <img src="docs/img/programma.png" width="31%" alt="Scelta della settimana, personalizzazione della serie e prova dei bip">
  <img src="docs/img/anteprima.png" width="31%" alt="Scelta fra i due sensi di marcia e traguardo lungo la curva">
  <img src="docs/img/scatto.png" width="31%" alt="Scatto in corso con metri mancanti, traccia percorsa e traguardo stimato">
</p>

Le schermate mostrano dati simulati su emulatore. Cartografia [© OpenStreetMap e collaboratori](https://www.openstreetmap.org/copyright).

## Prova in casa

Apri **Mappa dello scatto → Prova senza GPS**. Tocca una direzione e sposta il cursore sulla [mappa di esempio](docs/img/prova.png).
La simulazione usa un parco di esempio, lascia spento il cronometro e non aggiunge attività allo storico.

## Prima uscita

1. Apri l’APK sul telefono e installa Scatti.
2. Scegli una settimana o tocca **Personalizza** per cambiare distanza, ripetizioni e recupero.
3. Tocca **Prova bip**. Verifica di sentire i segnali e le vibrazioni con il telefono in tasca.
4. All’aperto, apri **Mappa dello scatto** e consenti la posizione precisa durante l’uso.
5. Cammina nella direzione di corsa oppure scegli uno dei due sensi sulla mappa. Controlla la bandiera di arrivo.
6. Tocca **Avvia serie** e consenti le notifiche. Dopo il conto alla rovescia di 10 secondi, parti al bip lungo.

| Programma | Scatti | Recupero |
| --- | ---: | ---: |
| Settimana 1 | 10 × 100 m | 60 s |
| Settimana 2 | 10 × 200 m | 60 s |
| Settimana 3 | 5 × 400 m | 60 s |

Il cronometro parte al via e include il tempo di reazione.
Il recupero inizia al bip di arrivo. Gli ultimi 10 secondi includono il conto alla rovescia per lo scatto successivo.

## Direzione e traguardo

La freccia blu indica dove stai andando. **Avanti** e **Ritorno** indicano i due sensi rispetto al tuo movimento.
Da fermo puoi usare le frecce con i punti cardinali. Il nord è in alto.
Se scegli un senso sulla strada, l’app lo mantiene per quello scatto e torna alla scelta automatica nel recupero successivo.
Per tornare subito alla scelta automatica, tocca **Segui il movimento** mentre cammini.

Durante il [recupero](docs/img/recupero.png) e il conto alla rovescia, la posizione e la bandiera si spostano con te.
Puoi toccare **Inverti** per tornare indietro. Se hai avviato la serie senza mappa, tocca **Mostra mappa**.

In corsa il tratto continuo mostra lo scatto già percorso. Il tratteggio stima i metri rimasti seguendo la strada più vicina.
Agli incroci Scatti può scegliere un ramo diverso da quello che intendi prendere.
Usa **Direzione libera** per indicare una direzione in linea retta, ad esempio in un prato.
Se mancano i dati stradali, l’app segnala la stima in linea retta.
Il bip di arrivo dipende sempre dalla distanza misurata con il GPS.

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
| Due bip lunghi e due vibrazioni | Arrivo e inizio del recupero |
| Tre note ascendenti e tre vibrazioni | Ultimo arrivo e fine della serie |
| Tre note discendenti | GPS perso e serie in pausa |

Usa **Pausa** e **Riprendi** nell’app o nella notifica sulla schermata di blocco.
Le vibrazioni dipendono dal telefono e dalle impostazioni di Android.
Alla ripresa hai di nuovo 10 secondi. Se interrompi uno scatto, lo ripeti per intero.
Con **Termina serie** conservi gli scatti già conclusi.

## Storico e condivisione

<p align="center">
  <img src="docs/img/storico.png" width="27%" alt="Le tre settimane con cinque giorni ciascuna e le date degli allenamenti">
  <img src="docs/img/riepilogo.png" width="27%" alt="Mappa e tempi del giorno selezionato">
  <img src="docs/img/scheda.png" width="41%" alt="Immagine condivisa con dieci scatti sullo stesso viale nei due sensi">
</p>

Apri **Storico → Programma** e tocca un giorno per rivedere la mappa e i tempi.
Le settimane corrispondono a 100, 200 e 400 metri. Per ciascuna distanza vedi le prime cinque date di allenamento, comprese le serie parziali.
Se hai corso più volte nella stessa data, scegli la serie dall’elenco del giorno.
**Tutte le serie** include anche i giorni extra e le altre distanze.

Nel riepilogo, tocca un tempo per evidenziare la traccia corrispondente.

- **Condividi tempi** prepara il testo con data, programma, tempi e avvisi GPS, senza coordinate.
- **Condividi immagine** prepara un [PNG dell’intera serie](docs/img/scheda.png) con mappa, direzioni, distanze e tempi. L’immagine mostra dove hai corso.

I tempi sono stime. Sui 100 metri, pochi metri di errore possono cambiare il risultato.
Il bip di arrivo attende la posizione che conferma il passaggio. Il tempo salvato può anticipare il bip.
Gli scatti con **GPS debole** restano nell’elenco e sono esclusi dalla media e dal miglior tempo.
Leggi [come Scatti misura la distanza e valuta il segnale](docs/MISURA.md).

L’app salva sul telefono soltanto le tracce degli scatti conclusi.
Quando visualizzi la mappa o crei un’immagine, OpenStreetMap riceve le richieste dei riquadri della zona visibile.
Scatti ricostruisce le curve sul telefono. Le richieste dei riquadri escludono tempi e tracce GPS.
Senza rete puoi ancora consultare tempi e tracce. Puoi eliminare la serie dal riepilogo.

## Progetto

- [Piano e criteri di prova](docs/PIANO.md)
- [Compilazione, test e firma dell’APK](docs/SVILUPPO.md)
- [Orchestratore e tre agenti](AGENTS.md)
- [Contratti tra i componenti](docs/CONTRATTI.md)
