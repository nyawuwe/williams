package pc.faucon.mobile;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Essai hors Android de Direct (Java pur) : cibles admises, réponse « faucon lien », échange HTTP avec une fausse
 * passerelle sur 127.0.0.1 (appel direct d'echanger, qui ne vérifie pas l'adresse : requete le fait avant).
 *   javac -encoding UTF-8 -d <dossier> src/pc/faucon/mobile/Direct.java essais-pc/DirectEssai.java
 *   java -cp <dossier> pc.faucon.mobile.DirectEssai
 * Sortie attendue, en dernière ligne : « essai Direct : ok ».
 */
final class DirectEssai {
    private static int vus;
    /** Réponse « Faucon lien » du PC : l'étiquette du poste n'est pas fixée, seul compte l'agent, techlead. */
    private static final String LIEN = "[Poste techlead] Faucon lien : ";

    private static void vrai(boolean b, String quoi) {
        vus++;
        if (!b) throw new AssertionError(quoi);
    }

    public static void main(String[] args) throws Exception {
        vrai(Direct.adresseTailscale("100.64.0.1"), "100.64.0.1");
        vrai(Direct.adresseTailscale("100.127.255.254"), "100.127.255.254");
        vrai(Direct.adresseTailscale("100.101.0.1"), "adresse du PC");
        for (String non : new String[]{"100.63.255.255", "100.128.0.1", "10.0.0.1", "192.168.1.2", "127.0.0.1",
                "100.064.0.1", "100.64.0.256", "100.64.0", "pc.ts.net", "", null}) {
            vrai(!Direct.adresseTailscale(non), "refusée : " + non);
        }
        vrai(Direct.nomValide("pc-exemple.tail0000.ts.net"), "nom MagicDNS");
        for (String non : new String[]{"ts.net", "pc.ts.net.evil.com", "pc.exemple.net", "PC.TAIL.TS.NET", "a b.ts.net",
                "-pc.tail.ts.net", "100.101.0.1", null}) {
            vrai(!Direct.nomValide(non), "nom refusé : " + non);
        }

        String[] l = Direct.lireLien(LIEN + "pc-exemple.tail0000.ts.net 100.101.0.1 AB23CD45");
        vrai(l != null && l[0].equals("pc-exemple.tail0000.ts.net") && l[1].equals("100.101.0.1")
                && l[2].equals("AB23CD45"), "réponse lien lue");
        vrai(Direct.lireLien(LIEN + "pc.exemple.com 100.101.0.1 AB23CD45") == null, "nom hors ts.net");
        vrai(Direct.lireLien(LIEN + "pc.tail.ts.net 192.168.1.2 AB23CD45") == null, "adresse hors Tailscale");
        vrai(Direct.lireLien(LIEN + "pc.tail.ts.net 100.101.0.1 AB23CD4") == null, "code court");
        vrai(Direct.lireLien("faucon lien") == null, "la demande n'est pas une réponse");
        String fin = "pc-exemple.tail0000.ts.net 100.101.0.1 AB23CD45";
        vrai(Direct.lireLien("[Autre poste techlead] Faucon lien : " + fin) != null, "étiquette du poste quelconque");
        vrai(Direct.lireLien("[Poste agy] Faucon lien : " + fin) == null, "agent autre que techlead");
        vrai(Direct.lireLien("[techlead] Faucon lien : " + fin) == null, "étiquette sans texte avant l'agent");
        vrai(Direct.lireLien("[Poste techlead, relève] Faucon lien : " + fin) == null, "relève : agent autre");
        vrai(Direct.lireLien("[" + "x".repeat(31) + " techlead] Faucon lien : " + fin) != null, "étiquette de 40 caractères");
        vrai(Direct.lireLien("[" + "x".repeat(32) + " techlead] Faucon lien : " + fin) == null, "étiquette de 41 caractères");
        vrai(Direct.DEBUT_LIEN.matcher(LIEN + fin).lookingAt(), "début de la réponse lien");
        vrai(!Direct.DEBUT_LIEN.matcher("[Poste techlead] Faucon : relevé").lookingAt(), "autre réponse du techlead");
        java.util.regex.Matcher et = Direct.TECHLEAD.matcher("[Poste techlead] Tailscale est arrêté.");
        vrai(et.lookingAt() && et.end() == "[Poste techlead] ".length(), "réponse du techlead et sa fin d'étiquette");
        vrai(!Direct.TECHLEAD.matcher("Poste techlead : Tailscale").lookingAt(), "sans crochets");

        try {
            Direct.requete("127.0.0.1", "GET", "/api/status", null, null);
            vrai(false, "127.0.0.1 doit être refusée");
        } catch (java.io.IOException attendu) {
            vus++;
        }

        try (ServerSocket srv = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            final String[] recu = new String[1];
            Thread t = new Thread(() -> {
                try (Socket s = srv.accept()) {
                    InputStream in = s.getInputStream();
                    byte[] b = new byte[4096];
                    int n = in.read(b);
                    recu[0] = new String(b, 0, n, StandardCharsets.UTF_8);
                    byte[] corps = "{\"ok\":true,\"message\":\"Arrêté.\"}".getBytes(StandardCharsets.UTF_8);
                    OutputStream o = s.getOutputStream();
                    o.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + corps.length
                            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                    o.write(corps);
                } catch (Exception e) {
                    recu[0] = "erreur " + e;
                }
            });
            t.start();
            String jeton = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
            Direct.Reponse r = Direct.echanger(InetAddress.getByName("127.0.0.1"), srv.getLocalPort(), "pc.tail.ts.net",
                    "POST", "/api/action", jeton, "{\"kind\":\"rescan\"}".getBytes(StandardCharsets.UTF_8));
            t.join(5000);
            vrai(r.code == 200 && r.texte().contains("Arrêté."), "réponse lue : " + r.code + " " + r.texte());
            vrai(recu[0].startsWith("POST /api/action HTTP/1.1\r\n"), "ligne de requête");
            vrai(recu[0].contains("Host: pc.tail.ts.net:47322\r\n"), "hôte");
            vrai(recu[0].contains("Authorization: Bearer " + jeton + "\r\n"), "jeton d'appareil");
            vrai(recu[0].endsWith("\r\n\r\n{\"kind\":\"rescan\"}"), "corps");
        }
        try {
            Direct.echanger(InetAddress.getByName("127.0.0.1"), 1, "pc.tail.ts.net", "GET", "/api/status\r\nX: 1", null, null);
            vrai(false, "chemin avec retour à la ligne refusé");
        } catch (java.io.IOException attendu) {
            vus++;
        }
        // requête partie, connexion fermée sans réponse : Envoyee, que appeler ne renvoie jamais à l'autre adresse
        try (ServerSocket srv = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread t = new Thread(() -> {
                try (java.net.Socket s = srv.accept()) {
                    s.getInputStream().read(new byte[4096]);
                } catch (java.io.IOException e) {
                    // fin de l'essai
                }
            });
            t.start();
            try {
                Direct.echanger(InetAddress.getByName("127.0.0.1"), srv.getLocalPort(), "pc.tail.ts.net", "POST",
                        "/api/action", null, "{\"kind\":\"stop\",\"key\":\"x\"}".getBytes(StandardCharsets.UTF_8));
                vrai(false, "réponse absente : erreur attendue");
            } catch (Direct.Envoyee attendu) {
                vus++;
            }
            t.join(5000);
        }
        int libre;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            libre = s.getLocalPort();
        }
        try {
            Direct.echanger(InetAddress.getByName("127.0.0.1"), libre, "pc.tail.ts.net", "POST", "/api/action", null, null);
            vrai(false, "connexion refusée : erreur attendue");
        } catch (Direct.Envoyee e) {
            vrai(false, "rien n'est parti : ce n'est pas un envoi");
        } catch (java.io.IOException attendu) {
            vus++;
        }
        // connexion gardée : deux GET sur une seule connexion ; puis la passerelle la ferme, le GET suivant reprend
        // une seule fois sur une neuve ; un POST part toujours sur une neuve
        try (ServerSocket srv = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            final int[] connexions = {0};
            final int[] parConnexion = {2, 1, 1};   // la 1re sert deux requêtes puis ferme, les suivantes une
            Thread t = new Thread(() -> {
                try {
                    for (int k = 0; k < 3; k++) {
                        try (Socket s = srv.accept()) {
                            connexions[0]++;
                            InputStream in = s.getInputStream();
                            OutputStream o = s.getOutputStream();
                            for (int q = 0; q < parConnexion[k]; q++) {
                                StringBuilder req = new StringBuilder();
                                while (!req.toString().endsWith("\r\n\r\n")) {
                                    int c = in.read();
                                    if (c < 0) break;
                                    req.append((char) c);
                                }
                                if (req.toString().startsWith("POST")) {
                                    int n = Integer.parseInt(req.toString().replaceAll("(?s).*Content-Length: (\\d+).*", "$1"));
                                    for (int i = 0; i < n; i++) in.read();
                                }
                                boolean garde = req.toString().contains("Connection: keep-alive") && q + 1 < parConnexion[k];
                                byte[] corps = ("{\"n\":" + connexions[0] + "}").getBytes(StandardCharsets.UTF_8);
                                o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + corps.length + "\r\nX-Faucon-Chemin: relais par"
                                        + "\r\nConnection: " + (garde || k == 0 ? "keep-alive" : "close")
                                        + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                                o.write(corps);
                                o.flush();
                            }
                        }
                    }
                } catch (Exception e) {
                    // fin de l'essai
                }
            });
            t.start();
            InetAddress lo = InetAddress.getByName("127.0.0.1");
            int port = srv.getLocalPort();
            Direct.Reponse a = Direct.echanger(lo, port, "pc.tail.ts.net", "GET", "/etat", null, null);
            Direct.Reponse b = Direct.echanger(lo, port, "pc.tail.ts.net", "GET", "/etat", null, null);
            vrai(a.texte().equals("{\"n\":1}") && b.texte().equals("{\"n\":1}"), "deux GET, une connexion : " + b.texte());
            vrai("relais par".equals(Direct.chemin) && Direct.latence > 0, "chemin et latence relevés");
            vrai(Direct.detail().startsWith("relais par, "), "détail : " + Direct.detail());
            // la 1re connexion a annoncé keep-alive puis fermé : le GET suivant échoue dessus et reprend sur une neuve
            Direct.Reponse c = Direct.echanger(lo, port, "pc.tail.ts.net", "GET", "/etat", null, null);
            vrai(c.texte().equals("{\"n\":2}"), "reprise sur une connexion neuve : " + c.texte());
            Direct.Reponse d = Direct.echanger(lo, port, "pc.tail.ts.net", "POST", "/api/action", null,
                    "{}".getBytes(StandardCharsets.UTF_8));
            vrai(d.texte().equals("{\"n\":3}"), "POST sur une connexion neuve : " + d.texte());
            t.join(5000);
            vrai(connexions[0] == 3, "trois connexions en tout : " + connexions[0]);
        }
        System.out.println(vus + " vérifications");
        System.out.println("essai Direct : ok");
    }
}
