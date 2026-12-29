# Segui Carte

App Android che segue i prezzi delle carte su CardTrader, avvisa quando cambiano e li riassume in un widget.

## Uso
1. Installa l'APK e incolla il codice di accesso API che trovi nelle impostazioni del profilo CardTrader.
2. **Aggiungi carta**: cerca il nome (in inglese), scegli la versione dalle immagini, poi lingua, CT Zero, condizione minima, foil e soglia di avviso.
3. Tieni premuto sulla Home → Widget → **Segui Carte**.

## Regole
- I prezzi accanto alle immagini sono i minimi in qualsiasi lingua, condizione e finitura; quello seguito dipende dai filtri scelti dopo.
- La prima ricerca in un gioco scarica l'elenco delle sue carte (per Magic circa 12 MB e un minuto); poi, a ogni apertura della ricerca, le espansioni nuove si aggiungono da sole. Le 30 più recenti si ricontrollano ogni giorno, le altre ogni mese.
- Il prezzo seguito è l'offerta più bassa che rispetta i filtri. Sono escluse quelle gradate, a lotti, alterate, firmate o di venditori in vacanza.
- L'avviso scatta quando il prezzo si sposta della soglia rispetto all'ultimo avviso (o al primo prezzo visto).
- La percentuale in lista e widget confronta il prezzo con quello di 7 giorni fa, o con il primo registrato.
- Il controllo gira circa ogni ora; il risparmio batteria di Android può ritardarlo.

## Sviluppo
Servono JDK 17+ e Android SDK 36 (`ANDROID_HOME`).

    ./gradlew :app:testDebugUnitTest   # test; schermate in app/build/screens
    ./gradlew :app:assembleRelease     # APK; firmato se sono impostate le variabili sotto

`SEGUICARTE_KEYSTORE` e `SEGUICARTE_KEYSTORE_PASSWORD` indicano la chiave di firma, che non va mai nel repository.
Gli aggiornamenti devono usare la stessa chiave, altrimenti Android chiede di disinstallare l'app e si perde la lista.

Il codice di accesso CardTrader e la chiave di firma non vanno mai caricati qui: il repository è pubblico.

Carattere: Barlow Semi Condensed, licenza SIL OFL (`docs/licenses/Barlow-OFL.txt`).
