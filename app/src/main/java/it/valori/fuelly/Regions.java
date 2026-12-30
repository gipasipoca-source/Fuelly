package it.valori.fuelly;

import java.util.HashMap;
import java.util.Map;

/** Sigla della provincia → regione. */
final class Regions {
    private static final Map<String, String> MAP = new HashMap<>();

    private static void add(String region, String provinces) {
        for (String p : provinces.split(" ")) MAP.put(p, region);
    }

    static {
        add("Abruzzo", "AQ CH PE TE");
        add("Basilicata", "MT PZ");
        add("Calabria", "CS CZ KR RC VV");
        add("Campania", "AV BN CE NA SA");
        add("Emilia-Romagna", "BO FC FE MO PC PR RA RE RN");
        add("Friuli-Venezia Giulia", "GO PN TS UD");
        add("Lazio", "FR LT RI RM VT");
        add("Liguria", "GE IM SP SV");
        add("Lombardia", "BG BS CO CR LC LO MB MI MN PV SO VA");
        add("Marche", "AN AP FM MC PU");
        add("Molise", "CB IS");
        add("Piemonte", "AL AT BI CN NO TO VB VC");
        add("Puglia", "BA BR BT FG LE TA");
        add("Sardegna", "CA CI NU OG OR OT SS SU VS");
        add("Sicilia", "AG CL CT EN ME PA RG SR TP");
        add("Toscana", "AR FI GR LI LU MS PI PO PT SI");
        add("Trentino-Alto Adige", "BZ TN");
        add("Umbria", "PG TR");
        add("Valle d'Aosta", "AO");
        add("Veneto", "BL PD RO TV VE VI VR");
    }

    private Regions() {
    }

    /** Null se la sigla non è conosciuta. */
    static String of(String province) {
        return MAP.get(province);
    }
}
