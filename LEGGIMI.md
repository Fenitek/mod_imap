# iMindMap 10 Mod v5

La v5 corregge un errore durante il passaggio alla scrittura in un ramo. Il componente grafico poteva trovare assente il riquadro usato per ridisegnare il controllo di selezione. In quel caso la mod usa la geometria di base del ramo. Il launcher porta inoltre il limite Java da 350 a 768 MiB, poiché lo storico di iMindMap registra esaurimenti della memoria durante il ridisegno.

Se l’interfaccia tarda almeno quattro secondi a rispondere, la mod crea `blocchi-ui.log` accanto al launcher. Il file registra durata, chiamate del thread grafico, eventuale thread che detiene il blocco e memoria Java. Raccoglie fino a tre istantanee per blocco e fino a otto blocchi per avvio. Il file rimane locale e contiene i nomi delle funzioni, senza registrare i tasti premuti o il contenuto delle mappe. Se la pausa ricompare, conserva questo file prima di un’altra prova.

## Interfaccia

In **File → Nuovo**, quando la finestra è stretta o bassa, **Inizia** resta sopra il contenuto scorrevole. Per **Mind Map** compare anche **Sfoglia**. I due pulsanti eseguono i comandi originali della vista attiva, usando lo stile e l’immagine centrale selezionati. Per raggiungere le altre opzioni puoi scorrere il pannello.

Le icone rapide in alto a sinistra seguono il fattore UI. A **1.5**, le icone da 15 pixel vengono disegnate a **23 pixel**. La barra del titolo di Windows rende disponibili i comandi di affiancamento del sistema quando Snap è attivo.

## Avvio

1. Estrai tutto lo ZIP in una cartella scrivibile.
2. Salva le mappe e chiudi iMindMap se è aperto.
3. Apri **Avvia iMindMap Mod.exe** nella cartella estratta.

**Apri → Computer** (oppure **Ctrl+O** / **Ctrl+Maiusc+O**) apre la finestra di selezione di Windows, in cui puoi scegliere una o più mappe insieme (Ctrl/Maiusc+clic). Ogni file viene aperto nella stessa finestra di iMindMap, con il comando di importazione originale; eventuali errori vengono elencati alla fine.

Usa **F8** per Pulisci, **Alt+Invio** per Adatta a schermo e **Ctrl+Maiusc+P** per Esporta tutto PDF. Il comando PDF è disponibile anche dal menu File.

## Impostazioni

- `scala-ui.txt` contiene **1.5**, lo stesso valore trovato nella v3. Puoi usare valori da **1.0** a **3.0**.
- `barra-windows.txt` contiene **true**. Impostalo su **false** per tornare alla barra del titolo di iMindMap.

Riavvia la mod dopo aver cambiato un’impostazione. Per usare l’installazione originale, apri il tuo collegamento abituale dopo aver chiuso la mod.

## Verifica

I test con la Java 8 inclusa hanno riprodotto la stessa eccezione sul componente originale e verificato 1.000 calcoli di ridisegno con la correzione attiva. Una prova con il thread grafico fermato artificialmente ha verificato la traccia e il tempo di ripresa. Sono passati anche i test dei pulsanti per le finestre strette, del PDF e delle scorciatoie. La durata effettiva del blocco in una sessione completa di iMindMap resta da verificare.

I sorgenti sono in `src/` e i test in `tests/`. Per ricompilare, esegui `python build.py --work PERCORSO` con una cartella di lavoro dedicata e scrivibile. `build.py` usa il JDK e la Java 8 inclusa in iMindMap. I percorsi sono personalizzabili con `--jdk` e `--java8`.
