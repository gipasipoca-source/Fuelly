# Fuel for my BMW
App Android con i prezzi dei carburanti in Italia e l'interfaccia di [Voltly](https://github.com/gipasipoca-source/Voltly).

- Il distributore più economico vicino a te o attorno a un comune, con media della zona e risparmio su un pieno
- Benzina, gasolio, HVO, GPL e metano; self o servito; ordine per prezzo o distanza
- Preferiti in cima alla prima schermata
- Storico dei prezzi (fino a 180 giorni) per l'Italia e per ogni distributore
- Medie per regione e per marca
- Mappa con i prezzi, il preferito in evidenza e il più economico in verde
- Con una BMW collegata: litri, autonomia, foto e posizione dell'auto e consiglio su quando fare il pieno, anche con una notifica di Android (l'auto si controlla circa ogni ora, anche con l'app chiusa)
- Consumo reale, costo al km, registro dei rifornimenti (stimati dalle letture, si correggono a mano); nella pagina principale scadenze, portiere, finestrini, cofano e portellone
- L'auto parla quando la tocchi, con una voce che carichi tu: un .zip di MP3 con i nomi elencati in `Voice.java`. Resta sul telefono, nel progetto non c'è nessuna registrazione
- Widget per la schermata Home con auto, litri, consiglio e distributore
- Temi automatico, chiaro, scuro, Amoled e dinamico; lingua automatica, italiana o inglese

## Dati
I prezzi arrivano dai [dati aperti del MIMIT](https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-prezzi-praticati-e-anagrafica-degli-impianti) (licenza IODL 2.0), pubblicati una volta al giorno. L'app li controlla circa ogni 12 ore in secondo piano, quando si apre e con "Aggiorna adesso". Il Ministero pubblica solo l'ultimo giorno: lo storico cresce sul telefono, un giorno alla volta, da quando si installa l'app.

Posizione, preferiti e storico restano sul telefono. L'app si collega a mimit.gov.it, a OpenStreetMap quando apri la mappa (che così riceve la zona che guardi), a Open-Meteo e aviationweather.gov se scegli uno sfondo automatico (ricevono solo una posizione arrotondata a circa 10 km) e, se colleghi l'auto, a BMW.

## BMW
Usa il servizio ufficiale BMW CarData, in sola lettura. In My BMW, sezione BMW CarData, crea un client e accendi "Richiedi accesso all'API CarData"; poi incolla il Client ID in Dettagli e conferma il codice sulla pagina di BMW. Client ID, chiavi di accesso e telaio stanno solo sul telefono e non vanno mai messi nel repository.

Il consiglio guarda carburante rimasto, km al giorno e media dei prezzi negli ultimi 7 giorni: non è una previsione.

## Installare e aggiornare
L'APK è tra le [Release](https://github.com/gipasipoca-source/Fuelly/releases). Poi ci pensa l'app: controlla le Release di questo repository, avvisa quando ce n'è una nuova, la scarica, verifica che abbia la stessa firma e la passa ad Android, che chiede conferma.

## Compilare
A ogni push su `main` o `app-fuelly`, GitHub Actions ("Fuelly APK") prova i calcoli e crea l'APK. Con i segreti `KEYSTORE_B64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD` l'APK ha la firma definitiva e, se la versione è nuova, esce una Release con le novità di `NOVITA.md`. Senza segreti esce solo un APK di prova. La chiave di firma non va mai nel repository.

## Licenza
Tutti i diritti riservati, vedi [LICENSE](LICENSE). Librerie e dati di terzi hanno le loro licenze: vedi [THIRD_PARTY.md](THIRD_PARTY.md).
