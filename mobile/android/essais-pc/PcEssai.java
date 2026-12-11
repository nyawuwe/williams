package pc.faucon.mobile;

import java.util.TimeZone;

/**
 * Essai hors Android de PcTexte (Java pur), sur le fuseau du PC et du téléphone de Kevin (Africa/Lome, UTC+0).
 *   javac -encoding UTF-8 -d <dossier> src/pc/faucon/mobile/PcTexte.java essais-pc/PcEssai.java
 *   java -cp <dossier> pc.faucon.mobile.PcEssai
 * Sortie attendue, en dernière ligne : « essai PcTexte : ok ».
 */
final class PcEssai {
    private static final String NB = PcTexte.NB;
    private static int vus;

    private static void egal(String attendu, String obtenu) {
        vus++;
        if (!attendu.equals(obtenu)) throw new AssertionError("attendu [" + attendu + "], obtenu [" + obtenu + "]");
    }

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Lome"));
        double minuit28 = 1795824000;  // samedi 28/11/2026 00:00 à Lomé : stats.jour.debut de l'exemple

        egal("1" + NB + "234,5", PcTexte.nombre(1234.5, 1));
        egal("9", PcTexte.nombre(8.5));                    // moitié vers le haut, comme Faucon
        egal("2,68", PcTexte.nombre(2.675, 2));            // l'écriture décimale courte, pas le binaire
        egal("\u22122", PcTexte.nombre(-1.5));
        egal("0", PcTexte.nombre(-0.4));                   // pas de « −0 »
        egal("1" + NB + "000" + NB + "000", PcTexte.nombre(999999.6));
        egal("", PcTexte.nombre(Double.NaN));
        egal("30,9" + NB + "Go", PcTexte.go(33209249792d)); // memoire.totale de l'exemple
        egal("26,6" + NB + "Go", PcTexte.goMo(27215));      // stats.jour.resume.ram_peak
        egal("6" + NB + "Mo", PcTexte.taille(6061193));     // corbeille
        egal("48,2" + NB + "Go", PcTexte.taille(51772489728d));
        egal("12" + NB + "Ko", PcTexte.taille(12345));
        egal("63" + NB + "%", PcTexte.pct(63.31497101468759));
        egal("0,1" + NB + "%", PcTexte.pct(0.1, 1));
        egal("", PcTexte.pct(Double.NaN));
        egal("45" + NB + "min", PcTexte.duree(45 * 60));
        egal("0" + NB + "min", PcTexte.duree(-5));
        egal("1" + NB + "h", PcTexte.duree(3600));
        egal("23" + NB + "h" + NB + "07", PcTexte.duree(23 * 3600 + 7 * 60));
        egal("1" + NB + "j" + NB + "7" + NB + "h", PcTexte.duree(115125.062)); // allume_depuis
        egal("2" + NB + "j", PcTexte.duree(2 * 86400));
        egal("00:00", PcTexte.heure(minuit28));
        egal("08:20", PcTexte.heure(1795854034.271685));    // releve de l'exemple
        egal("samedi 28 novembre", PcTexte.jourLong(minuit28));
        egal("mardi 1er décembre", PcTexte.jourLong(minuit28 + 3 * 86400));
        egal("sam. 28", PcTexte.jourCourt(minuit28 + 3600));
        egal("", PcTexte.heure(Double.NaN));
        egal("", PcTexte.heure(1e300));
        egal(String.valueOf(minuit28), String.valueOf(PcTexte.minuit(minuit28 + 50000)));

        // journée de l'exemple : de 00:00 à 09:00, une graduation toutes les deux heures
        double x1 = minuit28 + 9 * 3600, pas = PcTexte.pasGraduation(minuit28, x1);
        egal("7200.0", String.valueOf(pas));
        StringBuilder g = new StringBuilder();
        for (double t : PcTexte.graduations(minuit28, x1, pas)) g.append(PcTexte.graduation(t, pas, minuit28, x1)).append('|');
        egal(("0 h|2 h|4 h|6 h|8 h|").replace(" ", NB), g.toString());
        // fin de journée : le dernier minuit s'écrit 24 h
        double a0 = minuit28 + 20 * 3600 + 1200, a1 = minuit28 + 86400, p2 = PcTexte.pasGraduation(a0, a1);
        g.setLength(0);
        for (double t : PcTexte.graduations(a0, a1, p2)) g.append(PcTexte.graduation(t, p2, a0, a1)).append('|');
        egal(("21 h|22 h|23 h|24 h|").replace(" ", NB), g.toString());
        egal("4" + NB + "h" + NB + "30", PcTexte.graduation(minuit28 + 4.5 * 3600, 1800, minuit28, x1));
        egal("0", String.valueOf(PcTexte.graduations(Double.NaN, x1, pas).length));
        egal("0", String.valueOf(PcTexte.graduations(x1, minuit28, pas).length));

        egal("a\u2013b c", PcTexte.propre("  a\u2014b\u200b \n\t c "));
        egal("", PcTexte.propre(null));
        egal("600", String.valueOf(PcTexte.propre(new String(new char[900]).replace('\0', 'x')).length()));
        System.out.println(vus + " vérifications");
        System.out.println("essai PcTexte : ok");
    }
}
