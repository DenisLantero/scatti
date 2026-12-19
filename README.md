# Scatti

Cronometra le ripetute su strada o al parco con il telefono in tasca.
Scatti usa il GPS, segnala il via e l’arrivo con bip diversi e gestisce i recuperi a schermo spento.

**[Scarica Scatti 1.0.0 per Android](https://github.com/DenisLantero/scatti/releases/download/v1.0.0/Scatti-1.0.0.apk)** · [Note di versione e SHA-256](https://github.com/DenisLantero/scatti/releases/tag/v1.0.0)

Servono Android 8.0 o successivo e un telefono con GPS. La serie funziona senza rete.

<p align="center">
  <img src="docs/img/programma.png" width="31%" alt="Scelta della settimana, personalizzazione della serie e prova dei bip">
  <img src="docs/img/scatto.png" width="31%" alt="Primo scatto di tre con tempo, distanza percorsa e pulsante Pausa">
  <img src="docs/img/riepilogo.png" width="31%" alt="Tre tracce sulla mappa, tempi e avviso di GPS debole sul secondo scatto">
</p>

Le schermate mostrano dati simulati su emulatore. Cartografia [© OpenStreetMap e collaboratori](https://www.openstreetmap.org/copyright).

## Prima uscita

1. Apri l’APK sul telefono e installa Scatti.
2. Scegli una settimana o tocca **Personalizza** per cambiare distanza, ripetizioni e recupero.
3. Tocca **Prova bip**. Verifica di sentire i segnali con il telefono in tasca.
4. All’aperto, tocca **Avvia serie**. Consenti la posizione precisa durante l’uso e le notifiche.
5. Attendi il GPS. Dopo il conto alla rovescia di 10 secondi, parti al bip lungo.

| Programma | Scatti | Recupero |
| --- | ---: | ---: |
| Settimana 1 | 10 × 100 m | 60 s |
| Settimana 2 | 10 × 200 m | 60 s |
| Settimana 3 | 5 × 400 m | 60 s |

Il cronometro parte al via e include il tempo di reazione.
Il recupero inizia al bip di arrivo. Gli ultimi 10 secondi includono il conto alla rovescia per lo scatto successivo.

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

Nello **Storico**, apri una serie e tocca un tempo per evidenziare la traccia corrispondente.
**Condividi tempi** prepara un testo con data, programma, tempi e avvisi GPS, senza coordinate.

I tempi sono stime. Sui 100 metri, pochi metri di errore possono cambiare il risultato.
Il bip di arrivo attende la posizione che conferma il passaggio. Il tempo salvato può anticipare il bip.
Gli scatti con **GPS debole** restano nell’elenco e sono esclusi dalla media e dal miglior tempo.
Leggi [come Scatti misura la distanza e valuta il segnale](docs/MISURA.md).

L’app salva sul telefono soltanto le tracce degli scatti conclusi.
Quando apri il riepilogo, OpenStreetMap riceve la richiesta della zona visualizzata.
Senza rete puoi ancora consultare tempi e tracce. Puoi eliminare la serie dal riepilogo.

## Progetto

- [Piano e criteri di prova](docs/PIANO.md)
- [Compilazione, test e firma dell’APK](docs/SVILUPPO.md)
- [Orchestratore e tre agenti](AGENTS.md)
- [Contratti tra i componenti](docs/CONTRATTI.md)
