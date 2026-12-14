<div align="center">
  <a href="https://buste-lumineux.vercel.app">
    <img src="assets/banniere.svg" alt="Williams, une présence lumineuse pour vos conversations" width="100%">
  </a>
</div>

<br>

**Williams is an expressive, luminous conversation interface: an animated bust, emotional reactions and a glass dock, built with vanilla JavaScript and no dependencies.**

<div align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licence-MIT-333333" alt="Licence MIT"></a>
  <img src="https://img.shields.io/badge/d%C3%A9pendances-aucune-333333" alt="Aucune dépendance">
  <a href="https://buste-lumineux.vercel.app"><img src="https://img.shields.io/badge/d%C3%A9mo-en%20ligne-333333" alt="Démo en ligne"></a>
</div>

<br>

**Williams est un buste lumineux qui donne un visage à vos conversations.** Il écoute, suit votre pointeur, change de couleur et réagit avec des expressions et des gestes. Son interface se replie dans un dock de verre, puis se déploie en une couronne de pastilles pour révéler la discussion et les différents espaces de la démo.

### [Essayer Williams dans le navigateur](https://buste-lumineux.vercel.app)

Aucune installation, aucun compte. Dans le navigateur, Williams est une **démonstration entièrement simulée** : les réponses, les agents, les fichiers et les états système sont des données d’exemple. Aucune requête n’est envoyée à un modèle.

