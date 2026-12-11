package pc.faucon.mobile;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;

/**
 * Essai hors Android de l'étiquette du poste (Agents.INDICATIF et agentIndicatif) : « [<texte> <agent>] », sans
 * étiquette écrite en dur. Le premier mot est libre (20 caractères au plus) ; la suite donne l'agent.
 *   javac -encoding UTF-8 -cp <android.jar> -sourcepath src -d <dossier> essais-pc/AgentsEssai.java
 *   java -cp "<dossier>;<android.jar>" pc.faucon.mobile.AgentsEssai
 * Sortie attendue, en dernière ligne : « essai Agents : ok ».
 */
final class AgentsEssai {
    private static int vus;

    private static void egal(String attendu, String obtenu, String quoi) {
        vus++;
        if (attendu == null ? obtenu != null : !attendu.equals(obtenu)) {
            throw new AssertionError(quoi + " : attendu [" + attendu + "], obtenu [" + obtenu + "]");
        }
    }

    /** L'agent reconnu en tête de texte, « - » si aucune étiquette n'est lue. */
    private static String agent(String texte, Map<String, String[]> agents) {
        Matcher m = Agents.INDICATIF.matcher(texte);
        return m.lookingAt() ? Agents.agentIndicatif(m.group(1), agents) : "-";
    }

    public static void main(String[] args) {
        Map<String, String[]> agents = new HashMap<>();
        for (String poste : new String[]{"Poste", "Atelier", "Veille"}) {
            egal("techlead", agent("[" + poste + " techlead] Bonjour.", agents), poste + " techlead");
            egal("techlead", agent("[" + poste + " techlead, relève] Suite.", agents), "techlead, relève");
            egal("techlead", agent("[" + poste + " techlead (nuit)] Suite.", agents), "techlead (nuit)");
            egal("releve", agent("[" + poste + " techlead relève] Suite.", agents), "relève");
            egal("releve", agent("[" + poste + " techlead releve] Suite.", agents), "relève sans accent");
            egal("prime", agent("[" + poste + " 14h05] Point.", agents), "heure : Prime");
            egal(null, agent("[" + poste + "] Suite.", agents), "premier mot seul : session sans nom");
            egal("session-revue-du-code", agent("[" + poste + " Revue du code] Fait.", agents), "session nommée");
            egal("session-techlead", agent("[" + poste + ",techlead] Fait.", agents), "virgule : session");
        }
        egal("Revue du code", agents.get("session-revue-du-code")[0], "nom affiché de la session");
        egal("techlead", agent("  [POSTE TECHLEAD] Bonjour.", agents), "casse et blancs en tête");
        egal("agy", agent("[agy] Oui.", agents), "agy");
        egal("garde", agent("[garde du poste] Relevé.", agents), "garde du poste");
        egal("garde", agent("[Garde du poste, nuit] Relevé.", agents), "garde du poste, précisée");
        egal("-", agent("Bonjour [Poste techlead]", agents), "étiquette hors de la tête");
        egal("-", agent("[1/3] Suite.", agents), "compteur");
        egal("-", agent("[x] Fait.", agents), "une lettre");
        egal("techlead", agent("[" + "x".repeat(20) + " techlead] Juste.", agents), "premier mot de 20 caractères");
        egal("-", agent("[" + "x".repeat(21) + " techlead] Long.", agents), "premier mot de 21 caractères");
        egal("session-" + "y".repeat(40), agent("[Poste " + "y".repeat(40) + "] Juste.", agents), "agent de 40 caractères");
        egal("-", agent("[Poste " + "y".repeat(41) + "] Long.", agents), "agent de 41 caractères");
        System.out.println(vus + " vérifications");
        System.out.println("essai Agents : ok");
    }
}
