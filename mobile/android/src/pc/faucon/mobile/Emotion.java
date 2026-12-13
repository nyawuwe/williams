package pc.faucon.mobile;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Émotion des réponses (3.0.9). Seule source de vérité de la consigne qui termine un message écrit à un agent, de
 * son retrait à l'affichage, et de la lecture de la ligne « émotion : X, geste : Y » qui termine une réponse.
 * Le texte qui part se compose ici, au même endroit que le préfixe du destinataire (PontWilliams.prefixe) ; le
 * classement des messages (Agents.Classeur) retire ensuite la consigne et la ligne d'émotion de ce qui s'affiche :
 * bulle, citation, aperçu de l'agent, notification. Java pur, sans classe Android : l'essai
 * essais/verifier_emotion_largeur.mjs le compile et l'exerce sur le poste.
 */
final class Emotion {
    /** Sentiments et gestes de Williams (demarrage.js, EMOTIONS et ACTIONS) : l'essai vérifie qu'ils concordent. */
    static final String CONSIGNE = "(Williams : termine ta réponse par une ligne « émotion : X, geste : Y », X parmi "
            + "calme, chaleureux, ecoute, curieux, surpris, colere, abattu, ravi, pensif ; Y parmi saluer, oui, non, clin, rire, aucun.)";
    /** Début reconnu au retrait : une consigne d'une version antérieure ou postérieure se retire aussi. */
    private static final String TETE = "(Williams : termine ta réponse par";
    /**
     * Sur la ligne sans accents, ni majuscules, ni gras ou italique WhatsApp, espaces insécables changées en espaces :
     * signes ou emoji avant, puis « emotion : X », puis « geste : Y » facultatif après une virgule, un point-virgule ou
     * un point, ponctuation après. X et Y font un ou deux mots (« ravi », « en colere », « a l'ecoute »).
     */
    private static final String VALEUR = "(\\p{L}[\\p{L}']*(?: \\p{L}[\\p{L}']*)?)";
    private static final Pattern LIGNE = Pattern.compile("[^\\p{L}\\p{N}]*emotion\\s*:\\s*" + VALEUR + "\\s*"
            + "(?:[,;.]?\\s*geste\\s*:\\s*" + VALEUR + "\\s*)?[^\\p{L}\\p{N}]*");

    /**
     * Les sentiments de Williams, clés et libellés de demarrage.js (EMOTIONS), sans accents ni majuscules : l'essai
     * vérifie qu'ils concordent. Une ligne « émotion : X » ne se retire que si X en est un : « Émotion : OK »,
     * « Émotion : désactivée » ou « Émotion : non testée » sont du texte et restent affichées.
     */
    static final Set<String> SENTIMENTS = Set.of("calme", "chaleureux", "ecoute", "a l'ecoute", "curieux", "surpris",
            "colere", "en colere", "abattu", "ravi", "pensif");
    /**
     * Mots qu'un agent écrit à la place d'un sentiment de la liste (3.0.10) : « ravie », « joyeux », « neutre »
     * restaient affichés et Williams ne jouait rien. Chacun mène à une clé d'EMOTIONS de demarrage.js (l'essai le
     * vérifie) ; SENTIMENTS reste la liste de la consigne.
     */
    static final Map<String, String> SYNONYMES = Map.ofEntries(Map.entry("ravie", "ravi"), Map.entry("joyeux", "ravi"),
            Map.entry("joyeuse", "ravi"), Map.entry("heureux", "ravi"), Map.entry("heureuse", "ravi"),
            Map.entry("neutre", "calme"), Map.entry("sereine", "calme"), Map.entry("serein", "calme"),
            Map.entry("chaleureuse", "chaleureux"), Map.entry("curieuse", "curieux"), Map.entry("surprise", "surpris"),
            Map.entry("abattue", "abattu"), Map.entry("triste", "abattu"), Map.entry("pensive", "pensif"), Map.entry("attentif", "ecoute"), Map.entry("attentive", "ecoute"));
    /** Longueur à laquelle le cœur coupe le texte d'une citation (coeur.go, extrait(t, 300)), en caractères Unicode. */
    private static final int CITATION = 300;

    private Emotion() { }

