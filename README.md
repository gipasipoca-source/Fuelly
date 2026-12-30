# Fuelly
App Android con i prezzi dei carburanti in Italia e l'interfaccia di [Voltly](https://github.com/gipasipoca-source/Voltly).

- Il distributore più economico vicino a te o attorno a un comune, con media della zona e risparmio su un pieno
- Benzina, gasolio, HVO, GPL e metano; self o servito; ordine per prezzo o distanza
- Preferiti in cima alla prima schermata
- Storico dei prezzi (fino a 180 giorni) per l'Italia e per ogni distributore
- Medie per regione e per marca
- Temi automatico, chiaro, scuro, Amoled e dinamico; lingua automatica, italiana o inglese

## Dati
I prezzi arrivano dai [dati aperti del MIMIT](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti) (licenza IODL 2.0), pubblicati una volta al giorno. L'app li controlla circa ogni 12 ore in secondo piano, quando si apre e con "Aggiorna adesso". Il Ministero pubblica solo l'ultimo giorno: lo storico cresce sul telefono, un giorno alla volta, da quando si installa l'app.

Posizione, preferiti e storico restano sul telefono. L'unica connessione è verso mimit.gov.it.

## Compilare
A ogni push, GitHub Actions ("Fuelly APK") prova i calcoli e crea l'APK. Quello di prova ha una firma diversa a ogni compilazione, quindi per aggiornarlo va disinstallato. Con i segreti `KEYSTORE_B64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD` (gli stessi di Voltly) si ottiene anche l'APK firmato, che si aggiorna senza perdere i dati.

## Licenza
GNU GPL-3.0, come Voltly.
