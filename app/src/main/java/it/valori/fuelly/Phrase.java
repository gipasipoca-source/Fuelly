package it.valori.fuelly;

import java.time.LocalDate;

/** Il titolo scherzoso del consiglio: una frase diversa ogni giorno, la stessa nell'app, nel widget e nella notifica. Il consiglio chiaro è scritto sotto. */
final class Phrase {
    private static final String[][] IT = {
            {"Tranquillo, si viaggia!", "Il benzinaio può aspettare", "Serbatoio felice", "Oggi il portafoglio riposa"},
            {"Oggi si fa l'affare!", "Prezzo ghiotto, approfittane"},
            {"Ho sete!", "Qui si va a spinta…", "Benzinaio, arrivo!"},
            {"Pieno di energia!", "Pancia piena, si parte!", "Il benzinaio? Mai sentito"},
            {"Mi sta venendo sete…", "Una sosta è nell'aria"}},
            EN = {
            {"Easy, we're cruising!", "The pump can wait", "Happy tank", "Your wallet rests today"},
            {"Today's a bargain!", "Tasty price, grab it"},
            {"I'm thirsty!", "Ready to push?", "Gas station, here I come!"},
            {"Full of energy!", "Belly full, let's roll!", "Gas station? Never heard of it"},
            {"Getting thirsty…", "A pit stop is in the air"}};

    private Phrase() {
    }

    /** I gruppi: "wait", "good", "now", "full", "soon" (i codici di Advice). */
    static String[] all(String code, boolean it) {
        String[][] p = it ? IT : EN;
        switch (code) {
            case "good":
                return p[1];
            case "now":
                return p[2];
            case "full":
                return p[3];
            case "soon":
                return p[4];
            default:
                return p[0];
        }
    }

    static String of(String code, boolean it, LocalDate day) {
        String[] p = all(code, it);
        return p[(int) Math.floorMod(day.toEpochDay(), (long) p.length)];
    }
}
