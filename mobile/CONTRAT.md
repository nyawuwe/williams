# Faucon 2.0 : contrat entre le cœur Go et l'interface Android

Le cœur (`coeur/`, Go, whatsmeow) fait de l'application un appareil connecté du compte WhatsApp de son
propriétaire. Il ne traite que la conversation du propriétaire avec lui-même, `<numéro>@s.whatsapp.net` (ou
l'identifiant `@lid` du même compte) : tout autre événement est ignoré sans être gardé. Le propriétaire est le
compte appairé : aucun numéro n'est écrit dans le code. Avant l'appairage, c'est le numéro saisi pour demander le
code ; après, celui que WhatsApp donne à l'appareil lié. gomobile le publie en Java sous
`pc.faucon.coeur.Coeur` : méthodes statiques, **bloquantes**, jamais sur le fil principal.

## Méthodes

| Méthode | Rend |
|---|---|
| `demarrer(dossier, cleHex)` | `""` ou un message d'erreur. Ouvre le magasin chiffré (`dossier` privé, clé de 32 octets en hexadécimal), se connecte si l'appareil est appairé. Sans effet si déjà démarré. |
| `etat()` | `{"appaire":bool,"connecte":bool,"numero":"…","appareil":N,"rejeu":bool}` ; `numero` = numéro du compte appairé, `""` avant l'appairage ; `appareil` = numéro d'appareil de l'application, -1 avant l'appairage |
| `appairer(numero)` | `{"code":"ABCD-EFGH"}` ou `{"erreur":"…"}`. `numero` : celui du compte à relier, indicatif du pays compris (espaces, points, tirets et `+` tolérés, ni `00` ni lettres). Connecte puis demande un code (quinze secondes au plus). Le code vaut environ 160 secondes. L'appairage n'est accepté que pour ce compte. |
| `attendre(ms)` | prochain événement (JSON, voir plus bas), ou `""` après `ms` millisecondes |
| `fil(avantMs, limite)` | tableau JSON des messages gardés, du plus ancien au plus récent : les `limite` plus récents dont `ts < avantMs` (`avantMs = 0` : sans borne) |
| `envoyer(texte, citeId)` | `{"m":{message}}` ou `{"erreur":"…"}`. `citeId` vide : sans citation ; sinon vraie citation WhatsApp (`ContextInfo`). |
| `envoyerFichier(chemin, mime, legende, citeId)` | idem. `image/*` part en photo, `video/*` en vidéo, le reste en document. Le fichier est lu puis laissé en place. |
| `reagir(id, emoji)` | `{"m":{message mis à jour}}` ou erreur ; `emoji` vide retire la réaction |
| `transferer(id, prefixe, texte)` | `{"m":{nouveau message}}` ou erreur : renvoie le texte ou le média, marqué transféré, précédé de `prefixe` (`"techlead "`, `"agy "` ou `""`). `texte` remplace le texte ou la légende d'origine, dont il doit être un début (erreur sinon) : l'application y a retiré la consigne et la ligne d'émotion (3.0.9) |
| `media(id)` | `{"chemin":"…","mime":"…","nom":"…"}` ou erreur : télécharge une fois, garde dans `dossier/media/` |
| `historique(nombre)` | `{"ok":true}` ou erreur : demande au téléphone les messages plus anciens de CETTE conversation ; ils arrivent par l'événement `historique` |
| `rejouer(chemin)` | essais seulement : charge un tableau JSON de messages (format ci-dessous, champ `fichier` facultatif = pièce locale) ; `{"ok":true,"nombre":N}` |
| `arreter()` | déconnecte et ferme le magasin |
| `oublier()` | retire l'appareil du compte et efface le magasin ; `""` ou erreur |

## Message

```json
{"id":"3EB0…","ts":1795849451000,"appareil":0,"local":false,"texte":"…","type":"texte",
 "nom":"","mime":"","taille":0,"duree":0,"vignette":"","cite":null,"reaction":"",
 "transfere":false,"modifie":false,"supprime":false}
```

- `ts` : millisecondes depuis 1970. `appareil` : 0 = le téléphone principal du compte, N = un appareil connecté
  (le PC, cette application), -1 = inconnu (historique).
- `local` : envoyé par cette application.
- `type` : `texte`, `image`, `video`, `audio`, `document`, `sticker` ou `autre` ; `texte` porte aussi la légende d'un média.
- `vignette` : JPEG en base64 quand WhatsApp en fournit une, sinon `""`.
- `cite` : `null` ou `{"id":"…","texte":"extrait"}`.
- `reaction` : une seule, puisque tous les appareils sont le même compte.

## Événements (`attendre`)

| JSON | Sens |
|---|---|
| `{"type":"message","m":{…}}` | message reçu en direct |
| `{"type":"maj","m":{…}}` | message changé : réaction, modification, suppression |
| `{"type":"historique","nombre":N}` | N messages plus anciens rangés : relire `fil()` |
| `{"type":"etat","appaire":bool,"connecte":bool}` | connexion établie ou perdue |
| `{"type":"appaire"}` | appairage réussi |
| `{"type":"appairage_echec","detail":"…"}` | code expiré ou refusé |
| `{"type":"deconnecte","detail":"…"}` | appareil retiré du compte : magasin effacé, revenir à l'appairage |
| `{"type":"erreur","detail":"…"}` | erreur à montrer |

## Échanges techniques avec le PC

- L'application demande l'état du PC en envoyant `faucon json` (seul cas où ce mot part, depuis le téléphone).
- Le répondeur du PC répond par un document `faucon-donnees-AAAA-MM-JJ-HHMM.json`, légende
  `Faucon : données du PC…` précédée de l'étiquette du poste, contenu `{"faucon":1,"genere":<secondes>,"pc":{relevé}}`
  où `pc` est la sortie de `releve.nettoyer()` (exemple : clés `etat`, `memoire`, `processeur`, `groupes`,
  `conseils`, `materiel`, `sante`, `disques`, `stats.jour`…).
- L'application masque ces deux messages dans son fil, télécharge le document et l'affiche en écrans natifs.