L’[application Android](#application-mobile) reprend la même interface et la branche sur votre propre conversation WhatsApp avec vous-même.

## Aperçu

<p align="center">
  <img src="assets/demo/williams-anime.gif" alt="Williams change de couleur, suit le pointeur et fait un geste" width="480">
</p>

### Une conversation vivante

Le fil affiche les étapes consultées, les réponses écrites mot à mot, les réactions, la recherche, les épingles et les pièces jointes de démonstration.

![Conversation avec Williams sur ordinateur](assets/demo/ordi-conversation.webp)

<table>
  <tr>
    <td align="center"><strong>Sur téléphone</strong></td>
    <td align="center"><strong>La couronne de pastilles</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="assets/demo/tel-conversation.webp" alt="Conversation ouverte sur téléphone" width="100%"></td>
    <td width="50%"><img src="assets/demo/tel-couronne.webp" alt="Couronne de navigation ouverte sur téléphone" width="100%"></td>
  </tr>
</table>

### Un visage, plusieurs sentiments

Les couleurs, la matière, le regard et la forme des yeux évoluent ensemble. Huit sentiments et six gestes sont disponibles dans les réglages.

<table>
  <tr>
    <td align="center"><strong>Calme</strong></td>
    <td align="center"><strong>Ravi</strong></td>
    <td align="center"><strong>En colère</strong></td>
  </tr>
  <tr>
    <td><img src="assets/demo/ordi-calme.webp" alt="Williams dans son état Calme" width="100%"></td>
    <td><img src="assets/demo/ordi-ravi.webp" alt="Williams rose et souriant dans son état Ravi" width="100%"></td>
    <td><img src="assets/demo/ordi-colere.webp" alt="Williams rouge et hérissé dans son état En colère" width="100%"></td>
  </tr>
</table>

## Ce que Williams sait faire

- **Exprimer un sentiment** : Calme, Chaleureux, À l’écoute, Curieux, Surpris, En colère, Abattu et Ravi.
- **Réagir par un geste** : saluer, dire oui, dire non, faire un clin d’œil, rire et réfléchir.
- **Habiter l’écran** : respiration, clignements, regard dirigé et suivi du pointeur, rendu animé en WebGL2.
- **Se transformer** : un dock de verre se déploie en panneau, tandis que Williams se ramasse en boule pour laisser la place au contenu.
- **Naviguer par une couronne** : Discussion, Médias, Agents, Poste, Appareils et Réglages.
- **Converser en démonstration** : réponses selon quelques mots-clés, avancement des agents et changement d’expression.
- **S’adapter à votre écran** : ordinateur et téléphone, navigation au clavier, focus visible et respect du mouvement réduit.

## Démarrer

Ouvrez simplement **`index.html`** dans un navigateur récent. Il n’y a ni compilation ni paquet à installer.

Vous pouvez aussi lancer un petit serveur statique depuis la racine du projet :

```bash
python -m http.server 8000
```

Puis ouvrez [http://localhost:8000](http://localhost:8000).

> Williams utilise WebGL2. La réfraction du verre est prise en charge par les navigateurs Chromium. Safari et Firefox conservent le flou et la saturation, sans la déformation de l’arête.

## Application mobile

Le dossier [`mobile/`](mobile/) contient Williams pour Android : la même interface, embarquée dans une application qui devient un appareil connecté de **votre propre compte WhatsApp**, comme WhatsApp Web. Elle ne lit, ne garde et n’écrit que votre conversation avec vous-même, rien d’autre.

Aucun numéro n’est écrit dans le code. Dans l’onglet Appareils, vous saisissez votre numéro, indicatif du pays compris (il reste mémorisé sur le téléphone), puis le code obtenu dans WhatsApp, sous Appareils connectés. Le compte servi est ensuite celui de l’appareil lié.

### Télécharger

Chaque version est publiée dans les [Releases](https://github.com/nyawuwe/williams/releases) avec son APK pour téléphone récent (arm64-v8a), `Williams-3.0.11.apk`, signée par l’auteur. Elle s’installe telle quelle, et chaque version s’installe par-dessus la précédente.

### Construire

Il faut Windows avec Git Bash, le SDK Android (build-tools 36.1.0, plateforme android-36, NDK 27.0.12077973), Go 1.26, gomobile et un JDK récent.

```bash
cd mobile
bash construire-2.sh 20 3.0.11
```

Les deux arguments sont le code et le nom de version, donnés pour chaque version dans le [journal des versions](CHANGELOG.md). Le script teste et compile le cœur Go, copie l’interface web de la racine dans l’application, compile le Java sans Gradle et aligne l’APK. La clé de signature (`mobile/cle/`) n’est jamais publiée : sans elle, le script s’arrête à la signature et laisse `mobile/build-2/livree/aligne.apk`, non signée. Signée avec une autre clé, une APK ne s’installe pas par-dessus celle des Releases.

Détails dans [`mobile/LISEZMOI.md`](mobile/LISEZMOI.md), et contrat entre le cœur et l’interface dans [`mobile/CONTRAT.md`](mobile/CONTRAT.md).

## Architecture

La démonstration est un projet statique, sans framework et sans dépendance :

| Fichier | Rôle |
| --- | --- |
| `index.html` | Styles, scène interactive, sentiments, gestes et assemblage de l’interface |
| `demarrage.js` | Démarrage de la page : film ou version interactive, buste, réglages et boucle de rendu |
| `personnage.js` | Rendu WebGL2 du buste, des yeux, de la matière et de l’éclairage |
| `film.js` | Lecture de la séquence animée et de ses plans |
| `donnees.js` | Géométrie et pistes d’animation du personnage |
| `source.js` | Accès unique aux données : simulées dans le navigateur, réelles dans l’application mobile |
| `couronne.js` | Dock, couronne, navigation, panneaux et effets de verre |
| `liquide.js` | Effet liquide partagé : pastilles qui glissent, boutons et panneaux qui rebondissent |
| `poste.js` | Poste de l’application mobile : relevé, traitements, nettoyage, statistiques et réglages du PC relié |
| `conversation.js` | Fil de messages, outils et point d’entrée des réponses |
| `pilote.js` | Canal local facultatif pour piloter la démonstration |
| `assets/` | Mascotte, bannière et images de démonstration |
| `mobile/` | Application Android : cœur Go, interface Java et script de construction |
| `CHANGELOG.md` | Journal des versions |

## Brancher Williams à votre modèle

Le point d’entrée unique est la fonction asynchrone **`repondre(message, historique, signaler)`** dans [`conversation.js`](conversation.js).

Elle reçoit :

- `message` : le texte envoyé par l’utilisateur ;
- `historique` : les échanges sous la forme `[{ de: 'vous' | 'williams', texte }]` ;
- `signaler(nom)` : la fonction à appeler pour afficher chaque étape de consultation.

Elle doit renvoyer un objet **`{ texte, emotion, action }`** :

```json
{
  "texte": "Bonjour, je vous écoute.",
  "emotion": "ravi",
  "action": "saluer"
}
```

Les émotions principales sont `calme`, `chaleureux`, `ecoute`, `curieux`, `surpris`, `colere`, `abattu` et `ravi`. Les gestes sont `saluer`, `oui`, `non`, `clin`, `rire` ou `null`.

### Principe de connexion

1. **Créez un relais serveur**, par exemple une fonction HTTP qui reçoit `{ message, historique }` et appelle votre modèle avec une sortie JSON structurée.
2. **Gardez la clé sur le serveur**, dans une variable d’environnement. Elle ne doit jamais apparaître dans la page, le JavaScript public ou le dépôt.
3. **Protégez le relais** avec une authentification, une limitation de débit et un délai maximal. Validez la réponse et remplacez toute émotion ou action inconnue par `calme` ou `null`.
4. **Remplacez le contenu simulé de `repondre()`** par l’appel au relais. Le reste de l’interface conserve la réflexion, l’affichage mot à mot, les expressions et le retour au calme.

Exemple côté page :

```js
async function repondre(message, historique, signaler) {
  signaler('Modèle');
  const reponse = await fetch('/api/williams', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ message, historique }),
  });
  if (!reponse.ok) throw new Error('Le relais ne répond pas.');
  return reponse.json();
}
```

Pour une réponse diffusée en continu, le relais peut envoyer les étapes et les fragments de texte par SSE ou par un flux `fetch`. L’émotion peut être transmise en premier pour faire réagir le visage immédiatement.

## Feuille de route

- Ajouter un relais serveur sécurisé et une réponse structurée validée.
- Diffuser le texte et les étapes des agents en temps réel.
- Conserver des sessions et résumer les longs historiques.
- Étendre les vérifications sur les navigateurs et les tailles d’écran.

## Journal des versions

Les nouveautés de chaque version, avec son code de version Android, sont dans [`CHANGELOG.md`](CHANGELOG.md).

## Licence

Williams est distribué sous [licence MIT](LICENSE).

Créé par Kevin NYAWUWE et Olivier BOULEY.

Copyright (c) 2026 Kevin NYAWUWE.
