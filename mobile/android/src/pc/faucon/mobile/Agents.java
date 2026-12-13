package pc.faucon.mobile;

import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classement des messages par agent : port fidèle de charger() (compagnon/conversation.py : INDICATIF, APPEL, AGY,
 * RECU, FIXES, _agent_indicatif, _style_du_poste, sujet) et de groupe_famille() (compagnon/application.py).
 * Les expressions gardent la sémantique de Python 3 : classes de caractères Unicode, casse ignorée en Unicode.
 * Deux ajustements pour le téléphone : un message « local » (envoyé depuis l'application) est toujours de Kevin ;
 * la règle des identifiants en 3EB0 ne vaut que pour un message non local venu d'un appareil connecté
 * (appareil != 0, le téléphone de Kevin étant l'appareil 0). La boîte d'envoi du PC n'existe pas ici : une pièce
 * nommée qui n'a pas un nom généré par le pont tient lieu de pièce « du poste ».
 */
final class Agents {
    private Agents() {}

    // Sur Android (ICU), \w, \d, \s et \b suivent déjà Unicode, comme re en Python ; UNICODE_CHARACTER_CLASS y lève une exception.
    private static final int U = 0;
    private static final int I = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | U;

    /** Le poste n'écrit dans ce fil que depuis le 30/10/2026 (00:00 UTC) : avant, tout est de Kevin. */
    static final long DEBUT_POSTE = 1793318400000L;

    /**
     * Étiquette du poste en tête d'un message : « [<texte> <agent>] ». Le premier mot (20 caractères au plus) est
     * l'étiquette commune du poste, aucune n'est écrite ici ; la suite (40 caractères au plus) nomme l'agent
     * (agentIndicatif), et le premier mot seul est une session sans nom. « [agy] » et « [garde du poste…] » s'écrivent
     * sans premier mot.
     */
    // Limite connue : toute étiquette en tête d'un message venu d'un autre appareil compte, même tapée à la main
    // (« [Urgent] ») ; retenir le premier mot du poste si ces faux positifs gênent.
    static final Pattern INDICATIF = Pattern.compile(
            "\\s*\\[(agy|garde du poste[^\\]\\n]{0,30}|\\p{L}[\\p{L}\\p{N}_-]{1,19}(?:[ ,][^\\]\\n]{1,40})?)\\]\\s*", I);
    /** Agent « Prime » : une heure tient lieu de nom (« 14h05 »). */
    static final Pattern PRIME = Pattern.compile("\\d{1,2}h\\d{2}", U);
    /** Mot d'appel de Kevin (teachlead, tech lead, teachkead, teachleas...), repris de veille_whatsapp.py. */
    static final Pattern APPEL = Pattern.compile("\\W*t[eé]a?[ck]{1,2}h?[\\s-]*[lk]\\w{1,3}[ds]\\b[\\s,;:.!-]*", I);
    static final Pattern AGY = Pattern.compile("\\W*agy\\b[\\s,;:.!-]*", I);
    static final Pattern RECU = Pattern.compile("re[çc]u\\b", I);
    static final Pattern NOM_GENERE = Pattern.compile("(image|video|audio|sticker|document)_\\d{8}_\\d{6}_", U);
    static final Pattern LIEN = Pattern.compile("https?://[^\\s<>\"'«»]+", U);
    private static final Pattern HEURE = Pattern.compile("\\d{1,2}\\s?[h:]\\s?\\d{2}|\\b\\d{1,2}\\s?h\\b", U);
    private static final Pattern DATE = Pattern.compile("\\d{1,2}/\\d{1,2}", U);
    private static final Pattern MOTIFS_DIESE = Pattern.compile("(?:^|\\n)#\\w+(?: #\\w+)*$", U);
    private static final Pattern SUJET = Pattern.compile("([^\\n:]{2,60}?)\\s*:(?=\\s)", U);
    private static final Pattern PARENTHESE_OUVERTE = Pattern.compile("\\s*\\([^)]*$", U);
    private static final Pattern PARENTHESE_FINALE = Pattern.compile("\\s*\\([^)]*\\)$", U);
    private static final Pattern DATE_FINALE = Pattern.compile("\\s+(?:du|le|au)\\s+\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?$", U);
    private static final Pattern COMPTEUR = Pattern.compile("^\\(?\\d+/\\d+\\)?\\s*|\\s*\\(?\\d+/\\d+\\)?$", U);
    private static final Pattern LIAISON = Pattern.compile("\\s+(?:du|le|au|de|des)$", U);
    private static final Pattern MOT = Pattern.compile("[\\w-]+'?", U);
    private static final Pattern PONCTUATION = Pattern.compile("[.;!?](?:\\s|$)", U);
    private static final Pattern ETAT = Pattern.compile("\\ben (?:place|ligne|service|panne)$", I);
    private static final Pattern ESPACES = Pattern.compile("\\s+", U);
    private static final Pattern MARQUES = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    /** ident : {nom affiché, famille, indicatif} */
    private static final Map<String, String[]> FIXES = new HashMap<>();

    static {
        FIXES.put("kevin", new String[]{"Kevin", "humain", null});
        FIXES.put("techlead", new String[]{"techlead", "techlead", "techlead"});
        FIXES.put("releve", new String[]{"relève", "techlead", "techlead relève"});
        FIXES.put("agy", new String[]{"agy", "agy", "agy"});
        FIXES.put("garde", new String[]{"garde du poste", "garde", "garde du poste"});
        FIXES.put("prime", new String[]{"Prime", "session", "prime"});
        FIXES.put("session-sans-nom", new String[]{"session sans nom", "session", "session"});
    }

    /** Un membre vu hors du fil chargé : liste du PC (/equipage, tout l'historique) ou déjà vu sur ce téléphone. */
    static final class Connu {
        final String nom, famille, indicatif;
        final int nb;
        final long dernier;

        Connu(String nom, String famille, String indicatif, int nb, long dernier) {
            this.nom = nom;
            this.famille = famille;
            this.indicatif = indicatif;
            this.nb = nb;
            this.dernier = dernier;
        }
    }

    /** remplacée d'un bloc par Conversation (fil principal) ; etatAgents y ajoute les membres absents du fil chargé */
    static volatile Map<String, Connu> connus = Collections.emptyMap();

    /** Un sujet est un nom court (« Faucon », « PR #42 », « CDN ») : jamais une phrase ni un état. */
    private static final Set<String> DEBUTS_DE_PHRASE = mots(
            "reçu recu compris fait faits faite faites noté note vu oui non si ok lancé lancée corrigé "
            + "corrigée vérifié vérifiée trouvé trouvée terminé terminée terminés créé créée créés relu "
            + "relue relus ouvert ouverte posté envoyé envoyés déposé prêt prête bloqué bloquée en c'est "
            + "c’est ce cela ça je j'ai j’ai tu il elle on nous vous ils elles nos mon ma mes ton ta tes "
            + "son sa ses le la les l' un une des du voici voilà pas toujours désolé pardon après avant "
            + "hier aujourd' demain lundi mardi mercredi jeudi vendredi samedi dimanche sans pour qui quoi "
            + "comment pourquoi encore déjà bien bon bonne merci attention normal urgent et ou mais donc à "
            + "ceux celles celui celle c' j' n' qu' d' petite petit lancés testé testée refait refaite "
            + "relancé revérifié appliqué branché");
    private static final Set<String> GENERIQUES = mots(
            "correction précision complément réponse version point capture captures aperçu recto verso "
            + "esquisse intro récapitulatif important rappel question demande résultat bilan suite détail "
            + "détails exemple constat remarque remarques info infos lien document fichier image photo "
            + "vidéo texte message alerte cause");
    private static final Set<String> VERBES = mots(
            "est sont a ai as ont avait avais avaient était étaient sera seront serait peut peux peuvent "
            + "dit dis confirme confirment confirmé confirmée confirmés confirmées va vais vont viens vient "
            + "reste restent tourne attend attends doit dois faut pars part relance prépare recommande "
            + "transmets transmis applique ajoute sais sait crois pense finit fini finie finis fermé fermée "
            + "fermés créé créée créés créées relu relue relus relues ouvert ouverte ouverts ouvertes prêt "
            + "prête prêts envoyé envoyée envoyés posté postée poussé poussée mis déposé déposée terminé "
            + "terminée terminés lancé lancée corrigé corrigée vérifié vérifiée trouvé trouvée démarré "
            + "démarrée bloqué bloquée revenu revenue revenues publié publiée lu lue faite faites fait "
            + "faits refaite repris reprise régularisé relancé revérifié appliqué branché testé");

    private static Set<String> mots(String s) {
        return new HashSet<>(Arrays.asList(s.trim().split("\\s+")));
    }

    /** Un message classé. */
    static final class Msg {
        final JSONObject j;
        final String id, type;
        final long ts;
        final boolean local;
        final int appareil;
        /** masqué du fil, de l'aperçu, des notifications : échange technique, ou réponse réduite à sa ligne d'émotion */
        boolean technique;
        String auteur = "kevin", nom = "Kevin", famille = "humain";
        /** destinataire d'un message de Kevin (techlead, agy) ; groupe = fil des filtres */
        String dest, groupe = "kevin", sujet, corps = "", genre = "texte";
        /** émotion et geste de la ligne qui termine une réponse d'agent (Emotion.lire), retirée de corps ; sinon null */
        String emotion, geste;
        /** message cité, s'il est dans le fil chargé */
        Msg cible;

        Msg(JSONObject j) {
            this.j = j;
            id = j.optString("id", "");
            type = j.optString("type", "texte");
            ts = j.optLong("ts", 0);
            local = j.optBoolean("local", false);
            appareil = j.optInt("appareil", -1);
            technique = technique(j);
        }

        boolean humain() {
            return "humain".equals(famille);
        }

        /** Le dessin du bot de sa famille. */
        String bot() {
            switch (famille) {
                case "agy":
                    return "agy";
                case "garde":
                    return "garde";
                case "session":
                case "prime":
                    return "session";
                default:
                    return "techlead";
            }
        }
    }

    /** Classe des messages pris dans l'ordre chronologique, comme la boucle de charger(). */
    static final class Classeur {
        private final Map<String, String[]> agents = new HashMap<>(FIXES);
        private final Map<String, Msg> parId = new HashMap<>();
        /** appareils d'où sont partis des messages à indicatif : ceux du poste (3.0.10) */
        private final Set<Integer> postes = new HashSet<>();
        private Msg precedent;

        Msg classer(JSONObject j) {
            Msg m = new Msg(j);
            String brut = j.optString("texte", "");
            JSONObject c = j.optJSONObject("cite");
            String citeId = c != null ? c.optString("id", "") : "";
            Msg cible = citeId.isEmpty() ? null : parId.get(citeId);
            String corps = brut, ident = "kevin", dest = null;
            boolean appel = false;
            Matcher mi = INDICATIF.matcher(brut);
            boolean indicatif = !m.local && mi.lookingAt();
            if (indicatif && m.appareil > 0) postes.add(m.appareil);
            if (indicatif) {
                ident = agentIndicatif(mi.group(1), agents);
                if (ident == null) {   // premier mot seul : la suite d'une session qui vient d'écrire
                    boolean suite = precedent != null && "session".equals(agents.get(precedent.auteur)[1])
                            && m.ts - precedent.ts <= 5 * 60_000L;
                    ident = suite ? precedent.auteur : "session-sans-nom";
                }
                corps = brut.substring(mi.end());
            } else {
                Matcher ma = APPEL.matcher(brut), mg = AGY.matcher(brut);
                boolean a = ma.lookingAt(), g = !a && mg.lookingAt();
                if (a || g) {
                    appel = true;
                    dest = a ? "techlead" : "agy";
                    corps = brut.substring(a ? ma.end() : mg.end());
                } else if (!m.local && m.appareil != 0 && m.id.startsWith("3EB0") && m.ts >= DEBUT_POSTE) {
                    String nom = j.optString("nom", "");
                    String debut = lstrip(brut);
                    // une ligne d'émotion finale est une marque du poste, même dans une réponse qui cite un message :
                    // elle finit par une lettre, quand styleDuPoste veut une ponctuation finale (3.0.9). Mais Kevin
                    // peut en taper une depuis un autre de ses appareils (3.0.10) : dans une citation, elle ne vaut
                    // que venue d'un appareil déjà vu porter un indicatif, quand il y en a. Les autres marques ne
                    // valent que sans citation, comme avant.
                    boolean emotion = Emotion.lire(strip(brut)) != null
                            && (citeId.isEmpty() || postes.isEmpty() || postes.contains(m.appareil));
                    if (emotion || citeId.isEmpty() && (RECU.matcher(debut).lookingAt()
                            || (!"texte".equals(m.type) && !nom.isEmpty() && !NOM_GENERE.matcher(nom).lookingAt()
                            && !nom.startsWith("transfert-"))
                            || (!debut.toLowerCase(Locale.ROOT).startsWith("http") && styleDuPoste(brut)))) {
                        ident = "techlead";
                    }
                }
            }
            String[] agent = agents.get(ident);
            m.auteur = ident;
            m.nom = agent[0];
            m.famille = agent[1];
            boolean humain = m.humain();
            if (humain && !appel && cible != null) {
                dest = "techlead".equals(cible.famille) ? "techlead" : "agy".equals(cible.famille) ? "agy" : null;
            }
            // 3.0.9 : la consigne d'émotion ajoutée aux messages de Kevin et la ligne d'émotion qui termine une réponse
            // ne s'affichent nulle part (bulle, citation, aperçu de l'agent, notification), interrupteur actif ou non. La
            // ligne se lit AVANT le sujet : seule dans son message, « Émotion : ravi » ne devient pas un sujet, et le
            // message, vide sans elle, est masqué comme un échange technique ; la page joue quand même l'émotion
            // (PontWilliams.evenement). Un transfert peut porter l'une ou l'autre : il perd les deux.
            corps = strip(corps);
            if (humain) corps = m.j.optBoolean("transfere", false) ? Emotion.retirer(corps) : Emotion.sansConsigne(corps);
            else {
                String[] e = Emotion.lire(corps);
                if (e != null) {
                    corps = e[0]; m.emotion = e[1]; m.geste = e[2];
                    if (corps.isEmpty() && "texte".equals(m.type)) m.technique = true;
                }
            }
            if (indicatif && !humain) {   // un sujet ne se lit qu'après un indicatif
                String[] s = sujet(corps);
                m.sujet = s[0];
                corps = s[1];
            }
            m.corps = strip(corps);
            m.dest = dest;
            m.cible = cible;
            m.groupe = groupeFamille(m.famille, dest);
            // un message de Kevin qui cite un agent appartient au fil de cet agent (sessions et garde comprises)
            if (humain && !appel && cible != null && !cible.humain()) m.groupe = groupeFamille(cible.famille, null);
            if (!"texte".equals(m.type)) m.genre = "piece";
            else if (!humain && RECU.matcher(m.corps).lookingAt() && longueur(m.corps) <= 200
                    && m.corps.indexOf('\n') < 0) m.genre = "accuse";
            parId.put(m.id, m);
            precedent = m;
            return m;
        }
    }

    static List<Msg> charger(List<JSONObject> bruts) {
        Classeur c = new Classeur();
        List<Msg> l = new ArrayList<>(bruts.size());
        for (JSONObject j : bruts) l.add(c.classer(j));
        return l;
    }

    /** Un message seul, sans le fil (notification) : l'étiquette du poste seule y devient une session sans nom. */
    static Msg seul(JSONObject j) {
        return new Classeur().classer(j);
    }

    /** groupe_famille() de application.py : le fil des filtres (techlead, agy, sessions, kevin = notes). */
    static String groupeFamille(String famille, String dest) {
        if ("humain".equals(famille)) return dest != null ? dest : "kevin";
        if ("agy".equals(famille)) return "agy";
        return "session".equals(famille) || "prime".equals(famille) ? "sessions" : "techlead";
    }

    /**
     * Échanges techniques avec le PC, masqués du fil et des notifications : les demandes « faucon json »,
     * « faucon lien » et « faucon oublier », les données du PC, et la réponse « Faucon lien » (code d'appairage).
     */
    static boolean technique(JSONObject j) {
        if ("texte".equals(j.optString("type", "texte"))) {
            String t = j.optString("texte", "");
            String nu = ESPACES.matcher(t).replaceAll("").toLowerCase(Locale.ROOT);
            if (nu.equals("fauconjson") || nu.equals("fauconlien") || nu.equals("fauconoublier")) return true;
            if (Direct.DEBUT_LIEN.matcher(t.trim()).lookingAt()) return true;
        }
        return donneesPc(j);
    }

    static boolean donneesPc(JSONObject j) {
        String nom = j.optString("nom", "").toLowerCase(Locale.ROOT);
        return nom.startsWith("faucon-donnees-") && nom.endsWith(".json");
    }

    /** Ce que le message dit, en une ligne : sujet et texte, ou la nature de la pièce. */
    static String resume(Msg m) {
        if (m.j.optBoolean("supprime", false)) return "Message supprimé";
        String t = (m.sujet != null ? m.sujet + " : " : "") + m.corps;
        if (!t.trim().isEmpty()) return t;
        switch (m.type) {
            case "image":
                return "Photo";
            case "video":
                return "Vidéo";
            case "audio":
                return "Message vocal";
            case "sticker":
                return "Autocollant";
            case "document":
                String nom = m.j.optString("nom", "");
                return nom.isEmpty() ? "Document" : nom;
            default:
                return "Message";
        }
    }

    static String extrait(String t, int n) {
        String s = ESPACES.matcher(t == null ? "" : t).replaceAll(" ").trim();
        return longueur(s) <= n ? s : s.substring(0, s.offsetByCodePoints(0, n - 1)).trim() + "…";
    }

    /** Adresses web extraites d'un texte, sans la ponctuation finale (conversation.py). */
    static List<String> liens(String texte) {
        List<String> res = new ArrayList<>();
        if (texte == null || texte.isEmpty()) return res;
        Matcher m = LIEN.matcher(texte);
        while (m.find()) {
            String u = rstripChars(m.group(), ".,;:!?)»");
            if (!u.isEmpty()) res.add(u);
        }
        return res;
    }

    /** Sujet récent abordé par un agent, avec son nombre d'occurrences et son dernier instant. */
    static final class SujetAgent {
        final String nom;
        final int nb;
        final long dernier;

        SujetAgent(String nom, int nb, long dernier) {
            this.nom = nom;
            this.nb = nb;
            this.dernier = dernier;
        }
    }

    /** État synthétique d'un membre de l'équipage à un instant donné (conversation.py). */
    static final class EtatAgent {
        final String id, nom, famille, indicatif, etat;
        final long depuis, dernier;
        final int nb;
        final Msg dernierMsg;
        final List<SujetAgent> sujets;

        EtatAgent(String id, String nom, String famille, String indicatif, String etat,
                  long depuis, int nb, long dernier, Msg dernierMsg, List<SujetAgent> sujets) {
            this.id = id;
            this.nom = nom;
            this.famille = famille;
            this.indicatif = indicatif;
            this.etat = etat;
            this.depuis = depuis;
            this.nb = nb;
            this.dernier = dernier;
            this.dernierMsg = dernierMsg;
            this.sujets = sujets;
        }

        boolean actif() {
            return "ecrit".equals(etat) || "recu".equals(etat) || "attend".equals(etat);
        }

        String bot() {
            switch (famille) {
                case "agy":
                    return "agy";
                case "garde":
                    return "garde";
                case "session":
                case "prime":
                    return "session";
                default:
                    return "techlead";
            }
        }
    }

    private static final String[] ORDRE_AGENTS = {"kevin", "techlead", "releve", "agy", "garde"};

    /** Calcule l'état et les sujets récents de chaque agent présent, dans l'ordre du PC (conversation.py). */
    static List<EtatAgent> etatAgents(List<Msg> fil, long maintenantMs) {
        Map<String, List<Msg>> par = new HashMap<>();
        Map<String, String[]> meta = new HashMap<>(FIXES);
        final Map<String, Connu> hors = connus;
        if (fil != null) {
            for (Msg m : fil) {
                if (m == null || m.technique) continue;
                par.computeIfAbsent(m.auteur, k -> new ArrayList<>()).add(m);
                if (!meta.containsKey(m.auteur)) {
                    meta.put(m.auteur, new String[]{m.nom, m.famille, m.nom});
                }
            }
        }

        Map<String, String> etatFam = new HashMap<>();
        Map<String, Long> depuisFam = new HashMap<>();
        for (String fam : new String[]{"techlead", "agy"}) {
            Msg demande = null;
            if (fil != null) {
                for (Msg m : fil) {
                    if (m != null && !m.technique && m.humain() && fam.equals(m.dest)) {
                        if (demande == null || m.ts >= demande.ts) demande = m;
                    }
                }
            }
            if (demande == null) continue;
            long t = demande.ts;
            List<Msg> apres = new ArrayList<>();
            for (Msg m : fil) {
                if (m != null && !m.technique && fam.equals(m.famille) && m.ts > t) {
                    apres.add(m);
                }
            }
            if (apres.isEmpty() && maintenantMs - t < 2 * 3600_000L) {
                etatFam.put(fam, "attend");
                depuisFam.put(fam, t);
            } else if (apres.size() == 1 && "accuse".equals(apres.get(0).genre)) {
                etatFam.put(fam, "recu");
                depuisFam.put(fam, apres.get(0).ts);
            }
        }

        Set<String> deja = new HashSet<>(Arrays.asList(ORDRE_AGENTS));
        Set<String> ids = new HashSet<>(par.keySet());
        for (Map.Entry<String, Connu> c : hors.entrySet()) {
            Connu k = c.getValue();
            if (k == null || k.nom == null || k.famille == null) continue;
            ids.add(c.getKey());
            if (!meta.containsKey(c.getKey())) meta.put(c.getKey(), new String[]{k.nom, k.famille, k.indicatif});
        }
        List<String> autres = new ArrayList<>();
        for (String id : ids) {
            if (!deja.contains(id)) autres.add(id);
        }
        Collections.sort(autres, (a, b) -> {
            long da = Math.max(dernierInstant(par.get(a)), hors.containsKey(a) ? hors.get(a).dernier : 0L);
            long db = Math.max(dernierInstant(par.get(b)), hors.containsKey(b) ? hors.get(b).dernier : 0L);
            if (da == 0L && db == 0L) return a.compareTo(b);
            if (da == 0L) return 1;
            if (db == 0L) return -1;
            return Long.compare(db, da);
        });

        List<String> ordreComplet = new ArrayList<>(ORDRE_AGENTS.length + autres.size());
        Collections.addAll(ordreComplet, ORDRE_AGENTS);
        ordreComplet.addAll(autres);

        List<EtatAgent> sortie = new ArrayList<>(ordreComplet.size());
        for (String ident : ordreComplet) {
            String[] info = meta.get(ident);
            if (info == null) continue;
            List<Msg> liste = par.get(ident);
            int nb = liste != null ? liste.size() : 0;
            Msg dernierMsg = null;
            long dernier = 0L;
            if (liste != null) {
                for (Msg m : liste) {
                    if (dernierMsg == null || m.ts >= dernier) {
                        dernierMsg = m;
                        dernier = m.ts;
                    }
                }
            }
            Connu k = hors.get(ident);
            if (k != null) {   // le PC compte tout l'historique, le téléphone seulement le fil chargé
                nb = Math.max(nb, k.nb);
                dernier = Math.max(dernier, k.dernier);
            }

            String etat;
            long depuis;
            if ("humain".equals(info[1])) {
                etat = "moi";
                depuis = dernier;
            } else {
                etat = etatFam.containsKey(ident) ? etatFam.get(ident) : "repos";
                depuis = depuisFam.containsKey(ident) ? depuisFam.get(ident) : dernier;
                if (dernier > 0L && maintenantMs - dernier < 60_000L) {
                    etat = "ecrit";
                    depuis = dernier;
                }
            }

            Map<String, long[]> mapSujets = new HashMap<>();
            if (liste != null) {
                for (Msg m : liste) {
                    if (m.sujet == null || m.sujet.isEmpty()) continue;
                    long[] acc = mapSujets.get(m.sujet);
                    if (acc == null) {
                        mapSujets.put(m.sujet, new long[]{1L, m.ts});
                    } else {
                        acc[0]++;
                        if (m.ts > acc[1]) acc[1] = m.ts;
                    }
                }
            }
            List<SujetAgent> sujets = new ArrayList<>(mapSujets.size());
            for (Map.Entry<String, long[]> ent : mapSujets.entrySet()) {
                sujets.add(new SujetAgent(ent.getKey(), (int) ent.getValue()[0], ent.getValue()[1]));
            }
            Collections.sort(sujets, (x, y) -> Long.compare(y.dernier, x.dernier));
            if (sujets.size() > 30) {
                sujets = new ArrayList<>(sujets.subList(0, 30));
            }
            sortie.add(new EtatAgent(ident, info[0], info[1], info[2], etat, depuis, nb, dernier, dernierMsg,
                    Collections.unmodifiableList(sujets)));
        }
        return sortie;
    }

    private static long dernierInstant(List<Msg> liste) {
        if (liste == null || liste.isEmpty()) return 0L;
        long max = 0L;
        for (Msg m : liste) {
            if (m.ts > max) max = m.ts;
        }
        return max;
    }

    /** Durée courte lisible pour les états d'agents (« à l'instant », « 4 min », « 1 h 05 », « 2 j »). */
    static String dureeCourt(long ms) {
        long min = Math.max(0L, ms) / 60_000L;
        if (min < 1L) return "à l'instant";
        if (min < 60L) return min + " min";
        if (min < 1440L) {
            long h = min / 60L, r = min % 60L;
            return r == 0L ? h + " h" : String.format(Locale.FRANCE, "%d h %02d", h, r);
        }
        return (min / 1440L) + " j";
    }

    /** Libellé d'état affiché sous le nom de l'agent. */
    static String libelleEtat(EtatAgent e, long maintenantMs) {
        if (e == null) return "Au repos";
        if ("moi".equals(e.etat) || "humain".equals(e.famille)) return "Moi";
        switch (e.etat) {
            case "ecrit":
                return "Vient d'écrire";
            case "recu":
                return e.depuis > 0L
                        ? "Au travail · " + dureeCourt(Math.max(0L, maintenantMs - e.depuis))
                        : "Au travail";
            case "attend":
                return e.depuis > 0L
                        ? "Demande en attente · " + dureeCourt(Math.max(0L, maintenantMs - e.depuis))
                        : "Demande en attente";
            default:
                return "Au repos";
        }
    }

    /** Filtre par groupe (« tout », « techlead », « agy », « sessions », « kevin ») ou par agent et sujet précis. */
    static boolean passeFiltre(Msg m, String filtreId, String filtreSujet) {
        if (m == null || m.technique) return false;
        boolean sansSujet = filtreSujet == null || filtreSujet.isEmpty();
        if (filtreId == null || filtreId.isEmpty() || "tout".equals(filtreId)) {
            if (sansSujet) return true;
            return filtreSujet.equals(m.sujet) || (m.humain() && m.cible != null && filtreSujet.equals(m.cible.sujet));
        }
        if (sansSujet && ("kevin".equals(filtreId) || "techlead".equals(filtreId)
                || "agy".equals(filtreId) || "sessions".equals(filtreId))) {
            return filtreId.equals(m.groupe);
        }
        if ("sessions".equals(filtreId)) {
            return "sessions".equals(m.groupe)
                    && (filtreSujet.equals(m.sujet) || (m.humain() && m.cible != null && filtreSujet.equals(m.cible.sujet)));
        }
        if (viseFiltre(m, filtreId, filtreSujet)) return true;
        if (!m.humain()) return false;
        if (sansSujet && ("techlead".equals(filtreId) || "agy".equals(filtreId)) && filtreId.equals(m.dest)) {
            return true;
        }
        return m.cible != null && viseFiltre(m.cible, filtreId, filtreSujet);
    }

    private static boolean viseFiltre(Msg x, String filtreId, String filtreSujet) {
        return filtreId.equals(x.auteur) && (filtreSujet == null || filtreSujet.isEmpty() || filtreSujet.equals(x.sujet));
    }

    // ---------------------------------------------------------------- classement (conversation.py)

    /** Texte rédigé du poste ou note rapide de Kevin ? Réglé sur le fil réel du PC. */
    static boolean styleDuPoste(String t) {
        String s = strip(t);
        if (s.indexOf('«') >= 0 || s.indexOf('»') >= 0) return true;
        if (MOTIFS_DIESE.matcher(s).find()) return true;
        return longueur(s) >= 40 && ".):,?".indexOf(s.charAt(s.length() - 1)) >= 0 && !s.contains("!!");
    }

    static String agentIndicatif(String etiquette, Map<String, String[]> agents) {
        String e = String.join(" ", decouper(etiquette));
        String n = e.toLowerCase(Locale.ROOT);
        if (n.equals("agy")) return "agy";
        if (n.startsWith("garde du poste")) return "garde";
        int i = 0;   // fin du premier mot, l'étiquette commune du poste ; l'agent suit
        while (i < e.length() && e.charAt(i) != ' ' && e.charAt(i) != ',') i++;
        if (i == e.length()) return null;
        String x = stripChars(e.substring(i), " ,"), a = x.toLowerCase(Locale.ROOT);
        if (e.charAt(i) == ' ') {
            if (a.equals("techlead") || a.startsWith("techlead,") || a.startsWith("techlead (")) return "techlead";
            if (sansAccents(a).startsWith("techlead rel")) return "releve";
            if (PRIME.matcher(a).matches()) return "prime";
        }
        String ident = session(x);
        if (!agents.containsKey(ident)) agents.put(ident, new String[]{x, "session", x});
        return ident;
    }

    static String session(String x) {
        String s = stripChars(NON_ALNUM.matcher(sansAccents(x)).replaceAll("-"), "-");
        return "session-" + (s.isEmpty() ? "sans-nom" : s);
    }

    /** « Faucon : le relevé... » donne {« Faucon », « le relevé... »}. Ni heure, ni date, ni verbe conjugué. */
    static String[] sujet(String corps) {
        Matcher m = SUJET.matcher(corps);
        if (!m.lookingAt()) return new String[]{null, corps};
        String s = strip(m.group(1));
        boolean gras = s.startsWith("*");
        s = stripChars(PARENTHESE_OUVERTE.matcher(stripChars(s, "*_ ")).replaceAll(""), "*_ ");   // jamais fermée
        s = PARENTHESE_FINALE.matcher(s).replaceAll("");                                           // précision
        s = strip(s.split(",", -1)[0]);                                         // « Projet, état des lieux »
        s = DATE_FINALE.matcher(s).replaceAll("");                              // « Point du 04/11 »
        s = COMPTEUR.matcher(s).replaceAll("");                                 // « 2/3 », « Lot 1/12 »
        s = strip(LIAISON.matcher(s).replaceAll(""));
        List<String> mots = new ArrayList<>();
        Matcher mm = MOT.matcher(s.toLowerCase(Locale.ROOT).replace('\u2019', '\''));
        while (mm.find()) mots.add(mm.group());
        int n = longueur(s);
        boolean verbe = false;
        for (String w : mots) verbe |= VERBES.contains(w);
        if (n < 2 || n > 40 || mots.isEmpty() || decouper(s).size() > 6 || HEURE.matcher(s).find()
                || DATE.matcher(s).find() || Character.isDigit(s.codePointAt(0)) || PONCTUATION.matcher(s).find()
                || DEBUTS_DE_PHRASE.contains(mots.get(0)) || GENERIQUES.contains(mots.get(0)) || verbe
                || ETAT.matcher(s).find()) {
            return new String[]{null, corps};
        }
        return new String[]{s, gras ? corps : lstrip(corps.substring(m.end()))};
    }

    // ---------------------------------------------------------------- chaînes à la manière de Python

    private static boolean blanc(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    static String strip(String s) {
        int a = 0, b = s.length();
        while (a < b && blanc(s.charAt(a))) a++;
        while (b > a && blanc(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    static String lstrip(String s) {
        int a = 0;
        while (a < s.length() && blanc(s.charAt(a))) a++;
        return s.substring(a);
    }

    static String stripChars(String s, String jeu) {
        int a = 0, b = s.length();
        while (a < b && jeu.indexOf(s.charAt(a)) >= 0) a++;
        while (b > a && jeu.indexOf(s.charAt(b - 1)) >= 0) b--;
        return s.substring(a, b);
    }

    static String rstripChars(String s, String jeu) {
        int b = s.length();
        while (b > 0 && jeu.indexOf(s.charAt(b - 1)) >= 0) b--;
        return s.substring(0, b);
    }

    /** str.split() de Python : les morceaux entre blancs, sans morceau vide. */
    static List<String> decouper(String s) {
        List<String> l = new ArrayList<>();
        for (String x : ESPACES.split(strip(s))) if (!x.isEmpty()) l.add(x);
        return l;
    }

    /** len() de Python : des points de code, pas des unités UTF-16. */
    static int longueur(String s) {
        return s.codePointCount(0, s.length());
    }

    static String sansAccents(String s) {
        return MARQUES.matcher(Normalizer.normalize(s, Normalizer.Form.NFKD)).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
