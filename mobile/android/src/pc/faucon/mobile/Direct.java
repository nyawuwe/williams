package pc.faucon.mobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liaison directe avec la passerelle du PC (compagnon/passerelle.py), par Tailscale, en Java pur.
 *
 * Seules deux cibles sont admises : un nom en « .ts.net » et une adresse IPv4 de 100.64.0.0/10. Un nom doit en plus
 * se résoudre dans 100.64.0.0/10 : un nom qui mènerait hors du réseau Tailscale est refusé avant toute connexion.
 * Le manifeste n'autorise le clair que vers « *.ts.net » (res/xml/reseau.xml) ; ce client, sur socket nue, applique
 * lui-même la même règle, et le repli par l'adresse 100.x en dépend. Connexion 8 s, lecture 15 s, 8 Mo au plus.
 *
 * Le lien passe souvent par un relais Tailscale en Europe : chaque connexion neuve coûte un aller-retour de plus.
 * Un GET garde donc sa connexion ouverte pour le suivant (moins de 20 s d'inactivité, la passerelle ferme à 30 s),
 * et le nom résolu est gardé 10 min. Une connexion gardée qui a cédé est remplacée une fois par une neuve : un GET
 * n'a pas d'effet, le renvoyer est sans risque. Un POST part toujours sur une connexion neuve et n'est jamais renvoyé.
 */
final class Direct {
    private Direct() {}

    static final int PORT = 47322;
    static final int CONNEXION_MS = 8_000, LECTURE_MS = 15_000;
    private static final long REPOS_MAX_MS = 20_000L, RESOLU_MS = 600_000L;
    /** Un POST attend Faucon : un arrêt patiente 8 s qu'une fenêtre se ferme, et la passerelle relaie en 15 s au plus. */
    static final int LECTURE_POST_MS = 20_000;

    /** La requête est partie, la réponse a manqué : la renvoyer referait peut-être l'action. */
    static final class Envoyee extends IOException {
        Envoyee(IOException cause) {
            super(cause.getMessage(), cause);
        }
    }
    private static final int MAX = 8 << 20;
    /**
     * Étiquette du techlead du poste en tête d'un message : « [<texte> techlead] », 40 caractères au plus entre les
     * crochets. L'agent est le dernier mot ; le texte qui le précède n'est pas fixé.
     */
    static final Pattern TECHLEAD = Pattern.compile("\\[(?=[^\\]\\n]{1,40}\\])[^\\]\\n]+ techlead\\] ");
    /** Début de la réponse « Faucon lien » du PC. */
    static final Pattern DEBUT_LIEN = Pattern.compile(TECHLEAD.pattern() + "Faucon lien : ");
    private static final Pattern LIEN = Pattern.compile(
            DEBUT_LIEN.pattern() + "(\\S+) (\\S+) ([23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8})\\s*");
    private static final Pattern NOM = Pattern.compile("(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+ts\\.net");
    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final Pattern CHEMIN = Pattern.compile("/[A-Za-z0-9_\\-./?=&%]*");

    /** Durée du dernier échange réussi, en millisecondes (0 : aucun encore). */
    static volatile long latence;
    /** Chemin annoncé par la passerelle : « direct » ou « relais xxx » ; null s'il est inconnu. */
    static volatile String chemin;
    private static final Pattern CHEMIN_TAILSCALE = Pattern.compile("direct|relais [a-z0-9-]{1,16}");

    // connexion GET gardée ouverte, et noms déjà résolus (l'accès est sérialisé par la classe)
    private static Socket garde;
    private static String gardeCle;
    private static long gardeDepuis;
    private static final Map<String, InetAddress> RESOLUS = new HashMap<>();
    private static final Map<String, Long> RESOLUS_DEPUIS = new HashMap<>();

    /** « relais par, 420 ms », « direct, 80 ms », ou vide tant que rien n'est mesuré. */
    static String detail() {
        long l = latence;
        String c = chemin;
        if (l <= 0) return c != null ? c : "";
        return (c != null ? c + ", " : "") + l + " ms";
    }

    static final class Reponse {
        final int code;
        final byte[] corps;
        /** la passerelle accepte de garder la connexion ouverte */
        boolean garder;

        Reponse(int code, byte[] corps) {
            this.code = code;
            this.corps = corps;
        }

        String texte() {
            return new String(corps, StandardCharsets.UTF_8);
        }
    }

    static boolean nomValide(String nom) {
        return nom != null && NOM.matcher(nom).matches();
    }

    /** Adresse IPv4 écrite en clair, dans 100.64.0.0/10 (100.64.0.0 à 100.127.255.255). */
    static boolean adresseTailscale(String ip) {
        if (ip == null) return false;
        Matcher m = IPV4.matcher(ip);
        if (!m.matches()) return false;
        for (int i = 1; i <= 4; i++) {
            String g = m.group(i);
            if (Integer.parseInt(g) > 255 || (g.length() > 1 && g.charAt(0) == '0')) return false;
        }
        return Integer.parseInt(m.group(1)) == 100 && (Integer.parseInt(m.group(2)) & 0xC0) == 64;
    }

    static boolean dansTailscale(InetAddress a) {
        return a instanceof Inet4Address && adresseTailscale(a.getHostAddress());
    }

    /** DEBUT_LIEN suivi de « nom.ts.net 100.x.y.z CODE » : {nom, adresse, code}, ou null. */
    static String[] lireLien(String texte) {
        if (texte == null) return null;
        Matcher m = LIEN.matcher(texte.trim());
        if (!m.matches()) return null;
        String nom = m.group(1).toLowerCase(Locale.ROOT), ip = m.group(2);
        if (!nomValide(nom) || !adresseTailscale(ip)) return null;
        return new String[]{nom, ip, m.group(3)};
    }

    /** Sur un fil d'arrière-plan : essaie le nom, puis l'adresse 100.x si le nom ne répond pas, jamais après l'envoi. */
    static Reponse appeler(String nom, String ip, String methode, String chemin, String jeton, byte[] corps)
            throws IOException {
        IOException premiere = null;
        if (nomValide(nom)) {
            try {
                return requete(nom, methode, chemin, jeton, corps);
            } catch (Envoyee e) {
                throw e;
            } catch (IOException e) {
                premiere = e;
            }
        }
        if (adresseTailscale(ip)) return requete(ip, methode, chemin, jeton, corps);
        throw premiere != null ? premiere : new IOException("adresse du PC invalide");
    }

    static Reponse requete(String hote, String methode, String chemin, String jeton, byte[] corps) throws IOException {
        InetAddress cible;
        if (adresseTailscale(hote)) {
            cible = InetAddress.getByName(hote);       // écrite en clair : aucune résolution
        } else if (nomValide(hote)) {
            cible = resoudre(hote);
        } else {
            throw new IOException("adresse du PC refusée");
        }
        return echanger(cible, PORT, hote, methode, chemin, jeton, corps);
    }

    /** Le nom en .ts.net, résolu dans 100.64.0.0/10, gardé 10 min : pas de requête DNS à chaque relevé. */
    private static synchronized InetAddress resoudre(String nom) throws IOException {
        Long depuis = RESOLUS_DEPUIS.get(nom);
        if (depuis != null && System.currentTimeMillis() - depuis < RESOLU_MS) return RESOLUS.get(nom);
        for (InetAddress a : InetAddress.getAllByName(nom)) {
            if (dansTailscale(a)) {
                RESOLUS.put(nom, a);
                RESOLUS_DEPUIS.put(nom, System.currentTimeMillis());
                return a;
            }
        }
        throw new IOException("le nom du PC ne mène pas au réseau Tailscale");
    }

    /**
     * HTTP/1.1 ; la passerelle répond toujours avec Content-Length. Un GET demande à garder la connexion et réutilise
     * celle du GET précédent quand elle est encore fraîche ; un POST part seul sur une connexion neuve.
     */
    static synchronized Reponse echanger(InetAddress cible, int port, String hote, String methode, String chemin,
                                         String jeton, byte[] corps) throws IOException {
        if (!("GET".equals(methode) || "POST".equals(methode)) || chemin == null || !CHEMIN.matcher(chemin).matches()) {
            throw new IOException("requête refusée");
        }
        if (jeton != null && !jeton.matches("[0-9a-f]{64}")) throw new IOException("jeton invalide");
        boolean get = "GET".equals(methode);
        StringBuilder h = new StringBuilder(methode).append(' ').append(chemin).append(" HTTP/1.1\r\n")
                .append("Host: ").append(hote).append(':').append(PORT).append("\r\n")
                .append(get ? "Connection: keep-alive\r\n" : "Connection: close\r\n")
                .append("Accept: application/json\r\n");
        if (jeton != null) h.append("Authorization: Bearer ").append(jeton).append("\r\n");
        if (!get) {
            byte[] c = corps != null ? corps : new byte[0];
            h.append("Content-Type: application/json; charset=utf-8\r\nContent-Length: ").append(c.length).append("\r\n");
            corps = c;
        }
        h.append("\r\n");
        ByteArrayOutputStream envoi = new ByteArrayOutputStream();
        envoi.write(h.toString().getBytes(StandardCharsets.UTF_8));
        if (!get) envoi.write(corps);
        byte[] octets = envoi.toByteArray();
        String cle = cible.getHostAddress() + ':' + port;
        long debut = System.currentTimeMillis();
        Socket s = garde;
        garde = null;
        if (s != null && !(get && cle.equals(gardeCle) && debut - gardeDepuis < REPOS_MAX_MS)) {
            fermer(s);
            s = null;
        }
        if (s != null) {
            try {
                return finir(s, cle, get, debut, envoyerLire(s, octets));
            } catch (IOException e) {
                fermer(s);
                // fermée par la passerelle entre-temps : l'échec tombe tout de suite, une reprise sur une connexion
                // neuve suffit ; une attente épuisée veut dire un PC lent, pas une connexion périmée : pas de reprise
                if (System.currentTimeMillis() - debut > 2_000L) throw e;
                debut = System.currentTimeMillis();
            }
        }
        s = new Socket();
        try {
            s.connect(new InetSocketAddress(cible, port), CONNEXION_MS);
            s.setSoTimeout(get ? LECTURE_MS : LECTURE_POST_MS);
            OutputStream o = s.getOutputStream();
            o.write(octets);   // un seul envoi : en-têtes et corps ensemble
            o.flush();
        } catch (IOException e) {
            fermer(s);
            throw e;
        }
        Reponse r;
        try {
            r = lire(s.getInputStream());
        } catch (IOException e) {
            fermer(s);
            throw new Envoyee(e);
        }
        return finir(s, cle, get, debut, r);
    }

    private static Reponse envoyerLire(Socket s, byte[] octets) throws IOException {
        OutputStream o = s.getOutputStream();
        o.write(octets);
        o.flush();
        return lire(s.getInputStream());
    }

    private static Reponse finir(Socket s, String cle, boolean get, long debut, Reponse r) {
        long fin = System.currentTimeMillis();
        latence = Math.max(1, fin - debut);
        if (get && r.garder) {
            garde = s;
            gardeCle = cle;
            gardeDepuis = fin;
        } else {
            fermer(s);
        }
        return r;
    }

    private static void fermer(Socket s) {
        try {
            s.close();
        } catch (IOException e) {
            // rien à faire
        }
    }

    private static Reponse lire(InputStream in) throws IOException {
        String statut = ligne(in);
        String[] morceaux = statut.split(" ", 3);
        if (morceaux.length < 2 || !morceaux[0].startsWith("HTTP/1.")) throw new IOException("réponse inattendue du PC");
        int code;
        try {
            code = Integer.parseInt(morceaux[1]);
        } catch (NumberFormatException e) {
            throw new IOException("réponse inattendue du PC");
        }
        long longueur = -1;
        boolean fermeture = false;
        for (String l = ligne(in); !l.isEmpty(); l = ligne(in)) {
            int i = l.indexOf(':');
            if (i <= 0) continue;
            String nom = l.substring(0, i).trim(), valeur = l.substring(i + 1).trim();
            if (nom.equalsIgnoreCase("Content-Length")) {
                try {
                    longueur = Long.parseLong(valeur);
                } catch (NumberFormatException e) {
                    throw new IOException("réponse inattendue du PC");
                }
            } else if (nom.equalsIgnoreCase("Connection")) {
                fermeture = !valeur.equalsIgnoreCase("keep-alive");
            } else if (nom.equalsIgnoreCase("X-Faucon-Chemin")) {
                String c = valeur.toLowerCase(Locale.ROOT);
                if (CHEMIN_TAILSCALE.matcher(c).matches()) chemin = c;
            }
        }
        if (longueur > MAX) throw new IOException("réponse du PC trop lourde");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[16 * 1024];
        int n;
        while ((longueur < 0 || out.size() < longueur)
                && (n = in.read(b, 0, longueur < 0 ? b.length : (int) Math.min(b.length, longueur - out.size()))) > 0) {
            out.write(b, 0, n);
            if (out.size() > MAX) throw new IOException("réponse du PC trop lourde");
        }
        if (longueur >= 0 && out.size() < longueur) throw new IOException("réponse du PC incomplète");
        Reponse r = new Reponse(code, out.toByteArray());
        r.garder = longueur >= 0 && !fermeture;   // sans longueur annoncée, la fin du corps est la fermeture
        return r;
    }

    private static String ligne(InputStream in) throws IOException {
        ByteArrayOutputStream l = new ByteArrayOutputStream();
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) throw new IOException("réponse du PC interrompue");
            if (l.size() > 8192) throw new IOException("réponse inattendue du PC");
            if (c != '\r') l.write(c);
        }
        return new String(l.toByteArray(), StandardCharsets.ISO_8859_1);
    }
}
