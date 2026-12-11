# Williams pour Android

L'application fait du téléphone un appareil connecté de votre propre compte WhatsApp, comme WhatsApp Web, et
affiche la conversation dans l'interface Williams, la même que la démonstration web de la racine du dépôt,
embarquée dans l'application.

Elle ne lit, ne garde et n'écrit que la conversation du propriétaire du compte avec lui-même (la conversation
« Moi » de WhatsApp). Tout autre événement est ignoré sans être stocké.

## Le compte servi

Aucun numéro de téléphone n'est écrit dans le code.

1. Dans Williams, ouvrez Appareils, saisissez votre numéro WhatsApp, indicatif du pays compris, puis touchez
   « Obtenir un code ».
2. Dans WhatsApp, ouvrez Appareils connectés, Connecter un appareil, puis « Connecter avec le numéro de
   téléphone », et saisissez le code.

L'appairage n'est accepté que pour le compte du numéro saisi. Ensuite, le compte servi est celui de l'appareil lié,
tel que WhatsApp le donne au cœur après l'appairage. Chacun peut donc installer l'application pour son propre
compte, et pour sa seule conversation avec lui-même. « Oublier cette session » retire l'appareil du compte et efface
tout.

## Architecture

| Partie | Rôle |
|---|---|
| `coeur/` (Go) | client WhatsApp (whatsmeow) lié par gomobile : appairage par code, filtre d'une seule conversation, base SQLite chiffrée (VFS adiantum), envoi, réaction, transfert, médias, historique à la demande, rejeu d'essai. Contrat avec l'interface : `CONTRAT.md` |
| `android/` (Java, sans Gradle) | `Principal` (activité unique : la page Williams dans une WebView, sous une politique de contenu stricte), `PontWilliams` (pont étroit entre la page et le cœur), `Lien` (événements, notifications), `Veille` et `Liaison` (connexion en arrière-plan), `Agents` (classement des messages), `Cle` (Keystore), `Fichiers` (FileProvider non exporté), `Visionneuse` |
| racine du dépôt | l'interface web Williams (`index.html` et ses scripts), copiée dans `android/assets/williams/` à chaque construction |

## Sécurité

- Une seule conversation : magasins de contacts, de réglages et de jetons neutralisés ; correspondances `@lid`
  gardées pour le seul compte appairé ; historique demandé pour sa conversation seulement ; envoi, réaction et
  transfert vers elle seulement.
- Réseau : le cœur ne parle qu'aux hôtes `whatsapp.net` et `whatsapp.com`, sans proxy. La page embarquée n'a
  aucun accès au réseau.
- Session : base chiffrée par une clé aléatoire de 32 octets, enveloppée par une clé AES-GCM du Keystore Android
  (alias `faucon-session`), rangée dans `no_backup` ; `allowBackup=false` et règles d'extraction qui excluent
  tout. Les médias de la conversation restent dans le stockage privé de l'application.
- Autorisations : celles de `android/AndroidManifest.xml`, rien d'autre ; photo, vidéo et document passent par
  le sélecteur du système.
- La liaison directe avec un poste (onglet Poste) suppose un compagnon installé sur le PC, qui n'est pas dans ce
  dépôt. Sans lui, ces écrans restent vides.

## Construire

Il faut Windows avec Git Bash (le script emploie `cygpath` et `pwd -W`), le SDK Android (build-tools 36.1.0,
plateforme android-36, NDK 27.0.12077973), Go 1.26, gomobile et un JDK récent.

```bash
bash construire-2.sh <code de version> <nom de version>          # APK livrée : arm64-v8a, non débogable
bash construire-2.sh <code de version> <nom de version> essai    # APK d'essai : x86_64, débogable, clé jetable
```

Les codes et noms de chaque version sont dans `../CHANGELOG.md`. Le cœur est refait (`go test`, puis
`gomobile bind`) dès qu'une source Go est plus récente que l'archive `build-coeur/faucon-coeur.aar`.

La signature de l'APK livrée attend `cle/faucon.jks` et son mot de passe dans `cle/mdp.txt` (alias `faucon`).
Ce dossier n'est jamais publié. Sans lui, le script s'arrête à la signature après avoir produit
`build-2/livree/aligne.apk`, non signée : signez-la avec votre propre clé (`apksigner sign`). Une mise à jour ne
s'installe par-dessus une version précédente que si la même clé les signe toutes les deux.

## Essai sur l'émulateur

L'APK d'essai rejoue `rejouer.json` posé dans `Android/data/pc.faucon.mobile/files/`, pièces au même niveau
(format dans `CONTRAT.md`). Rien ne part vers WhatsApp ; le rejeu est inerte dans l'APK livrée. Un essai
d'appairage ne se fait qu'avec votre propre numéro.

## Contrôles d'une version

- `aapt2 dump badging` : code et nom de version, autorisations du manifeste, pas d'`application-debuggable`,
  `native-code: 'arm64-v8a'`.
- `apksigner verify --print-certs` : le certificat attendu.
- `bash android/verifier.sh` : les sources Java compilent, sans construire l'APK.
