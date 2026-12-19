# Orchestratore di Scatti

La sessione principale coordina il lavoro nella repository.
Leggi [il piano](docs/PIANO.md) e [i contratti](docs/CONTRATTI.md).
Confronta la richiesta con i test esistenti prima di modificare il comportamento.

## Divisione del lavoro

Mantieni le modifiche locali in un solo ambito quando bastano a risolvere la richiesta.
Per attività indipendenti in più ambiti, assegna in parallelo i ruoli pertinenti.

| Ruolo | File di competenza | Risultato da verificare |
| --- | --- | --- |
| [cronometro](.codex/agents/cronometro.toml) | Motore e test in `core/src` | Tempi, distanze e segnali su tracce simulate |
| [interfaccia](.codex/agents/interfaccia.toml) | Schermate e test Compose nei package `ui` | Interazioni e accessibilità su schermi diversi |
| [mappa](.codex/agents/mappa.toml) | Cartografia e test nei package `map` | Tracce selezionabili con e senza rete |

L’orchestratore mantiene i modelli condivisi, il servizio Android, l’audio e la persistenza.
Concorda i cambiamenti dei contratti prima di assegnare file dipendenti a ruoli diversi.
Comunica a ogni agente gli obiettivi, i file assegnati e i casi da provare.
Assegna un emulatore diverso a ciascuna prova simultanea. Specifica sempre il seriale nei comandi ADB.

## Integrazione

1. Raccogli modifiche, prove eseguite e dubbi da ogni agente.
2. Controlla il diff e integra le modifiche senza sovrascrivere il lavoro altrui.
3. Esegui `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleRelease`.
4. Prova le modifiche Android su un emulatore. Distingui sempre i risultati simulati dalle prove all’aperto.
5. Verifica che il testo condiviso escluda coordinate e tracce.
6. Tieni chiavi, password, allenamenti personali e percorsi reali fuori dalla repository.
7. Pubblica una versione soltanto quando la richiesta include la pubblicazione.
