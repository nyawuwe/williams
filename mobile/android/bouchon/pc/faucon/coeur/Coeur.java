package pc.faucon.coeur;

/**
 * BOUCHON pour compiler l'interface avant que le cœur Go soit construit. La vraie classe est générée par
 * gomobile (coeur/, -javapkg pc.faucon) et arrive par l'archive .aar ; ce fichier n'entre jamais dans l'APK.
 * Toutes les méthodes sont statiques et BLOQUANTES : à appeler hors du fil principal. Format : CONTRAT.md.
 */
public abstract class Coeur {
    private Coeur() {}
    public static String demarrer(String dossier, String cleHex) { return ""; }
    public static String etat() { return "{\"appaire\":false,\"connecte\":false,\"numero\":\"\",\"appareil\":-1,\"rejeu\":false}"; }
    public static String appairer(String numero) { return "{\"erreur\":\"bouchon\"}"; }
    public static String attendre(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } return ""; }
    public static String fil(long avantMs, long limite) { return "[]"; }
    public static String envoyer(String texte, String citeId) { return "{\"erreur\":\"bouchon\"}"; }
    public static String envoyerFichier(String chemin, String mime, String legende, String citeId) { return "{\"erreur\":\"bouchon\"}"; }
    public static String reagir(String id, String emoji) { return "{\"erreur\":\"bouchon\"}"; }
    public static String transferer(String id, String prefixe, String texte) { return "{\"erreur\":\"bouchon\"}"; }
    public static String media(String id) { return "{\"erreur\":\"bouchon\"}"; }
    public static String historique(long nombre) { return "{\"erreur\":\"bouchon\"}"; }
    public static String rejouer(String chemin) { return "{\"erreur\":\"bouchon\"}"; }
    public static void arreter() {}
    public static String oublier() { return ""; }
}
