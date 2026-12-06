# iMindMap 10 Mod

Estensione non ufficiale per **iMindMap 10** su Windows. Si aggancia all'applicazione originale come agente Java, senza modificare l'installazione né il comportamento della licenza, e aggiunge scorciatoie, esportazione PDF multipla, scala dell'interfaccia e alcune correzioni di stabilità.

Versione attuale: **v7**. Le note di rilascio dettagliate sono in [LEGGIMI.md](LEGGIMI.md), le scelte di interfaccia in [DESIGN.md](DESIGN.md).

## Funzionalità

- **Scorciatoie**: **F8** per Pulisci, **Alt+Invio** per Adatta a schermo, **Ctrl+Maiusc+P** per Esporta tutto PDF.
- **Esporta tutto PDF** (anche dal menu File): esporta le mappe aperte in un unico PDF, nell'ordine scelto, con avanzamento e possibilità di annullare.
- **Apertura multipla**: **Apri → Computer**, **Ctrl+O** o **Ctrl+Maiusc+O** aprono la finestra di selezione di Windows per scegliere più mappe insieme.
- **Mappe centrate all'apertura**: aprendo molte mappe insieme, iMindMap a volte le mostrava spostate su un'area vuota (tutto bianco). Ora ogni mappa, la prima volta che diventa visibile e ha finito di caricarsi, viene centrata sull'idea centrale se era fuori posto. Le mappe già spostate a mano non vengono toccate.
- **Mappe da Esplora risorse**: se la mod è già aperta, avviare di nuovo `Avvia iMindMap Mod.exe` con una o più mappe (doppio clic con *Apri con → Avvia iMindMap Mod.exe*, oppure selezione multipla + Invio) le apre nella finestra esistente invece di mostrare un errore. Senza mappe porta in primo piano la finestra.
- **Scala dell'interfaccia** da 1.0 a 3.0 (font, icone, dimensioni dei controlli).
- **Barra del titolo di Windows**, con affiancamento Snap e comandi di sistema.
- **File → Nuovo in finestre strette**: i pulsanti **Inizia** e **Sfoglia** restano visibili e il resto del pannello scorre.
- **Nessun blocco per la licenza**: iMindMap verifica le licenze in rete ogni pochi minuti tenendo bloccato l'editor finché il server (ormai irraggiungibile) non risponde, anche più di un minuto. Ora, mentre la verifica è in corso, l'editor usa l'ultima risposta già ottenuta; la verifica e la licenza restano quelle originali.
- **Finestra di stampa**: segue anche lei il fattore di scala, quindi i controlli non risultano più schiacciati; le finestre più alte dello schermo vengono ridotte all'area visibile.
- **Stampa orizzontale su PDF**: la Java 8 di iMindMap stampa l'orizzontale ruotando il disegno su un foglio verticale. Su carta va bene (si gira il foglio), ma con **Microsoft Print to PDF** o un'altra stampante PDF la mappa usciva girata di 90°. Ora, con una stampante PDF e la pagina orizzontale, la mod chiede dove salvare e scrive il PDF da sé, con pagine orizzontali e grafica vettoriale. Le stampanti fisiche e le pagine verticali non cambiano.
- **Stabilità**: trascinamento dei rami e Taglia/Copia/Incolla (anche con Ctrl+X/C/V) funzionano come nell'originale; correzione dell'errore di ridisegno durante la scrittura nei rami e limite di memoria Java portato a 768 MiB.
- **Diagnostica dei blocchi**: se l'interfaccia resta ferma per almeno 4 secondi, viene scritto `blocchi-ui.log` accanto al launcher. Il file resta locale e non contiene tasti premuti né il contenuto delle mappe.

## Requisiti

- Windows con **iMindMap 10** installato in `C:\Program Files (x86)\ThinkBuzan\iMindMap 10` (serve la Java 8 inclusa).
- Una licenza valida di iMindMap 10: la mod non la sostituisce.

## Installazione e avvio

1. Scarica il repository (o lo ZIP) in una cartella scrivibile.
2. Salva le mappe e chiudi iMindMap se è aperto.
3. Fai doppio clic su **`Avvia iMindMap Mod.exe`**: non serve altro. Il file deve restare nella stessa cartella di `imindmap-mod.jar`.

Per tornare all'applicazione originale, chiudi la mod e usa il collegamento abituale di iMindMap.

## Impostazioni

Sono file di testo accanto al launcher; riavvia la mod dopo averli modificati.

| File | Valore predefinito | Significato |
| --- | --- | --- |
| `scala-ui.txt` | `1.5` | Fattore di scala dell'interfaccia, da `1.0` a `3.0` |
| `barra-windows.txt` | `true` | `false` ripristina la barra del titolo di iMindMap |

## Compilazione

Servono Python 3, un JDK (predefinito `C:\Program Files\Java\jdk-23`) e il compilatore C# di .NET Framework 4, presente in Windows.

```powershell
python build.py --work C:\percorso\cartella-di-lavoro
```

Lo script compila i sorgenti Java per Java 8 usando la `rt.jar` di iMindMap, crea `imindmap-mod.jar` e ricompila `Avvia iMindMap Mod.exe`. Con `--jdk` e `--java8` puoi indicare percorsi diversi. Non avvia iMindMap.

## Struttura

```
src/Launcher.cs     launcher Windows: controlli, impostazioni e avvio di javaw con l'agente
src/mod/            agente Java (Bootstrap, Agent, scala UI, export PDF, correzioni)
tests/              test Java e C# e verifica dei PDF (verify_pdf.py)
build.py            script di compilazione
manifest.mf         manifest dell'agente (Premain-Class: mod.Bootstrap)
```

## Avvertenze

Progetto non affiliato a ThinkBuzan né a OpenGenius. Usalo a tuo rischio e salva sempre le mappe prima di avviare o chiudere la mod.
