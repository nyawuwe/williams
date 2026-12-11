package pc.faucon.mobile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Nombres, tailles, durées et heures à la française, comme le relevé HTML (compagnon/releve.py) : virgule
 * décimale, milliers et unités séparés par une espace insécable, arrondi au plus proche avec la moitié vers le
 * haut (comme Faucon), heures locales HH:mm. Java pur, sans Android : essayé hors du téléphone (essais/PcEssai).
 * Une valeur absente (NaN) ou infinie donne une chaîne vide, jamais une exception.
 */
final class PcTexte {
    private PcTexte() {}

    static final String NB = "\u00a0";
    static final double GO = 1024d * 1024 * 1024, MO = 1024d * 1024;
    private static final String[] JOURS = {"lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"};
    private static final String[] JOURS_COURTS = {"lun.", "mar.", "mer.", "jeu.", "ven.", "sam.", "dim."};
    private static final String[] MOIS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août",
            "septembre", "octobre", "novembre", "décembre"};

    static boolean ok(double x) {
        return !Double.isNaN(x) && !Double.isInfinite(x);
    }

    static String nombre(double x) {
        return nombre(x, 0);
    }

    static String nombre(double x, int dec) {
        if (!ok(x)) return "";
        BigDecimal b = BigDecimal.valueOf(x).setScale(dec, RoundingMode.HALF_UP);
        String s = b.abs().toPlainString();
        int point = s.indexOf('.');
        String entier = point < 0 ? s : s.substring(0, point);
        StringBuilder out = new StringBuilder(b.signum() < 0 ? "\u2212" : "");
        for (int i = 0; i < entier.length(); i++) {
            if (i > 0 && (entier.length() - i) % 3 == 0) out.append(NB);
            out.append(entier.charAt(i));
        }
        if (point >= 0) out.append(',').append(s, point + 1, s.length());
        return out.toString();
    }

    static String go(double octets) {
        return ok(octets) ? nombre(octets / GO, 1) + NB + "Go" : "";
    }

    static String goMo(double mo) {
        return ok(mo) ? nombre(mo / 1024, 1) + NB + "Go" : "";
    }

    static String taille(double octets) {
        if (!ok(octets)) return "";
        if (octets >= GO) return go(octets);
        if (octets >= MO) return nombre(octets / MO) + NB + "Mo";
        return nombre(octets / 1024) + NB + "Ko";
    }

    static String pct(double v) {
        return pct(v, 0);
    }

    static String pct(double v, int dec) {
        return ok(v) ? nombre(v, dec) + NB + "%" : "";
    }

    /** Comme Faucon : 45 min, 23 h 07, 2 j 3 h. */
    static String duree(double secondes) {
        if (!ok(secondes)) return "";
        long m = Math.round(Math.max(0, secondes) / 60);
        if (m < 60) return m + NB + "min";
        long h = m / 60, r = m % 60;
        if (h >= 24) return h / 24 + NB + "j" + (h % 24 != 0 ? NB + h % 24 + NB + "h" : "");
        return r != 0 ? h + NB + "h" + NB + deux(r) : h + NB + "h";
    }

    /** null hors des dates plausibles : rien ne peut lever plus loin. */
    private static ZonedDateTime local(double ts) {
        if (!ok(ts) || Math.abs(ts) > 1e11) return null;
        return Instant.ofEpochSecond((long) Math.floor(ts)).atZone(ZoneId.systemDefault());
    }

    private static String deux(long v) {
        return (v < 10 ? "0" : "") + v;
    }

    static String heure(double ts) {
        ZonedDateTime z = local(ts);
        return z == null ? "" : deux(z.getHour()) + ":" + deux(z.getMinute());
    }

    static String jourLong(double ts) {
        ZonedDateTime z = local(ts);
        if (z == null) return "";
        int j = z.getDayOfMonth();
        return JOURS[z.getDayOfWeek().getValue() - 1] + " " + (j == 1 ? "1er" : String.valueOf(j)) + " "
                + MOIS[z.getMonthValue() - 1];
    }

    static String jourCourt(double ts) {
        ZonedDateTime z = local(ts);
        return z == null ? "" : JOURS_COURTS[z.getDayOfWeek().getValue() - 1] + " " + z.getDayOfMonth();
    }

    /** Minuit local du jour de ts, en secondes. */
    static double minuit(double ts) {
        ZonedDateTime z = local(ts);
        return z == null ? Double.NaN : z.toLocalDate().atStartOfDay(z.getZone()).toEpochSecond();
    }

    /** Écart entre deux graduations d'une courbe qui va de x0 à x1 (secondes). */
    static double pasGraduation(double x0, double x1) {
        double e = x1 - x0;
        return e <= 3 * 3600 ? 1800 : e <= 8 * 3600 ? 3600 : e <= 16 * 3600 ? 7200 : e <= 30 * 3600 ? 14400 : 86400;
    }

    /** Instants des graduations, calés sur les heures rondes du jour local ; 64 au plus. */
    static double[] graduations(double x0, double x1, double pas) {
        double base = minuit(x0);
        if (!ok(base) || !(x1 > x0) || !(pas > 0)) return new double[0];
        double t = base + Math.ceil((x0 - base) / pas) * pas;
        int n = (int) Math.max(0, Math.min(64, Math.floor((x1 + 1 - t) / pas) + 1));
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = t + i * pas;
        return out;
    }

    /** « 4 h », « 4 h 30 », « 24 h » pour le minuit qui ferme la courbe, « sam. 28 » pour un pas d'un jour. */
    static String graduation(double t, double pas, double x0, double x1) {
        ZonedDateTime z = local(t);
        if (z == null) return "";
        if (pas >= 86400) return jourCourt(t);
        if (z.getHour() == 0 && z.getMinute() == 0 && t >= x1 - 1 && t > x0) return "24" + NB + "h";
        return z.getHour() + NB + "h" + (z.getMinute() != 0 ? NB + deux(z.getMinute()) : "");
    }

    /** Texte venu du PC : blancs réduits, sans caractère de contrôle ni invisible, sans tiret cadratin, borné. */
    static String propre(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").replaceAll("[\\p{Cc}\\p{Cf}]", "").replace('\u2014', '\u2013').trim();
        if (t.length() <= 600) return t;
        int fin = Character.isHighSurrogate(t.charAt(599)) ? 599 : 600;
        return t.substring(0, fin);
    }
}