    /**
     * Le texte qui part. La consigne n'est ajoutée qu'à un texte écrit par Kevin (message, légende d'une pièce) et
     * adressé à un agent (préfixe techlead ou agy), quand l'interrupteur « Émotion » est actif : jamais à une note, ni
     * à un message sans destinataire, ni à un message vocal ou une pièce sans légende (aucun texte).
     */
    static String composer(String prefixe, String texte, boolean active) {
        boolean pourAgent = !prefixe.trim().isEmpty() && !texte.trim().isEmpty();
        return prefixe + texte + (active && pourAgent ? "\n" + CONSIGNE : "");
    }

    /**
     * Le message de Kevin sans sa consigne finale, blancs de fin ignorés. Retire aussi une dernière ligne qui n'est
     * qu'un début de la consigne, de 10 caractères au moins ; dans une citation coupée par le cœur (citation), tout
     * début, dès « ( ».
     */
    static String sansConsigne(String corps) {
        return sansConsigne(corps, false);
    }

    private static String sansConsigne(String corps, boolean coupee) {
        String c = rstrip(corps);
        int i = c.lastIndexOf('\n');
        String fin = c.substring(i + 1).trim();
        boolean debut = CONSIGNE.startsWith(fin) && (fin.length() >= 10 || coupee && fin.startsWith("("));
        if (!fin.startsWith(TETE) && !debut) return corps;
        return i < 0 ? "" : rstrip(c.substring(0, i));
    }

    /**
     * La dernière ligne d'une réponse, blancs de fin ignorés, si elle a la forme « émotion : X » ou « émotion : X,
     * geste : Y » (accents et majuscules indifférents, espaces libres, emoji ou signe avant) et que X est un sentiment
     * de Williams : { réponse sans la ligne, X, Y ou null }, valeurs sans accents ni majuscules. Y n'est pas vérifié :
     * Williams ignore un geste inconnu. Sans cette ligne : null.
     */
    static String[] lire(String corps) {
        corps = rstrip(corps);   // une réponse qui finit par un saut de ligne garde sa ligne d'émotion en dernier
        int i = corps.lastIndexOf('\n');
        Matcher m = LIGNE.matcher(nu(corps.substring(i + 1)));
        if (!m.matches()) return null;
        String x = SENTIMENTS.contains(m.group(1)) ? m.group(1) : SYNONYMES.get(m.group(1));
        if (x == null) return null;
        return new String[]{i < 0 ? "" : rstrip(corps.substring(0, i)), x, m.group(2)};
    }

    private static String nu(String ligne) {
        return Normalizer.normalize(ligne, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replaceAll("[\\u00a0\\u2007\\u202f]", " ").replaceAll("[*_~]", "")
                .replace('’', '\'').toLowerCase(Locale.ROOT).trim();
    }

    /**
     * Dans une citation coupée par le cœur, une dernière ligne qui n'est qu'un début de ligne d'émotion (« Émotion : ra »,
     * « Émo ») : le sentiment ne peut plus se lire, la ligne ne s'affiche pas non plus (3.0.10).
     */
    private static String sansDebutEmotion(String t) {
        String c = rstrip(t);
        int i = c.lastIndexOf('\n');
        String fin = nu(c.substring(i + 1)).replaceFirst("^[^\\p{L}\\p{N}]+", "");
        boolean debut = fin.length() >= 3 && "emotion".startsWith(fin) || fin.matches("emotion\\s*:.{0,60}");
        if (!debut) return t;
        return i < 0 ? "" : rstrip(c.substring(0, i));
    }

    /**
     * Ce qui part d'un transfert, ou s'affiche d'un message transféré : sans ligne d'émotion ni consigne. Le résultat
     * est un début du texte (le cœur le vérifie, Transferer).
     */
    static String retirer(String t) {
        String[] e = lire(t);
        return sansConsigne(e != null ? e[0] : t);
    }

    /**
     * Le texte d'une citation hors du fil chargé, que le cœur coupe à 300 caractères : sans ligne d'émotion ni
     * consigne, même entamée (« (Will », « ( »).
     */
    static String citation(String t) {
        String[] e = lire(t);
        boolean coupee = t.codePointCount(0, t.length()) >= CITATION;
        String r = e != null ? e[0] : coupee ? sansDebutEmotion(t) : t;
        return rstrip(sansConsigne(r, coupee));
    }

    private static String rstrip(String s) {
        int n = s.length();
        while (n > 0 && Character.isWhitespace(s.charAt(n - 1))) n--;
        return s.substring(0, n);
    }
}
