package it.valori.fuelly;

import java.time.LocalDate;

/** Il titolo scherzoso del consiglio: una frase diversa ogni giorno, la stessa nell'app, nel widget e nella notifica. Il consiglio chiaro è scritto sotto. */
final class Phrase {
    private static final String[][] IT = {
            {"Tranquillo, si viaggia!", "Il benzinaio può aspettare", "Serbatoio felice", "Oggi il portafoglio riposa",
                    "Goditi la strada, c'è tempo", "Benzina ce n'è, avanti così", "La pompa? Un'altra volta", "Tutto sotto controllo", "Io sto bene, tu guida", "Ancora niente sete, grazie"},
            {"Oggi si fa l'affare!", "Prezzo ghiotto, approfittane",
                    "Il portafoglio ringrazia", "Profumo di risparmio", "A questi prezzi si entra!", "Pieno oggi, sorriso domani", "A questo prezzo si brinda", "Quasi un regalo, quasi", "Colpo di fortuna alla pompa", "Oggi la sosta conviene"},
            {"Ho sete!", "Qui si va a spinta…", "Benzinaio, arrivo!",
                    "Sono a secco, aiuto!", "Un goccetto, per favore", "Scarpe comode? Meglio di sì", "Vedo solo distributori ovunque", "Riserva di coraggio finita", "Prossima fermata: la pompa", "La spia non è un addobbo"},
            {"Pieno di energia!", "Pancia piena, si parte!", "Il benzinaio? Mai sentito",
                    "Sazio e contento", "Km a volontà", "Dove mi porti di bello?", "Oggi niente file alla pompa", "Autonomia da vendere", "Ho benzina e voglia di curve", "Per ora sono a posto, grazie"},
            {"Mi sta venendo sete…", "Una sosta è nell'aria",
                    "Un occhio ai prezzi, dai", "Tra poco si beve", "Comincio a guardare le pompe", "Non è urgente, ma pensaci", "Languorino in arrivo", "Il benzinaio ci aspetta", "Con calma, ma non troppa", "Un sorso non guasterebbe"},
            {"Pieno come un uovo!", "Si va fino al mare?", "Pieno fatto, che soddisfazione", "Prossima fermata: ovunque",
                    "Non ci sta più una goccia", "Lancetta tutta su, che vista!", "Scegli tu la strada", "Serbatoio pieno, testa leggera", "Weekend? Io sono pronto", "Fino all'orlo e ritorno"}},
            EN = {
            {"Easy, we're cruising!", "The pump can wait", "Happy tank", "Your wallet rests today",
                    "No rush, enjoy the road", "Plenty left, carry on", "The pump? Some other time", "Everything under control", "I'm fine, you drive", "Not thirsty yet, thanks"},
            {"Today's a bargain!", "Tasty price, grab it",
                    "Your wallet says thanks", "I smell savings", "Good price, pull in!", "Fill up today, smile tomorrow", "At this price I'll drink up", "Almost a gift. Almost", "Lucky day at the pump", "The market's treat, nearly"},
            {"I'm thirsty!", "Ready to push?", "Gas station, here I come!",
                    "Running dry, help!", "Just a drop, please", "Comfy shoes on? Just in case", "I see pumps everywhere", "My reserve of courage is gone", "Next stop: the pump", "That light isn't decoration"},
            {"Full of energy!", "Belly full, let's roll!", "Gas station? Never heard of it",
                    "Fed and happy", "Miles and miles to go", "Where are you taking me?", "No queue at the pump today", "Range to spare", "Fuelled up and craving curves", "All good for now, thanks"},
            {"Getting thirsty…", "A pit stop is in the air",
                    "Keep an eye on prices", "Drinks soon?", "I'm starting to notice pumps", "Not urgent, but think about it", "Feeling a bit peckish", "The pump is expecting us", "Take it easy, but not too easy", "A sip wouldn't hurt"},
            {"Filled to the brim!", "Road trip to the sea?", "Full tank, what a feeling", "Next stop: anywhere",
                    "Not one more drop fits", "Needle right up, what a view!", "You pick the road", "Full tank, light heart", "Weekend away? I'm ready", "To the brim and back"}};

    private Phrase() {
    }

    /** I gruppi: "wait", "good", "now", "full", "soon" (i codici di Advice) e "brim", il pieno appena fatto. */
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
            case "brim":
                return p[5];
            default:
                return p[0];
        }
    }

    static String of(String code, double part, boolean it, LocalDate day) {
        String[] p = all("full".equals(code) && part >= 0.95 ? "brim" : code, it);
        return p[(int) Math.floorMod(day.toEpochDay(), (long) p.length)];
    }
}
