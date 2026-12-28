# Segui Carte: progetto

**Scopo.** App Android personale che segue i prezzi di carte scelte su CardTrader, avvisa quando salgono o scendono e li riassume in un widget nella Home.

## Approcci
- **A. Tutto nell'app Android (scelto dall'utente).** Nessun server; il telefono controlla, notifica e conserva i dati. Limiti: niente uso da computer, il risparmio batteria può ritardare i controlli.
- **B. Sito + app per il widget.** Più regolare e visibile dal computer, ma richiede server, password e Telegram.

## Comportamento concordato
- Aggiunta: ricerca per nome in tutte le edizioni, scelta della versione dalle immagini (o gioco → edizione → carta) → lingua, solo CT Zero, condizione minima, foil, soglia.
- Prezzo seguito: offerta più bassa che rispetta le scelte. Controllo ogni ora circa.
- Notifica Android quando il prezzo cambia di almeno la soglia (5%, modificabile per carta) rispetto all'ultimo avviso, o al primo prezzo visto.
- Nessuna offerta: "non disponibile", mai un calo di prezzo.
- Widget ridimensionabile: totale, salite, scese, ora dell'ultimo aggiornamento, carte con le variazioni maggiori; tocco sulla riga → dettaglio; ⟳ → aggiorna.
- Codice CardTrader solo sul telefono, escluso dai backup.
- Installazione da APK, fuori dal Play Store.

## Scelte del costruttore
- Variazione mostrata in lista e widget: rispetto a 7 giorni fa (o al primo prezzo). Usare la base degli avvisi l'azzererebbe dopo ogni notifica.
- Escluse le offerte di venditori in vacanza, gradate, a lotti, alterate o firmate: falserebbero il minimo.
- Lingua e foil inviati anche all'API, per ricevere meno dati (verificato: per singola carta non c'è il limite di 25 offerte); CT Zero e condizione si filtrano sul telefono.
- Un errore di rete non modifica prezzi, storico o avvisi. Codice rifiutato (401/403): messaggio visibile in app e widget.
- Cambio di valuta: la base riparte, nessun avviso.
- Per cambiare filtri si rimuove e si riaggiunge la carta; la soglia si modifica.

## Non obiettivi
Acquisti, vendite, sincronizzazione tra dispositivi, Play Store, iPhone.
