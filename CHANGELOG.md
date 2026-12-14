# Journal des versions

Les versions de Williams pour Android, de la plus récente à la plus ancienne. Chaque version a son étiquette
`v<version>` dans le dépôt et son APK signée dans les [Releases](https://github.com/nyawuwe/williams/releases).
Le code de version Android croît d’une version à l’autre : c’est le premier argument de `mobile/construire-2.sh`.

## 3.0.11 (14/12/2026, code de version 20)

- Changer de panneau saccade nettement moins, surtout depuis la discussion en pleine largeur : le panneau change de
  forme d’un seul bloc au lieu de refaire sa mise en page à chaque image. L’ouverture de la pastille de l’Accueil
  demande moins de travail.
- Le Poste prend le style des autres panneaux : boutons à l’encre, barre des cinq vues sur une seule ligne avec la
  pastille glissante, un seul accent.
- Pièce jointe : le trombone est visible au téléphone. Le document choisi attend au-dessus du champ, avec son nom,
  sa nature et sa taille, et part avec le texte quand on touche Envoyer, sous son vrai nom. Un échec garde la pièce
  et rend le texte.
- Un message envoyé pendant que la liaison se refait ne fige plus la page : la bulle arrive quand il est parti, ou
  « non envoyé » avec Réessayer.
- Les notifications portent la boule de Williams et son halo, en rose.
- Médias : une grille serrée de vignettes carrées, rangées par mois, avec les vraies images ; les autocollants vont
  avec les images.

## 3.0.10 (13/12/2026, code de version 19)

- Le Poste pilote le PC relié, en cinq vues : Relevé (état, ce qui consomme, onglets du navigateur, conseils,
  disques, matériel, commandes), Traitements (la file du PC), Nettoyage (envoi à la corbeille confirmé),
  Statistiques (journée, période, calendrier de 35 jours, export CSV) et Réglages du PC (alertes, démarrage, seuils,
  liaison directe). Ce qui arrête, ferme ou supprime se confirme d’un second appui.
- Six commandes du PC : verrouiller et mettre en veille (confirmés), volume, luminosité, ouverture d’un document
  récent et seuils d’alerte de Williams. Tant que la passerelle du PC ne les connaît pas, la section le dit. Une
  notification signale une mesure qui dépasse son seuil deux relevés de suite.
- L’Accueil résume le PC et les réponses non lues sous Williams ; le dock dit qui vient de répondre.
- Discussion : tout l’historique en remontant le fil, recherche dans tout l’historique, épinglés, envoi refusé
  gardé avec Réessayer, bandeau hors ligne et bouton « Bas du fil », texte sélectionnable, « Part ainsi » avant
  l’envoi.
- Appairage : code de huit caractères avec compte à rebours, « Copier le code et ouvrir WhatsApp », et nouveau code
  demandé seul avant l’expiration, pour le numéro saisi.
- Médias rangés par mois, visages des agents et leurs sujets, transfert d’un vocal ou d’un autocollant sans
  commentaire.
- Au téléphone, Williams en grand en tête des Réglages ; la boule du chargement prend l’étoile et le halo.
- « Pensif » rejoint les sentiments : après un envoi, Williams réfléchit jusqu’à la réponse.
- Émotion : un message tapé depuis un autre appareil, qui cite et finit par une ligne d’émotion, n’est plus
  attribué au poste ; « ravie », « joyeux » et « neutre » sont reconnus.

## 3.0.9 (13/12/2026, code de version 18)

- Au téléphone, la discussion va d’un bord à l’autre de l’écran : bulles et champ de saisie à 6 px du bord. Le
  bureau ne change pas.
- Émotion : chaque message écrit à techlead ou à agy se termine par une courte consigne qui demande une dernière
  ligne « émotion : X, geste : Y ». Williams joue l’émotion à l’arrivée de la réponse et retire consigne et ligne de
  ce qu’il affiche, transferts compris ; WhatsApp, lui, les montre.
- Un interrupteur « Émotion », en tête des Réglages, coupe le tout ; il est actif par défaut et garde le choix.
- Au téléphone, le panneau attend la fin de la glissade de la pastille pour changer de forme : la barre reste
  fluide.
- Une relecture a fait corriger quatre défauts de l’émotion : réponse du poste terminée par un retour à la ligne ou
  qui cite, transfert d’un texte terminé par un retour à la ligne (le cœur refuse aussi de transférer un texte qui
  n’est pas le début de l’original), « Émotion : OK » qui n’est pas un sentiment de Williams et reste affiché,
  citation coupée à 300 caractères.

## 3.0.8 (12/12/2026, code de version 17)

- Le fil montre toujours tous les échanges : seule la recherche masque, et « Reprendre » un sujet ouvre le fil
  complet sur son message.
- L’effet liquide (`liquide.js`) gagne toute l’application : vues du fil, types de média, sentiment, boutons et
  panneaux.
- Dix défauts corrigés, dont le micro tenu qui perdait son agrandissement et un bouton resté tassé avec deux
  doigts.

## 3.0.7 (12/12/2026, code de version 16)

- La pastille de la barre de navigation glisse, dépasse un peu sa cible puis revient, se tasse puis gonfle.
- L’icône change de couleur là où passe la pastille ; la pastille active n’est plus voilée de gris au toucher.
- À l’ouverture d’un panneau, l’effet de verre ne se recalcule plus à chaque image.

## 3.0.6 (12/12/2026, code de version 15)

- La boule de chargement est Williams lui-même, endormi et en lévitation, tiré de son propre dessin.
- La barre de navigation glisse d’un onglet à l’autre au lieu de changer d’un coup.
- Une cause de lenteur corrigée : le rafraîchissement au repos n’était jamais épargné.

## 3.0.5 (12/12/2026, code de version 14)

- Le destinataire d’un envoi est retenu d’une session à l’autre : les messages envoyés ne disparaissent plus du fil.
- Une ouverture depuis une notification ne reste plus bloquée sur le chargement.
- Nouvelle page de chargement : Williams en boule, endormi, qui flotte, avec un message et Réessayer si l’attente
  dure.

## 3.0.4 (11/12/2026, code de version 13)

- Un vocal interrompu par le système (appel, geste) n’est plus envoyé ; l’envoi est vérifié dès le début de
  l’enregistrement, et le micro se libère quand l’application passe en arrière-plan.
- Le micro arrive aussi dans la discussion.
- Chaque destinataire garde son brouillon ; Entrée pendant une saisie prédictive n’envoie plus.
- « Messages plus anciens » ne saute ni ne double plus de message.
- Un envoi réussi n’est plus remis dans le champ ; les actions sans effet ne sont plus proposées.
- Accessibilité : actions d’un message joignables au lecteur d’écran, police du champ, réponse lue d’un seul tenant.
- Les réglages montrent Williams en grand.

## 3.0.3 (11/12/2026, code de version 12)

- Le vocal s’enregistre en mono, à 44,1 kHz et 96 kbit/s, au lieu de la qualité téléphonique de 8 kHz.

## 3.0.2 (11/12/2026, code de version 11)

- Faire glisser un message le cite au-dessus du champ, avec un repère et une double vibration.
- Le champ de saisie n’a plus de limite : il grandit jusqu’à six lignes, puis défile.
- Le fond dérive en douceur et les panneaux naissent du bouton touché.
- Messages vocaux : enregistrement et envoi depuis la pastille de l’accueil, lecture des vocaux reçus.
- Nouvelles autorisations : micro et vibration.

## 3.0.1 (11/12/2026, code de version 10)

- Nouvelle icône : Williams en boule avec son halo, capturés sur l’application dans leurs vraies couleurs.
- L’icône tient dans la zone sûre quel que soit le masque du lanceur ; la traînée grise d’un coin a disparu.

## 3.0 (11/12/2026, code de version 9)

- L’interface Williams devient celle de l’application Android : la page est embarquée dans l’application et
  branchée sur la conversation WhatsApp par un pont étroit (fil, envoi, pièces jointes, réactions, transfert,
  épingles, recherche, médias, état du poste).
- La démonstration web reprend la même interface. Dans le navigateur, les données restent simulées.
- L’application s’appelle Williams partout où on la voit, avec une nouvelle icône : Williams en boule.
- Pièce jointe par le sélecteur du système, brouillon restauré, lecture par le lecteur d’écran, démarrage sans
  page blanche.
- Aucun numéro dans le code : l’application sert le compte que l’on appaire, en saisissant son numéro dans
  l’onglet Appareils (il y reste mémorisé), et sa seule conversation avec lui-même.
