// Conversation avec Williams : le fil de messages et la saisie, affichés dans la partie Discussion du panneau.
// La démo répond elle-même; l'adaptateur Faucon échange avec le cœur de l'application.
(function (global) {
  'use strict';

  const SOURCE = global.SourceWilliams.active;
  const REEL = SOURCE.mode === 'faucon';
  const icone = (d) => `<svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true" focusable="false">${d}</svg>`;
  const ICONE_ENVOI = icone('<path d="M12 19V5"/><path d="m5 12 7-7 7 7"/>');
  const ICONE_PIECE = icone('<path d="m21.4 11.1-9.2 9.2a6 6 0 0 1-8.5-8.5l8.6-8.6a4 4 0 0 1 5.7 5.7l-8.6 8.6a2 2 0 0 1-2.8-2.8l8.5-8.5"/>');
  const ICONE_PLUS = icone('<circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/>');
  const ICONE_MICRO = icone('<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><path d="M12 19v3"/>');
  const ICONE_CITER = icone('<path d="M9 14 4 9l5-5"/><path d="M4 9h10a4 4 0 0 1 4 4v3"/>');
  // comme la 2.4.1 (ListeMessages.java) : glissement vers la droite pour citer, seuil et course en dp
  const GESTE_SEUIL = 56, GESTE_MAX = 84, GESTE_AMORTI = 0.65;
  const heureMaintenant = () => new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });

  // ---------- réponses simulées ----------
  // mots : expression cherchée dans le message (minuscules, sans accents) ; etapes : agents consultés, dans l'ordre ;
  // emotion et action : ce que fait le visage quand la réponse arrive ; textes : variantes servies à tour de rôle
  const f = ' ';   // espace fine insécable, avant ? et :
  const SCENES = [
    { mots: /(au revoir|a bientot|a plus|bye|bonne nuit|bonne soiree)/, etapes: ['Rédaction'], emotion: 'ravi', action: 'saluer',
      textes: ['Au revoir, et à bientôt. Je reste là si vous repassez.', 'Bonne soirée. Revenez quand vous voulez, je garde la lumière allumée.'] },
    { mots: /\b(merci|thanks)\b/, etapes: ['Rédaction'], emotion: 'ravi', action: 'clin',
      textes: ['Avec plaisir. C’est toujours agréable d’être utile.', 'Je vous en prie. Autre chose' + f + '?'] },
    { mots: /(qui es[- ]?tu|qui etes[- ]?vous|t'es qui|ton nom|votre nom|tu t'appelles|vous vous appelez|presente[- ]toi|presentez[- ]vous)/, etapes: ['Recherche', 'Rédaction'], emotion: 'ravi', action: 'oui',
      textes: ['Je m’appelle Williams. Je suis une démo' + f + ': un visage qui écoute, réfléchit avec quelques agents et vous répond. Pour l’instant, mes réponses sont préparées à l’avance.'] },
    { mots: /(aide|aider|que sais[- ]tu|que peux[- ]tu|tu sais faire|tu peux faire|comment (ca|tu) (marche|fonctionne)|a quoi tu sers)/, etapes: ['Recherche', 'Rédaction'], emotion: 'ravi', action: 'oui',
      textes: ['Dans cette démo, je peux vous saluer, répondre à quelques questions simples et changer d’expression selon la conversation. Essayez de me demander qui je suis, de me raconter une bonne nouvelle ou de me demander une blague.'] },
    { mots: /(blague|drole|rigol|marrant|humour|fais[- ]moi rire)/, etapes: ['Rédaction'], emotion: 'ravi', action: 'rire',
      textes: ['Pourquoi les plongeurs plongent-ils toujours en arrière' + f + '? Parce que sinon, ils tombent dans le bateau.', 'Que dit un escargot quand il croise une limace' + f + '? Oh, un nudiste.'] },
    { mots: /(triste|deprim|fatigue|pas le moral|mauvaise nouvelle|ca va pas|ca ne va pas|j'ai peur)/, etapes: ['Rédaction'], emotion: 'abattu', action: null,
      textes: ['Je suis désolé de l’entendre. Prenez le temps qu’il faut, je reste là si vous voulez en parler.'] },
    { mots: /(en colere|enerve|agace|marre|deteste|c'est nul)/, etapes: ['Recherche', 'Rédaction'], emotion: 'colere', action: 'non',
      textes: ['Voilà qui ne me plaît pas du tout. Dites-moi ce qui s’est passé, on va regarder ça ensemble, calmement.'] },
    { mots: /(bonne nouvelle|genial|super|bravo|reussi|gagne|felicit|incroyable)/, etapes: ['Rédaction'], emotion: 'surpris', action: 'oui',
      textes: ['Excellente nouvelle. Racontez-moi la suite, je veux tout savoir.', 'Ça alors. Bravo, vraiment.'] },
    { mots: /(\bcode|\bbug|programm|develop|\bscript|deploi|\bapi\b|serveur)/, etapes: ['Recherche', 'Code', 'Rédaction'], emotion: 'curieux', action: 'oui',
      textes: ['C’est un sujet pour l’agent Code. Décrivez le problème en une phrase, avec le message d’erreur s’il y en a un' + f + ': je vous dirai par où commencer.'] },
    { mots: /(meteo|il fait (beau|chaud|froid)|pleut|pluie|soleil)/, etapes: ['Recherche'], emotion: 'abattu', action: 'non',
      textes: ['Je n’ai pas de fenêtre sur le ciel d’ici. Le plus sûr reste de jeter un œil dehors' + f + ': vous me direz s’il fait beau.'] },
    { mots: /(ca va|comment vas[- ]tu|comment allez[- ]vous|la forme)/, etapes: ['Rédaction'], emotion: 'ravi', action: 'oui',
      textes: ['Très bien, merci. Un peu de lumière, beaucoup d’attention' + f + ': la journée commence bien. Et vous' + f + '?'] },
    { mots: /\b(bonjour|salut|bonsoir|coucou|hello|hey|yo)\b/, etapes: ['Rédaction'], emotion: 'ravi', action: 'saluer',
      textes: ['Bonjour. Content de vous lire. Que voulez-vous me dire aujourd’hui' + f + '?', 'Content de vous voir. Je vous écoute.'] },
  ];
  const DEFAUTS = [
    { etapes: ['Recherche', 'Rédaction'], emotion: 'curieux', action: 'clin',
      textes: ['Bonne question. Mes réponses sont simulées dans cette démo, mais votre message est bien arrivé. Essayez «' + f + 'bonjour' + f + '», «' + f + 'qui es-tu' + f + '» ou «' + f + 'raconte une blague' + f + '».'] },
    { etapes: ['Recherche', 'Rédaction'], emotion: 'calme', action: 'non',
      textes: ['Je n’ai pas encore de réponse préparée pour ça. Demandez-moi plutôt ce que je sais faire.'] },
    { etapes: ['Recherche', 'Code', 'Rédaction'], emotion: 'curieux', action: null,
      textes: ['Intéressant. Je réfléchis encore à celle-là. En attendant, je peux vous raconter une blague.'] },
  ];
  const attendre = (ms) => new Promise((r) => setTimeout(r, ms));
  let tourDefaut = 0;

  // Démo Williams : pour essayer avec un vrai modèle, branchez votre modèle ici.
  async function repondre(message, historique, signaler) {
    const t = message.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[’`]/g, '\'').toLowerCase();
    const scene = SCENES.find((s) => s.mots.test(t)) || DEFAUTS[tourDefaut++ % DEFAUTS.length];
    for (const nom of scene.etapes) { signaler(nom); await attendre(700 + Math.random() * 400); }
    scene.tour = (scene.tour || 0) + 1;
    return { texte: scene.textes[(scene.tour - 1) % scene.textes.length], emotion: scene.emotion, action: scene.action };
  }

  // ---------- interface ----------
  // Le fil, la saisie et les outils du fil se montent dans le conteneur fourni (la partie Discussion du panneau).
  // Ordinateur : le fil à gauche, une colonne d'outils à droite, tout visible. Téléphone : une rangée de vues
  // (Fil, Recherche, Épinglés et pièces, Outils) remplace la colonne. Rien ne flotte au-dessus du fil.
  // options : choisirEmotion(cle), jouerAction(cle), emotion() = émotion courante,
  // statut(s) = repos, reflechit ou nouveau, etape(nom) = agent consulté (null : fini), visible() = fil affiché
  function monter(conteneur, options) {
    const ICONE_RETOUR = icone('<path d="m15 18-6-6 6-6"/>');
    conteneur.innerHTML =
      '<div class="conv" data-vue="fil">' +
        '<div class="conv-vues" role="tablist" aria-label="Vues de la discussion">' +
          '<button type="button" role="tab" data-conv-vue="fil" aria-selected="true">Fil</button>' +
          '<button type="button" role="tab" data-conv-vue="recherche" aria-selected="false">Recherche</button>' +
          '<button type="button" role="tab" data-conv-vue="epingles" aria-selected="false">Épinglés et pièces</button>' +
          '<button type="button" role="tab" data-conv-vue="outils" aria-selected="false">Outils</button>' +
        '</div>' +
        '<div class="conv-principal">' +
          '<div class="conv-fil" role="log" aria-live="polite"></div>' +
          '<p class="conv-vide" hidden>Aucun message ne correspond à cette recherche.</p>' +
          '<div class="conv-citation" hidden><span class="conv-citation-texte"></span><button type="button" class="conv-citation-retirer" aria-label="Retirer la citation">' + icone('<path d="M18 6 6 18"/><path d="m6 6 12 12"/>') + '</button></div>' +
          '<div class="conv-aperçu" role="status"></div>' +
          '<form class="conv-saisie" autocomplete="off"><div class="conv-champ">' +
            '<select name="destinataire" class="conv-destinataire" aria-label="Destinataire"><option>Williams</option><option>Recherche</option><option>Rédaction</option><option>Code</option><option>Agenda</option></select>' +
            '<textarea name="message" rows="1" placeholder="Écrire à Williams" aria-label="Message pour Williams" enterkeyhint="send" data-focus></textarea>' +
            `<button type="button" class="conv-joindre" data-conv="joindre" aria-label="Joindre une pièce">${ICONE_PIECE}</button><button type="submit" class="conv-envoyer" aria-label="Envoyer" disabled>${ICONE_ENVOI}</button>` +
            // champ vide : le micro remplace le bouton d'envoi (application seulement : la démo n'enregistre rien)
            (REEL ? `<button type="button" class="conv-micro" aria-label="Message vocal, maintenir pour enregistrer" hidden>${ICONE_MICRO}</button>` : '') + '</div></form>' +
        '</div>' +
        '<aside class="conv-cote" aria-label="Outils du fil">' +
          '<section class="conv-detail" hidden aria-labelledby="conv-detail-titre"></section>' +
          '<section class="conv-bloc" data-bloc="recherche"><h3>Rechercher dans le fil</h3>' +
            '<input type="search" data-recherche placeholder="Un mot, une pièce" aria-label="Rechercher dans les messages et les pièces">' +
            '<p class="conv-compte" data-recherche-compte></p></section>' +
          '<section class="conv-bloc" data-bloc="recherche"><h3>Filtrer</h3><div class="conv-filtres">' +
            '<label>Échanges<select data-filtre-agent aria-label="Filtrer par agent"><option value="tout">Tout l’équipage</option></select></label>' +
            '<label>Sujet<select data-filtre-sujet aria-label="Filtrer par sujet"><option value="tout">Tous les sujets</option></select></label></div></section>' +
          '<section class="conv-bloc" data-bloc="epingles"><h3>Épinglés</h3><div class="conv-pins"></div></section>' +
          '<section class="conv-bloc" data-bloc="epingles"><h3>Pièces jointes</h3><div class="conv-pieces"></div></section>' +
          '<section class="conv-bloc" data-bloc="outils"><h3>Outils du fil</h3><div class="conv-outils">' +
            '<button type="button" data-conv="anciens">Messages plus anciens</button><button type="button" data-conv="bas">Bas du fil <span data-nouveaux></span></button>' +
            '<button type="button" data-conv="galerie">Galerie des médias</button>' +
            '<button type="button" data-conv="hors-ligne" aria-pressed="false">Liaison en ligne</button>' +
            '<button type="button" data-conv="recevoir">Simuler un message reçu</button>' +
            '<label class="conv-piece">Joindre une pièce<input type="file" data-piece aria-label="Choisir une pièce de démonstration"></label>' +
          '</div></section>' +
        '</aside>' +
      '</div>';
    const racineConv = conteneur.querySelector('.conv');
    const fil = conteneur.querySelector('.conv-fil'), form = conteneur.querySelector('form');
    const champ = form.elements.message, envoi = conteneur.querySelector('.conv-envoyer');
    const microConv = conteneur.querySelector('.conv-micro');
    const defiler = () => { fil.scrollTop = fil.scrollHeight; };
    // le fil est monté caché : la première fois qu'il prend une hauteur, il s'ouvre sur le dernier message ; ensuite,
    // quand il change de taille (rotation, clavier), qui lisait le dernier message le garde sous les yeux
    let dejaVu = false, collerEnBas = true;
    fil.addEventListener('scroll', () => { collerEnBas = fil.scrollHeight - fil.scrollTop - fil.clientHeight < 48; }, { passive: true });
    new ResizeObserver(() => {
      if (fil.clientHeight <= 0) return;
      if (!dejaVu || collerEnBas) defiler();
      dejaVu = true;
    }).observe(fil);
    const reduit = matchMedia('(prefers-reduced-motion: reduce)');
    const ajouter = (classe, texte) => {
      const el = document.createElement('div'); el.className = classe;
      if (texte) el.textContent = texte;
      fil.appendChild(el); defiler(); return el;
    };
    const filtreAgent = conteneur.querySelector('[data-filtre-agent]');
    const filtreSujet = conteneur.querySelector('[data-filtre-sujet]');
    const pins = conteneur.querySelector('.conv-pins');
    const pieces = conteneur.querySelector('.conv-pieces');
    const detail = conteneur.querySelector('.conv-detail');
    const citation = conteneur.querySelector('.conv-citation');
    const apercu = conteneur.querySelector('.conv-aperçu');
    const vide = conteneur.querySelector('.conv-vide');
    const barreRecherche = conteneur.querySelector('[data-recherche]');
    const compteRecherche = conteneur.querySelector('[data-recherche-compte]');
    const destinataire = form.elements.destinataire;
    if (REEL) {
      destinataire.replaceChildren();
      for (const a of SOURCE.agents()) {
        const option = new Option(a.id === 'kevin' ? 'Note' : a.nom, a.id);
        destinataire.add(option);
      }
      destinataire.value = SOURCE.preference('destinataire') || 'techlead';
      if (!destinataire.value) destinataire.value = 'techlead';
      const precedent = SOURCE.preference('brouillon_' + destinataire.value);
      if (precedent) champ.value = precedent;
    }
    let agentActif = 'tout', sujetActif = 'tout', citationActive = null, offsetAncien = 0, nonLus = 0,
      enLigne = REEL ? SOURCE.etat().connecte || SOURCE.etat().rejeu : true, recherche = '';
    let jourRendu = '';
    const brouillons = new Map();
    // messages partis d'ici (texte, vocal, pièce) et réponses écrites ici : ils restent visibles sous le filtre actif au
    // moment de l'envoi. Un message de Kevin est classé à son auteur (« Moi »), pas à l'agent à qui il écrit : sans
    // cela, il disparaissait du fil filtré sur cet agent dès la réponse suivante, qui réapplique les filtres.
    // Limite connue (LISEZMOI 09) : le cœur ne donne un `groupe` fiable qu'aux destinataires techlead et agy (seuls
    // préfixés par prefixe()) ; pour les autres (note, garde, prime, releve, une session), un message gardé seulement
    // en mémoire redisparaissait dès le redémarrage de l'application. `garde_envois` persiste donc, par préférence,
    // les cent derniers destinataires choisis pour un envoi, relus ici pour reconstituer `gardes` au montage.
    const gardes = new Map();
    const persisterGarde = (id, dest) => {
      if (!REEL || !dest) return;
      try {
        const liste = JSON.parse(SOURCE.preference('garde_envois') || '[]');
        liste.push([String(id), dest]);
        SOURCE.preference('garde_envois', JSON.stringify(liste.slice(-200)));
      } catch (erreur) { /* reste en mémoire pour cette seule session */ }
    };
    const garder = (id, dest) => {
      if (id == null) return;
      gardes.set(String(id), { agents: new Set([agentActif, dest].filter(Boolean)), sujet: sujetActif });
      persisterGarde(id, dest);
    };
    // reporté après le montage (setTimeout 0) : un appel synchrone de plus ici retardait tout ce qui suit dans
    // monter() (majDestinataire, les écouteurs), jusqu'à concurrencer le premier rendu de la page
    if (REEL) {
      setTimeout(() => {
        try {
          for (const [id, dest] of JSON.parse(SOURCE.preference('garde_envois') || '[]')) {
            gardes.set(String(id), { agents: new Set([dest].filter(Boolean)), sujet: 'tout' });
          }
        } catch (erreur) { /* repart sans historique de destination */ }
      }, 0);
    }
    const dansFiltres = (id, agent, groupe, sujet) => {
      const g = gardes.get(String(id));
      return (agentActif === 'tout' || agent === agentActif || (groupe && groupe === agentActif) || Boolean(g?.agents.has(agentActif)))
        && (sujetActif === 'tout' || sujet === sujetActif || g?.sujet === sujetActif);
    };
    const nomsAgents = new Map(SOURCE.agents().map((a) => [a.id, a.nom]));
    for (const [id, nom] of nomsAgents) {
      const option = document.createElement('option'); option.value = id; option.textContent = nom; filtreAgent.appendChild(option);
    }
    // vues du téléphone ; sur ordinateur, la colonne montre tout et ces boutons sont masqués
    let vueAvantDetail = 'fil';
    function montrerVue(v) {
      racineConv.dataset.vue = v;
      for (const b of conteneur.querySelectorAll('[data-conv-vue]')) b.setAttribute('aria-selected', String(b.dataset.convVue === v));
      if (v === 'fil') requestAnimationFrame(defiler);
    }
    conteneur.querySelector('.conv-vues').addEventListener('click', (ev) => {
      const b = ev.target.closest('[data-conv-vue]'); if (!b) return;
      fermerDetail(); montrerVue(b.dataset.convVue);
    });
    const apparaitre = (el) => { if (!reduit.matches) el.classList.add('apparait'); };

    function texteFormate(parent, texte) {
      const re = /(https?:\/\/[^\s<]+|\*[^*]+\*|`[^`]+`)/g;
      let debut = 0;
      for (const m of texte.matchAll(re)) {
        parent.append(document.createTextNode(texte.slice(debut, m.index)));
        const morceau = m[0];
        if (/^https?:\/\//.test(morceau)) {
          const a = document.createElement('a'); a.href = morceau.replace(/[.,;:!?»]+$/, '');
          a.textContent = a.href; a.target = '_blank'; a.rel = 'noopener noreferrer';
          if (REEL) a.addEventListener('click', (ev) => { ev.preventDefault(); SOURCE.ouvrirLien(a.href); });
          parent.appendChild(a);
        } else {
          const e = document.createElement(morceau[0] === '*' ? 'strong' : 'code');
          e.textContent = morceau.slice(1, -1); parent.appendChild(e);
        }
        debut = m.index + morceau.length;
      }
      parent.append(document.createTextNode(texte.slice(debut)));
    }
    // la seule fabrique de bulles : messages chargés, rechargés, envoyés, reçus, réponses et phrases pilotées.
    // La bulle et son bouton d'actions sont côte à côte ; les actions s'ouvrent SOUS la bulle, dans le fil.
    function messageElement(m, sansJour = false) {
      const article = document.createElement('article');
      article.className = `conv-message${m.accuse ? ' conv-accuse' : ''}`;
      article.dataset.id = m.id; article.dataset.agent = m.agent; article.dataset.groupe = m.groupe || ''; article.dataset.sujet = m.sujet; article.dataset.auteur = m.auteur;
      if (!sansJour && jourRendu !== m.jour) {
        const separateur = document.createElement('div'); separateur.className = 'conv-jour'; separateur.setAttribute('role', 'separator');
        separateur.textContent = m.jour; fil.appendChild(separateur); jourRendu = m.jour;
      }
      if (m.accuse) {
        const compact = document.createElement('p'); compact.className = 'conv-accuse-texte';
        compact.textContent = REEL ? `Reçu${f}: ${m.texte}` : `Reçu, accusé simulé${f}: ${m.texte}`; article.appendChild(compact);
        fil.appendChild(article); return article;
      }
      if (m.auteur !== 'vous') {
        const tete = document.createElement('div'); tete.className = 'conv-message-tete';
        tete.textContent = m.auteur === 'williams' ? 'Williams' : (nomsAgents.get(m.agent) || 'Williams');
        article.appendChild(tete);
      }
      const rangee = document.createElement('div'); rangee.className = 'conv-rangee';
      const bulle = document.createElement('div'); bulle.className = `msg ${m.auteur === 'vous' ? 'msg-vous' : 'msg-williams'}`;
      if (m.citation) {
        const cite = document.createElement('button'); cite.type = 'button'; cite.className = 'conv-cite';
        cite.textContent = m.citation.texte; cite.setAttribute('aria-label', `Aller au message cité${f}: ${m.citation.texte}`);
        cite.addEventListener('click', () => allerAu(m.citation.id)); bulle.appendChild(cite);
      }
      const texte = document.createElement('div'); texte.className = 'conv-texte'; texte.dataset.plein = m.texte;
      texteFormate(texte, m.texte); bulle.appendChild(texte);
      if (m.texte.split('\n').length > 12 || m.texte.length > 700) {
        texte.classList.add('replie');
        const lire = document.createElement('button'); lire.type = 'button'; lire.className = 'conv-lire';
        lire.textContent = 'Lire la suite'; lire.addEventListener('click', () => {
          texte.classList.toggle('replie'); lire.textContent = texte.classList.contains('replie') ? 'Lire la suite' : 'Réduire';
        }); bulle.appendChild(lire);
      }
      if (m.piece) {
        const piece = document.createElement('button'); piece.type = 'button'; piece.className = 'conv-piece-carte';
        piece.textContent = `${m.piece.nom}, ${m.piece.type}, ${m.piece.taille}`;
        piece.dataset.piece = m.type; piece.addEventListener('click', () => ouvrirPiece(m)); bulle.appendChild(piece);
      }
      const statut = document.createElement('span'); statut.className = 'conv-statut';
      const aVerifier = m.statut === 'À vérifier' || m.statut === 'Refusé';
      statut.textContent = m.auteur === 'vous' && m.statut ? `${m.heure}, ${aVerifier ? 'à vérifier' : m.statut}` : m.heure;
      if (aVerifier) statut.dataset.etat = 'verifier';
      bulle.appendChild(statut);
      rangee.appendChild(bulle);
      article.appendChild(rangee);
      if (m.reactions?.length) {
        const reactions = document.createElement('div'); reactions.className = 'conv-reactions';
        for (const r of m.reactions) { const b = document.createElement('button'); b.type = 'button'; b.textContent = r; b.setAttribute('aria-label', `Retirer la réaction ${r}`); b.addEventListener('click', () => reagir(m.id, r)); reactions.appendChild(b); }
        article.appendChild(reactions);
      }
      ajouterActions(rangee, bulle, m, article);
      fil.appendChild(article); return article;
    }
    // réponse de Williams écrite mot à mot dans sa bulle ; drapeaux : reponse, pilote (lus par les captures)
    async function taper(m, drapeaux) {
      const article = messageElement(m); apparaitre(article);
      const bulle = article.querySelector('.msg'), zone = bulle.querySelector('.conv-texte');
      Object.assign(bulle.dataset, drapeaux);
      // le fil est une zone annoncée : pendant l'écriture mot à mot, le lecteur d'écran attend la phrase entière
      fil.setAttribute('aria-busy', 'true');
      zone.replaceChildren(); defiler();
      for (const mot of String(m.texte).split(/\s+/)) {
        const s = document.createElement('span'); s.textContent = (zone.childNodes.length ? ' ' : '') + mot;
        zone.appendChild(s); defiler();
        await attendre(/[.,?:;»]$/.test(mot) ? 165 : 58);
      }
      zone.replaceChildren(); texteFormate(zone, m.texte);   // le texte fini garde ses liens et son code
      bulle.dataset.complete = 'true'; fil.removeAttribute('aria-busy'); defiler();
      appliquerFiltres();
      return article;
    }
    function afficherListe(messages, ajouterAuDebut = false) {
      const enfantsAvant = fil.children.length;
      const hauteurAvant = fil.scrollHeight, jourAvant = jourRendu;
      jourRendu = ajouterAuDebut ? '' : jourRendu;
      for (const m of messages) messageElement(m);
      if (ajouterAuDebut) {
        const ajoutes = [...fil.children].slice(enfantsAvant);
        for (const el of ajoutes.reverse()) fil.insertBefore(el, fil.firstChild);
        fil.scrollTop += fil.scrollHeight - hauteurAvant;
        jourRendu = jourAvant;
      } else if (collerEnBas || messages.some((m) => m.auteur === 'vous')) defiler();   // qui lit plus haut n'est pas ramené en bas
      appliquerFiltres();
    }
    function allerAu(id) {
      let cibleM = fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`);
      if (!cibleM || cibleM.hidden) {
        agentActif = 'tout'; sujetActif = 'tout'; filtreAgent.value = 'tout'; filtreSujet.value = 'tout';
        recherche = ''; barreRecherche.value = ''; appliquerFiltres(); cibleM = fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`);
      }
      // message plus ancien que le fil chargé : on remonte par pages jusqu'à lui (filtres déjà levés plus haut)
      for (let tour = 0; !cibleM && tour < 50; tour++) {
        const { ajout, reste } = chargerPlusAnciens();
        if (ajout.length) afficherListe(ajout.reverse(), true);
        boutonAnciens.disabled = !reste;
        cibleM = fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`);
        offsetAncien = fil.querySelectorAll('.conv-message').length;
        if (!reste) break;
      }
      montrerVue('fil');
      cibleM?.scrollIntoView({ behavior: reduit.matches ? 'instant' : 'smooth', block: 'center' });
      if (cibleM) { cibleM.classList.add('surbrillance'); setTimeout(() => cibleM.classList.remove('surbrillance'), 1400); }
    }
    // « Messages plus anciens » : la suite se repère par l'id du plus ancien message affiché, dans le fil complet,
    // jamais par un décalage compté sur une liste filtrée (qui sautait des messages) ni fixé à l'avance (que chaque
    // message arrivé depuis décalait, d'où des doublons). Rend les messages ajoutés, du plus récent au plus ancien.
    const passeFiltres = (m) => dansFiltres(m.id, m.agent, m.groupe, m.sujet);
    function chargerPlusAnciens(voulus = 20) {
      const affiches = new Set([...fil.querySelectorAll('.conv-message')].map((el) => el.dataset.id));
      const repere = fil.querySelector('.conv-message')?.dataset.id;
      let offset = 0, page;
      if (repere) {
        for (;;) {
          page = SOURCE.messages({ offset, limite: 100 });
          const i = page.findIndex((x) => String(x.id) === repere);
          if (i >= 0) { offset += i + 1; break; }
          offset += page.length;
          if (page.length < 100) { offset = 0; break; }   // repère disparu : on repart du début, les doublons sont écartés
        }
      }
      const ajout = [];
      let visibles = 0, parcourus = 0;
      do {
        page = SOURCE.messages({ offset, limite: 20 });
        offset += page.length; parcourus += page.length;
        for (const m of page) if (!affiches.has(String(m.id))) { affiches.add(String(m.id)); ajout.push(m); if (passeFiltres(m)) visibles++; }
      } while (page.length === 20 && visibles < voulus && parcourus < 500);
      return { ajout, reste: SOURCE.messages({ offset, limite: 1 }).length > 0 };
    }
    const correspond = (el) => !recherche || sansAccentsConv(el.querySelector('.conv-texte')?.dataset.plein + ' ' + (el.querySelector('.conv-piece-carte')?.textContent || '') + ' ' + (el.querySelector('.conv-accuse-texte')?.textContent || '')).includes(recherche);
    function appliquerFiltres() {
      let n = 0;
      for (const m of fil.querySelectorAll('.conv-message')) {
        m.hidden = !(dansFiltres(m.dataset.id, m.dataset.agent, m.dataset.groupe, m.dataset.sujet) && correspond(m));
        if (!m.hidden) n++;
      }
      // les séparateurs de jour sans message visible disparaissent avec eux
      for (const j of fil.querySelectorAll('.conv-jour')) {
        let s = j.nextElementSibling, visible = false;
        while (s && !s.classList.contains('conv-jour')) { if (s.classList.contains('conv-message') && !s.hidden) { visible = true; break; } s = s.nextElementSibling; }
        j.hidden = !visible;
      }
      fil.querySelector('.suggestions')?.toggleAttribute('hidden', Boolean(recherche));
      vide.hidden = n > 0;
      vide.textContent = recherche || agentActif !== 'tout' || sujetActif !== 'tout' ? 'Aucun message ne correspond à cette recherche.' : 'Aucun message pour l’instant.';
      fil.hidden = n === 0;   // fil vide : le message prend sa place en haut, plutôt que tout en bas
      compteRecherche.textContent = recherche ? `${n} message${n > 1 ? 's' : ''} sur ${fil.querySelectorAll('.conv-message').length}` : '';
    }
    function majSujets() {
      const sujets = agentActif === 'tout' ? [...new Set(SOURCE.tousLesMessages().map((m) => m.sujet))] : SOURCE.sujets(agentActif);
      filtreSujet.replaceChildren(new Option('Tous les sujets', 'tout'));
      for (const sujet of sujets) filtreSujet.add(new Option(sujet, sujet));
      if (![...filtreSujet.options].some((x) => x.value === sujetActif)) sujetActif = 'tout';
      filtreSujet.value = sujetActif;
    }
    function selectionner(agent, sujet = 'tout') {
      agentActif = agent === 'tout' || nomsAgents.has(agent) ? agent : [...nomsAgents].find(([, nom]) => nom === agent)?.[0] || 'tout';
      sujetActif = sujet; filtreAgent.value = agentActif; majSujets();
      SOURCE.marquerLus(agentActif); appliquerFiltres();
      global.WilliamsUI?.actualiserAgents();
      if (agentActif !== 'tout') {
        const nom = nomsAgents.get(agentActif);
        const valeur = REEL ? agentActif : nom;
        if (nom && ![...destinataire.options].some((x) => x.value === valeur)) destinataire.add(new Option(nom, valeur));
        // même passage qu'un choix dans la liste : le brouillon en cours reste à son destinataire, celui du nouveau revient
        if (nom) { if (valeur !== destinataire.value) changerDestinataire(valeur); else majDestinataire(); }
      }
      montrerVue('fil');
    }
    function afficherEpingles() {
      pins.replaceChildren();
      const liste = SOURCE.tousLesMessages().filter((x) => x.epingle);
      if (!liste.length) { const p = document.createElement('p'); p.className = 'conv-note'; p.textContent = 'Aucun message épinglé.'; pins.appendChild(p); }
      for (const m of liste) {
        const b = document.createElement('button'); b.type = 'button'; b.className = 'conv-lien-message';
        b.textContent = m.texte.slice(0, 80); b.setAttribute('aria-label', `Aller au message épinglé${f}: ${m.texte.slice(0, 80)}`);
        b.addEventListener('click', () => allerAu(m.id)); pins.appendChild(b);
      }
    }
    function afficherPieces() {
      pieces.replaceChildren();
      for (const m of SOURCE.media().slice(0, 8)) {
        const b = document.createElement('button'); b.type = 'button'; b.className = 'conv-lien-message';
        const nom = document.createElement('span'); nom.textContent = m.piece.nom;
        const info = document.createElement('span'); info.className = 'conv-note'; info.textContent = `${m.piece.type}, ${m.piece.taille}, ${m.jour.toLocaleLowerCase('fr')}`;
        b.append(nom, info); b.addEventListener('click', () => ouvrirPiece(m)); pieces.appendChild(b);
      }
    }
    // détail (pièce, transfert, informations) : dans la colonne sur ordinateur, à la place du fil sur téléphone
    function afficherDetail(titreTexte, contenu) {
      detail.replaceChildren(); detail.hidden = false;
      const tete = document.createElement('div'); tete.className = 'conv-detail-tete';
      const titre = document.createElement('h3'); titre.id = 'conv-detail-titre'; titre.textContent = titreTexte;
      const fermerB = document.createElement('button'); fermerB.type = 'button'; fermerB.className = 'conv-detail-fermer';
      fermerB.innerHTML = ICONE_RETOUR + '<span>Fermer</span>'; fermerB.addEventListener('click', () => { fermerDetail(); montrerVue(vueAvantDetail); });
      tete.append(titre, fermerB); detail.append(tete, contenu);
      if (racineConv.dataset.vue !== 'detail') vueAvantDetail = racineConv.dataset.vue;
      montrerVue('detail'); racineConv.dataset.detail = 'true';
      detail.scrollIntoView?.({ block: 'nearest' });
      fermerB.focus({ preventScroll: true });
    }
    function fermerDetail() { detail.hidden = true; detail.replaceChildren(); delete racineConv.dataset.detail; }
    function ouvrirPiece(m) {
      const medias = SOURCE.media();
      if (REEL) { SOURCE.ouvrirMedia(m, medias); return; }
      let index = Math.max(0, medias.findIndex((x) => x.id === m.id));
      const contenu = document.createElement('div'); contenu.className = 'conv-detail-corps';
      const details = document.createElement('p');
      const note = document.createElement('p'); note.className = 'conv-note';
      const barreMedia = document.createElement('div'); barreMedia.className = 'conv-outils';
      const mk = (t) => { const b = document.createElement('button'); b.type = 'button'; b.textContent = t; return b; };
      const precedent = mk('Précédent'), suivant = mk('Suivant'), recuperer = mk('Récupérer'), action = mk('Partager ou enregistrer'), lecture = mk('Lire'), aller = mk('Voir le message');
      const zoom = document.createElement('input'); zoom.type = 'range'; zoom.min = '1'; zoom.max = '3'; zoom.value = '1'; zoom.setAttribute('aria-label', 'Zoom de la visionneuse');
      const zoomLabel = document.createElement('span'); zoomLabel.className = 'conv-note'; zoomLabel.textContent = `Zoom 1${f}×`;
      zoom.addEventListener('input', () => { zoomLabel.textContent = `Zoom ${zoom.value}${f}×`; });
      const afficherP = () => {
        const element = medias[index]; details.textContent = `${element.jour}, ${element.piece.nom}, ${element.piece.type}, ${element.piece.taille}`;
        note.textContent = element.type === 'audio' ? 'Lecteur audio de démonstration.' :
          element.type === 'image' ? 'Visionneuse d’image de démonstration, zoom et navigation simulés.' :
          element.type === 'video' ? 'Visionneuse vidéo de démonstration.' :
          element.piece.type === 'HTML' ? 'Aperçu isolé. Aucun contenu local ni accès réseau.' : 'Aperçu du document de démonstration.';
        lecture.hidden = element.type !== 'audio';
        zoom.hidden = element.type !== 'image'; zoomLabel.hidden = element.type !== 'image';
      };
      precedent.addEventListener('click', () => { index = (index - 1 + medias.length) % medias.length; afficherP(); });
      suivant.addEventListener('click', () => { index = (index + 1) % medias.length; afficherP(); });
      recuperer.addEventListener('click', () => { note.textContent = 'Pièce disponible dans la simulation. Aucune récupération réseau.'; });
      action.addEventListener('click', () => { note.textContent = 'Partage et enregistrement restent simulés.'; });
      lecture.addEventListener('click', () => { lecture.textContent = lecture.textContent === 'Lire' ? 'Pause' : 'Lire'; note.textContent = 'Lecture audio simulée, sans fichier sonore.'; });
      aller.addEventListener('click', () => { fermerDetail(); allerAu(medias[index].id); });
      barreMedia.append(precedent, suivant, recuperer, action, lecture, aller);
      contenu.append(details, note, zoom, zoomLabel, barreMedia); afficherP(); afficherDetail('Aperçu de la pièce', contenu);
    }
    function reagir(id, reaction) {
      try {
        SOURCE.changement('reaction', { id, valeur: reaction });
      } catch (erreur) { apercu.textContent = erreur.message; return; }
      const m = SOURCE.tousLesMessages().find((x) => x.id === id);
      const ancien = fil.querySelector(`[data-id="${CSS.escape(id)}"]`);
      if (ancien && m) { const nouveau = messageElement(m, true); ancien.replaceWith(nouveau); }
    }
    function actionMessage(action, m, bouton, article) {
      if (action === 'reessayer') {
        if (REEL) {
          // le pont ne renvoie pas un message déjà parti : son texte revient dans le champ, prêt à repartir (avant, la
          // démarche levait une erreur que rien n'attrapait, et le bouton ne faisait rien)
          champ.value = m.texte; garderBrouillon(destinataire.value, champ.value); ajusterHauteur(); majEnvoi();
          if (m.citation?.id) {
            citationActive = { id: m.citation.id, texte: String(m.citation.texte || '').slice(0, 90) };
            citation.hidden = false; citation.querySelector('.conv-citation-texte').textContent = `En réponse à${f}: ${citationActive.texte}`;
          }
          apercu.textContent = 'Texte remis dans le champ. Vérifiez-le, puis envoyez-le à nouveau.';
          fermerMenus(); champ.focus(); return;
        }
        SOURCE.changement('statut', { id: m.id, valeur: 'envoyé' }); m.statut = 'envoyé';
        article.replaceWith(messageElement(m, true)); return;
      }
      if (action === 'retirer') {
        if (bouton.dataset.arme !== 'true') { bouton.dataset.arme = 'true'; bouton.textContent = 'Confirmer le retrait'; return; }
        SOURCE.changement('retirer', { id: m.id }); article.remove(); return;
      }
      if (action === 'citer') {
        citationActive = { id: m.id, texte: m.texte.slice(0, 90) };
        citation.hidden = false; citation.querySelector('.conv-citation-texte').textContent = `En réponse à${f}: ${citationActive.texte}`;
        if (nomsAgents.has(m.agent)) selectionner(m.agent, m.sujet);
        fermerMenus(); champ.focus(); return;
      }
      if (action === 'epingle') {
        SOURCE.changement('epingle', { id: m.id }); m.epingle = !m.epingle; afficherEpingles();
        bouton.textContent = m.epingle ? 'Désépingler' : 'Épingler'; return;
      }
      if (action === 'reaction') {
        const menu = article.querySelector('.conv-menu');
        if (menu.querySelector('.conv-reactions')) return;
        const choix = document.createElement('div'); choix.className = 'conv-reactions conv-reactions-choix';
        for (const r of ['👍', '❤️', '😂', '😮', '😢', '🙏']) {
          const b = document.createElement('button'); b.type = 'button'; b.textContent = r; b.setAttribute('aria-label', `Réagir avec ${r}`);
          b.addEventListener('click', () => { reagir(m.id, r); }); choix.appendChild(b);
        }
        menu.appendChild(choix); return;
      }
      if (action === 'copier') {
        if (REEL) {
          try { SOURCE.copier(m.texte); apercu.textContent = 'Texte copié.'; }
          catch (erreur) { apercu.textContent = erreur.message; }
          return;
        }
        if (!navigator.clipboard?.writeText) { apercu.textContent = 'Copie indisponible dans ce navigateur.'; return; }
        navigator.clipboard.writeText(m.texte).then(
          () => { apercu.textContent = 'Texte copié.'; },
          () => { apercu.textContent = 'La copie a été refusée par le navigateur.'; },
        );
        return;
      }
      if (action === 'transfert') {
        const contenu = document.createElement('form'); contenu.className = 'conv-transfert';
        contenu.innerHTML = `<label>Destinataire<select name="cible">${REEL
          ? '<option value="techlead">techlead</option><option value="agy">agy</option><option value="note">Note</option>'
          : '<option>Recherche</option><option>Rédaction</option><option>Code</option><option>Agenda</option>'}</select></label><label>Commentaire<textarea name="commentaire" rows="3" placeholder="Ajoutez un mot pour le destinataire"></textarea></label><p class="conv-aperçu-transfert"></p><button type="submit" class="conv-principal-bouton">${REEL ? 'Transférer' : 'Transférer en simulation'}</button>`;
        const apercuTransfert = contenu.querySelector('.conv-aperçu-transfert'), cibleT = contenu.elements.cible, commentaire = contenu.elements.commentaire;
        const maj = () => { apercuTransfert.textContent = `${cibleT.selectedOptions[0].textContent} recevra${f}: ${commentaire.value || m.texte.slice(0, 60)}`; };
        contenu.addEventListener('input', maj); maj();
        contenu.addEventListener('submit', (e) => {
          e.preventDefault();
          try {
            if (REEL) {
              const transfert = SOURCE.changement('transfert', { id: m.id, destinataire: cibleT.value, commentaire: commentaire.value });
              apparaitre(messageElement(transfert));
            } else {
              const texteTransfert = `${commentaire.value ? `${commentaire.value}\n` : ''}Message transféré${f}: ${m.texte}`;
              apparaitre(messageElement(SOURCE.changement('message', { texte: texteTransfert })));
            }
            defiler(); fermerDetail(); montrerVue('fil'); options.statut('nouveau');
          } catch (erreur) { apercuTransfert.textContent = erreur.message; }
        });
        fermerMenus(); afficherDetail('Transférer un message', contenu); return;
      }
      if (action === 'infos') {
        const contenu = document.createElement('dl'); contenu.className = 'conv-infos';
        for (const [label, valeur] of Object.entries({ Auteur: m.auteur === 'vous' ? 'Vous' : m.auteur === 'williams' ? 'Williams' : 'Agent', Agent: nomsAgents.get(m.agent) || 'Williams', Sujet: m.sujet, Nature: m.type, Heure: `${m.jour}, ${m.heure}`, Citation: m.citation?.texte || 'Aucune', Pièce: m.piece?.nom || 'Aucune', Réaction: m.reactions.join(' ') || 'Aucune', Épinglé: m.epingle ? 'Oui' : 'Non', Identifiant: m.id })) {
          const dt = document.createElement('dt'); dt.textContent = label; const dd = document.createElement('dd'); dd.textContent = valeur; contenu.append(dt, dd);
        }
        fermerMenus(); afficherDetail('Informations du message', contenu);
      }
    }
    const fermerMenus = () => {
      for (const x of fil.querySelectorAll('.menu-ouvert')) {
        x.classList.remove('menu-ouvert'); x.querySelector('.conv-plus')?.setAttribute('aria-expanded', 'false');
        const menu = x.querySelector('.conv-menu'); if (menu) { menu.hidden = true; menu.querySelector('.conv-reactions-choix')?.remove(); }
      }
    };
    // le bouton d'actions à côté de la bulle, et la rangée d'actions qu'il déplie sous elle, dans le fil
    function ajouterActions(rangee, bulle, m, article) {
      const plus = document.createElement('button'); plus.type = 'button'; plus.className = 'conv-plus';
      plus.setAttribute('aria-label', 'Actions du message'); plus.setAttribute('aria-expanded', 'false');
      plus.innerHTML = ICONE_PLUS;
      const menu = document.createElement('div'); menu.className = 'conv-menu'; menu.setAttribute('role', 'group'); menu.setAttribute('aria-label', 'Actions du message'); menu.hidden = true;
      // « Retirer » n'existe que dans la démo : le pont n'a aucune action pour effacer un message de la conversation
      const entrees = m.statut === 'À vérifier' || m.statut === 'Refusé' ? (REEL ? [['reessayer', 'Réessayer l’envoi']] : [['reessayer', 'Réessayer l’envoi'], ['retirer', 'Retirer']]) : [];
      entrees.push(['citer', 'Répondre en citant'], ['reaction', 'Réagir'], ['copier', 'Copier'], ['transfert', 'Transférer'], ['epingle', m.epingle ? 'Désépingler' : 'Épingler'], ['infos', 'Informations']);
      for (const [action, label] of entrees) {
        const b = document.createElement('button'); b.type = 'button'; b.dataset.action = action; b.textContent = label;
        b.addEventListener('click', () => actionMessage(action, m, b, article));
        menu.appendChild(b);
      }
      const ouvrir = () => {
        fermerMenus();
        menu.hidden = false; article.classList.add('menu-ouvert'); plus.setAttribute('aria-expanded', 'true');
        if (!reduit.matches) menu.animate({ opacity: [0, 1], transform: ['translate3d(0, -4px, 0)', 'none'] }, { duration: 220, easing: 'cubic-bezier(.3,1.25,.5,1)' });
        // la rangée d'actions reste dans le fil : on la fait entrer dans la partie visible
        requestAnimationFrame(() => {
          const r = menu.getBoundingClientRect(), fr = fil.getBoundingClientRect();
          if (r.bottom > fr.bottom - 8) fil.scrollTop += r.bottom - fr.bottom + 12;
        });
      };
      plus.addEventListener('click', () => { if (article.classList.contains('menu-ouvert')) fermerMenus(); else ouvrir(); });
      // au doigt : appui long sur la bulle. Le clic que le navigateur peut émettre au relâcher est absorbé.
      let presse = 0;
      const parAppui = () => {
        ouvrir();
        const absorber = (e) => { e.stopPropagation(); e.preventDefault(); };
        document.addEventListener('click', absorber, { capture: true, once: true });
        setTimeout(() => document.removeEventListener('click', absorber, { capture: true }), 700);
      };
      bulle.addEventListener('pointerdown', (ev) => { if (ev.pointerType === 'touch') presse = setTimeout(parAppui, 450); });
      bulle.addEventListener('contextmenu', (ev) => { if (article.classList.contains('menu-ouvert')) ev.preventDefault(); });
      for (const t of ['pointerup', 'pointercancel', 'pointerleave']) bulle.addEventListener(t, () => clearTimeout(presse));
      rangee.appendChild(plus);
      article.appendChild(menu);
      activerGlissementCitation(rangee, bulle, m, () => clearTimeout(presse));
    }
    // glissement vers la droite pour citer, comme la 2.4.1 : seuil, course et amortissement identiques (GESTE_*),
    // badge qui grossit et devient opaque en approchant du seuil, bulle qui revient en ressort au relâchement
    function activerGlissementCitation(rangee, bulle, m, annulerAppuiLong) {
      const badge = document.createElement('button'); badge.type = 'button'; badge.className = 'conv-citer-badge';
      badge.hidden = true; badge.tabIndex = -1; badge.setAttribute('aria-hidden', 'true'); badge.innerHTML = ICONE_CITER;
      rangee.insertBefore(badge, bulle);
      let pid = null, depart = 0, departY = 0, actif = false, decalage = 0, franchi = false;
      const majBadge = () => {
        const k = Math.min(1, decalage / GESTE_SEUIL);
        const [sMin, sMax] = reduit.matches ? [1, 1.08] : [0.85, 1.12];
        badge.style.left = (bulle.offsetLeft - decalage * 0.5).toFixed(1) + 'px';
        badge.style.opacity = String(k);
        badge.style.transform = `translate(-50%, -50%) scale(${(sMin + (sMax - sMin) * k).toFixed(3)})`;
      };
      const ressort = () => {
        bulle.style.transition = reduit.matches ? 'none' : 'transform .18s ease-out';
        bulle.style.transform = '';
        badge.hidden = true; badge.style.opacity = '0';
        setTimeout(() => { bulle.style.transition = ''; }, 200);
      };
      bulle.addEventListener('pointerdown', (ev) => {
        if (ev.pointerType === 'mouse') return;
        pid = ev.pointerId; depart = ev.clientX; departY = ev.clientY; actif = false; franchi = false; decalage = 0;
      });
      bulle.addEventListener('pointermove', (ev) => {
        if (ev.pointerId !== pid) return;
        const dx = ev.clientX - depart, dy = ev.clientY - departY;
        if (!actif) {
          if (Math.abs(dy) > 10 && Math.abs(dy) > Math.abs(dx)) { pid = null; return; }   // scroll vertical : on laisse faire
          if (dx > 10 && dx > Math.abs(dy) * 1.25) { actif = true; annulerAppuiLong(); badge.hidden = false; bulle.style.transition = 'none'; }
          else return;
        }
        if (dx <= 0) { pid = null; actif = false; decalage = 0; ressort(); return; }
        decalage = Math.max(0, Math.min(GESTE_MAX, dx * GESTE_AMORTI));
        const franchitMaintenant = decalage >= GESTE_SEUIL;
        if (franchitMaintenant && !franchi) navigator.vibrate?.(10);
        franchi = franchitMaintenant;
        bulle.style.transform = `translateX(${decalage.toFixed(1)}px)`;
        majBadge();
      });
      const terminer = (ev) => {
        if (ev.pointerId !== pid) return;
        const declencher = actif && franchi;
        pid = null; actif = false;
        ressort();
        if (declencher) { navigator.vibrate?.(15); actionMessage('citer', m, null, null); }
      };
      bulle.addEventListener('pointerup', terminer);
      bulle.addEventListener('pointercancel', (ev) => { if (ev.pointerId === pid) { pid = null; actif = false; ressort(); } });
    }
    document.addEventListener('pointerdown', (ev) => { if (!ev.target.closest?.('.conv-menu, .conv-plus, .msg')) fermerMenus(); });
    fil.addEventListener('keydown', (ev) => { if (ev.key === 'Escape' && fil.querySelector('.menu-ouvert')) { fermerMenus(); ev.stopPropagation(); } });
    const initMessages = SOURCE.messages({ limite: 40 }).reverse();
    afficherListe(initMessages);
    offsetAncien = initMessages.length;
    afficherEpingles(); afficherPieces();
    majSujets();

    // ---------- échange ----------
    const historique = [];
    let occupe = false, retourNeutre = 0;
    const majEnvoi = () => {
      const vide = !champ.value.trim();
      envoi.disabled = occupe || vide;
      // comme WhatsApp : champ vide, le micro prend la place du bouton d'envoi ; il reste là tant qu'il enregistre
      if (microConv) {
        const montrerMicro = vide || microConv.classList.contains('enregistre');
        const garderFocus = document.activeElement === (montrerMicro ? envoi : microConv);
        microConv.hidden = !montrerMicro; envoi.hidden = montrerMicro;
        if (garderFocus) (montrerMicro ? microConv : envoi).focus({ preventScroll: true });
      }
    };
    // comme la 2.4.1 (EditText.setMaxLines(6)) : le champ grandit avec le texte jusqu'à 6 lignes, puis défile
    // panneau encore caché au montage : scrollHeight vaut 0 et le champ s'écrasait à 16 px, texte coupé en bas ;
    // on rend alors la main au CSS (36 px), et on ne descend jamais sous une ligne
    const ajusterHauteur = () => { champ.style.height = 'auto'; const h = champ.scrollHeight; champ.style.height = h ? Math.min(Math.max(h, 36), 136) + 'px' : ''; };
    champ.addEventListener('input', () => { majEnvoi(); ajusterHauteur(); });
    // Entrée envoie, Maj+Entrée insère un saut de ligne (le champ est désormais multiligne)
    champ.addEventListener('keydown', (ev) => {
      // pendant une composition (clavier à suggestions, saisie phonétique), Entrée valide le mot, pas le message
      if (ev.key === 'Enter' && !ev.shiftKey && !ev.isComposing && ev.keyCode !== 229) { ev.preventDefault(); if (!envoi.disabled) form.requestSubmit(); }
    });
    // message vocal depuis la discussion : même geste et même chemin vers le pont que le micro de l'accueil, avec en
    // plus le destinataire choisi et la citation en cours
    if (microConv) global.GesteVocal?.brancher(microConv, {
      signaler: (t) => { apercu.textContent = t; majEnvoi(); },
      aide: 'Enregistrement en cours. Relâchez pour envoyer, glissez sur le côté pour annuler.',
      donnees: () => ({ destinataire: destinataire.value, citation: citationActive }),
      envoye: (m) => { ajouterEnvoye(m); citation.hidden = true; citationActive = null; options.statut('repos'); },
    });
    majEnvoi(); ajusterHauteur();   // synchronise bouton et hauteur avec le champ tel qu'il est déjà rempli (brouillon restauré plus haut)

    if (!REEL) {
      messageElement({ id: 'accueil', agent: 'redaction', auteur: 'williams', texte: 'Bonjour, je suis Williams. Écrivez-moi, je vous réponds.',
        jour: 'Aujourd’hui', heure: heureMaintenant(), sujet: 'Échange général', type: 'texte', reactions: [], citation: null, epingle: false, accuse: false, statut: null, piece: null });
    }
    defiler();
    const suggestions = REEL ? null : ajouter('suggestions');
    if (suggestions) for (const s of ['Bonjour', 'Qui es-tu' + f + '?', 'Raconte une blague']) {
      const b = document.createElement('button'); b.type = 'button'; b.textContent = s;
      b.onclick = () => envoyer(s);
      suggestions.appendChild(b);
    }

    async function envoyer(texte) {
      texte = texte.trim();
      if (!texte || occupe) return;
      if (REEL) {
        occupe = true; majEnvoi();
        try {
          const m = SOURCE.changement('message', { texte, citation: citationActive, destinataire: destinataire.value });
          garder(m.id, destinataire.value);
          // comme dans la démo : une recherche en cours ne cache pas le message qu'on vient d'envoyer
          if (recherche) { recherche = ''; barreRecherche.value = ''; appliquerFiltres(); }
          apparaitre(messageElement(m));
          oublierBrouillon(destinataire.value);
          champ.value = ''; ajusterHauteur(); citation.hidden = true; citationActive = null; apercu.textContent = '';
          options.choisirEmotion('ecoute'); options.statut('repos'); defiler();
        } catch (erreur) {
          champ.value = texte; ajusterHauteur(); apercu.textContent = erreur.message; options.statut('nouveau');
        } finally { occupe = false; majEnvoi(); }
        return;
      }
      occupe = true; oublierBrouillon(destinataire.value); champ.value = ''; ajusterHauteur(); majEnvoi();
      suggestions.remove();
      if (recherche) { recherche = ''; barreRecherche.value = ''; appliquerFiltres(); }
      const mVous = SOURCE.changement('message', { texte, citation: citationActive });
      garder(mVous.id, destinataire.value);
      apparaitre(messageElement(mVous)); defiler(); historique.push({ de: 'vous', texte });
      citation.hidden = true; citationActive = null; apercu.textContent = '';
      clearTimeout(retourNeutre);
      options.choisirEmotion(texte.includes('?') ? 'curieux' : 'ecoute');
      options.reflechir?.(texte.includes('?') ? 3.8 : 3.2);
      options.statut('reflechit');
      const trace = ajouter('trace'), titre = document.createElement('span');
      apparaitre(trace);
      titre.className = 'trace-titre'; titre.textContent = 'Réfléchit'; trace.appendChild(titre);
      let etape = null;
      const signaler = (nom) => {
        if (etape) etape.dataset.etat = 'fait';
        titre.textContent = 'Consulte';
        etape = document.createElement('span'); etape.className = 'etape'; etape.dataset.etat = 'actif'; etape.textContent = nom;
        trace.appendChild(etape); defiler();
        options.etape(nom);
      };
      let r;
      try { r = await repondre(texte, historique.slice(), signaler); }
      catch (e) { r = { texte: 'Je n’ai pas pu répondre cette fois. Réessayez dans un instant.', emotion: 'triste', action: null }; }
      options.etape(null);
      if (etape) { etape.dataset.etat = 'fait'; titre.textContent = 'Consulté'; } else trace.remove();
      options.choisirEmotion(r.emotion || 'neutre');
      if (r.action) options.jouerAction(r.action);
      // la réponse s'écrit mot à mot, dans sa bulle
      const mReponse = SOURCE.changement('reponse', { texte: r.texte });
      garder(mReponse.id);
      await taper(mReponse, { reponse: 'true' });
      historique.push({ de: 'williams', texte: r.texte });
      occupe = false; majEnvoi();
      options.statut(options.visible() ? 'repos' : 'nouveau');
      // l'expression tient quelques secondes, puis le visage revient au calme (sauf si on a choisi une autre émotion entre-temps)
      const e = r.emotion;
      retourNeutre = setTimeout(() => { if (options.emotion() === e) options.choisirEmotion('calme'); }, 4500);
    }
    form.addEventListener('submit', (ev) => { ev.preventDefault(); envoyer(champ.value); });
    citation.querySelector('.conv-citation-retirer').addEventListener('click', () => { citation.hidden = true; citationActive = null; champ.focus(); });
    const boutonBas = conteneur.querySelector('[data-conv=bas]');
    const labelNouveaux = conteneur.querySelector('[data-nouveaux]');
    const champPiece = conteneur.querySelector('[data-piece]');
    const boutonJoindre = conteneur.querySelector('[data-conv=joindre]');
    const majBas = () => {
      const auBas = fil.scrollHeight - fil.scrollTop - fil.clientHeight < 48;
      if (auBas) nonLus = 0;   // arrivé en bas à la main : les nouveaux sont lus
      boutonBas.disabled = auBas;
      labelNouveaux.textContent = nonLus ? `, ${nonLus} nouveau${nonLus > 1 ? 'x' : ''}` : '';
    };
    const boutonAnciens = conteneur.querySelector('[data-conv=anciens]');
    boutonAnciens.addEventListener('click', () => {
      const { ajout, reste } = chargerPlusAnciens();
      if (ajout.length) afficherListe(ajout.reverse(), true);
      boutonAnciens.disabled = !reste;
      offsetAncien = fil.querySelectorAll('.conv-message').length;
      montrerVue('fil');
    });
    filtreAgent.addEventListener('change', () => {
      agentActif = filtreAgent.value; sujetActif = 'tout'; boutonAnciens.disabled = false;
      majSujets(); appliquerFiltres(); SOURCE.marquerLus(agentActif); global.WilliamsUI?.actualiserAgents();
    });
    filtreSujet.addEventListener('change', () => { sujetActif = filtreSujet.value; boutonAnciens.disabled = false; appliquerFiltres(); });
    barreRecherche.addEventListener('input', () => { recherche = sansAccentsConv(barreRecherche.value.trim()); appliquerFiltres(); });
    fil.addEventListener('scroll', majBas, { passive: true });
    boutonBas.addEventListener('click', () => { nonLus = 0; montrerVue('fil'); defiler(); majBas(); });
    conteneur.querySelector('[data-conv=galerie]').addEventListener('click', () => global.WilliamsUI?.ouvrirPartie('medias'));
    conteneur.querySelector('[data-conv=hors-ligne]').addEventListener('click', (ev) => {
      enLigne = !enLigne; ev.currentTarget.setAttribute('aria-pressed', String(!enLigne));
      ev.currentTarget.textContent = enLigne ? 'Liaison en ligne' : 'Hors ligne';
      apercu.textContent = enLigne ? 'La liaison simulée est rétablie.' : 'Liaison simulée coupée. Les messages ne partent pas.';
    });
    const boutonRecevoir = conteneur.querySelector('[data-conv=recevoir]');
    const boutonHorsLigne = conteneur.querySelector('[data-conv=hors-ligne]');
    if (REEL) {
      boutonRecevoir.hidden = true;
      boutonHorsLigne.textContent = SOURCE.etat().rejeu ? 'Conversation rejouée' : enLigne ? 'Liaison en ligne' : 'Hors ligne';
      boutonHorsLigne.disabled = true;
      conteneur.querySelector('.conv-piece').firstChild.textContent = 'Joindre une pièce';
      champPiece.setAttribute('aria-label', 'Choisir une pièce');
    }
    boutonRecevoir.addEventListener('click', () => recevoir('J’ai une nouvelle information pour vous.', 'recherche'));
    // Dans l'APK, « Joindre une pièce » demande au pont d'ouvrir le sélecteur natif du système (ACTION_OPEN_DOCUMENT),
    // hors de la WebView : le choix, la copie privée et l'envoi se font côté Java, et leur issue arrive par un
    // événement poussé (voir evenement, plus bas). Dans la démo web, le <input type=file> du navigateur suffit.
    function choisirPieceReelle() {
      try {
        SOURCE.choisirPiece({ texte: champ.value.trim(), citation: citationActive, destinataire: destinataire.value });
        apercu.textContent = 'Choisissez une pièce dans le sélecteur du système.';
      } catch (erreur) { apercu.textContent = erreur.message; }
    }
    boutonJoindre.addEventListener('click', () => { if (REEL) choisirPieceReelle(); else champPiece.click(); });
    conteneur.querySelector('.conv-piece').addEventListener('click', (ev) => {
      if (!REEL) return;
      ev.preventDefault(); choisirPieceReelle();
    });
    champPiece.addEventListener('change', () => {
      const fichier = champPiece.files?.[0]; if (!fichier) return;
      if (fichier.size > 64 * 1024 * 1024) { apercu.textContent = 'La pièce dépasse la limite de 64 Mo.'; champPiece.value = ''; return; }
      const piece = { nom: fichier.name, type: fichier.type || 'Document', taille: `${Math.max(1, Math.round(fichier.size / 1024))} Ko` };
      try {
        const m = SOURCE.changement('piece', { texte: `Pièce jointe simulée${f}: ${piece.nom}`, piece });
        if (m) { m.piece = piece; afficherListe([m]); afficherPieces(); }
        apercu.textContent = 'Pièce jointe locale simulée. Aucun fichier n’a été envoyé.';
      } catch (erreur) { apercu.textContent = erreur.message; }
      champPiece.value = '';
    });
    // un brouillon par destinataire ; le champ dit à qui l'on écrit
    const majDestinataire = () => {
      const nom = destinataire.selectedOptions[0]?.textContent || destinataire.value;
      champ.placeholder = `Écrire à ${nom}`; champ.setAttribute('aria-label', `Message pour ${nom}`);
    };
    // l'écriture du brouillon passe par le pont, d'un appel synchrone : une fois la frappe posée (500 ms), et tout de
    // suite quand le champ perd le focus, quand on change de destinataire ou quand l'application passe en arrière-plan
    let brouillonEnAttente = null, attenteBrouillon = 0;
    const ecrireBrouillon = () => {
      clearTimeout(attenteBrouillon);
      const b = brouillonEnAttente; brouillonEnAttente = null;
      if (b && REEL) { try { SOURCE.preference('brouillon_' + b.dest, b.texte); } catch (erreur) { /* reste en mémoire */ } }
    };
    const garderBrouillon = (dest, texte) => {
      brouillons.set(dest, texte);
      brouillonEnAttente = { dest, texte }; clearTimeout(attenteBrouillon); attenteBrouillon = setTimeout(ecrireBrouillon, 500);
    };
    // message parti : son texte n'est plus un brouillon, ni en mémoire ni dans les préférences
    function oublierBrouillon(dest) {
      if (brouillonEnAttente?.dest === dest) { clearTimeout(attenteBrouillon); brouillonEnAttente = null; }
      brouillons.set(dest, '');
      // le message est déjà parti : un pont occupé ici ne doit pas le faire passer pour un échec d'envoi
      if (REEL) { try { SOURCE.preference('brouillon_' + dest, ''); } catch (erreur) { /* effacé à la prochaine écriture */ } }
    }
    function changerDestinataire(valeur) {
      const precedent = destinataire.dataset.precedent || destinataire.value;
      if (valeur !== precedent) garderBrouillon(precedent, champ.value);
      ecrireBrouillon();
      destinataire.value = valeur;
      if (REEL) SOURCE.preference('destinataire', valeur);
      champ.value = brouillons.get(valeur) ?? (REEL ? SOURCE.preference('brouillon_' + valeur) || '' : '');
      destinataire.dataset.precedent = valeur; majDestinataire(); majEnvoi(); ajusterHauteur();
    }
    destinataire.addEventListener('change', () => changerDestinataire(destinataire.value));
    destinataire.dataset.precedent = destinataire.value;
    majDestinataire();
    champ.addEventListener('input', () => {
      garderBrouillon(destinataire.value, champ.value);
      if (champ.value.trim()) options.choisirEmotion('ecoute');
    });
    champ.addEventListener('blur', ecrireBrouillon);
    document.addEventListener('visibilitychange', () => { if (document.hidden) ecrireBrouillon(); });
    const injecterReception = (texte, agent = 'recherche') => {
      const m = SOURCE.changement('reception', { texte, agent });
      if (m) {
        const ailleurs = fil.scrollHeight - fil.scrollTop - fil.clientHeight > 120;
        afficherListe([m]); apparaitre(fil.querySelector(`[data-id="${CSS.escape(m.id)}"]`)); if (ailleurs) nonLus++;
        majBas(); options.notifier?.('Un nouveau message est arrivé.');
      }
    };
    const piloter = async (texte, emotion = 'neutre', action = null) => {
      if (!texte || occupe) return false;
      occupe = true; options.statut('reflechit'); options.choisirEmotion(emotion);
      await taper(SOURCE.changement('reponse', { texte }), { reponse: 'true', pilote: 'true' });
      if (action) options.jouerAction(action);
      historique.push({ de: 'williams', texte }); occupe = false; majEnvoi(); options.statut(options.visible() ? 'repos' : 'nouveau');
      return true;
    };
    function recevoir(texte, agent = 'recherche') { injecterReception(texte, agent); }
    // bulle d'un message parti hors du formulaire (message vocal, depuis l'accueil ou la discussion)
    function ajouterEnvoye(m) {
      if (!m || fil.querySelector(`[data-id="${CSS.escape(String(m.id))}"]`)) return;
      garder(m.id, destinataire.value);
      apparaitre(messageElement(m)); appliquerFiltres(); afficherPieces(); majSujets(); defiler(); majBas();
    }
    function evenement(e) {
      if (!REEL) return;
      if (e.type === 'message' || e.type === 'maj') {
        const id = e.m?.id;
        const m = SOURCE.tousLesMessages().find((x) => x.id === id);
        if (!m) return;
        const ancien = fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`);
        const nouveau = !ancien && e.type === 'message', recu = nouveau && m.auteur !== 'vous';
        // remplacer ne reprend pas l'état caché de l'ancien nœud (mise à jour du cœur après un envoi, par exemple
        // un accusé) : sans réappliquer les filtres, le message remplacé redevenait visible quel que soit le filtre
        if (ancien) { ancien.replaceWith(messageElement(m, true)); appliquerFiltres(); }
        else if (nouveau) {
          const ailleurs = !collerEnBas;
          afficherListe([m]); apparaitre(fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`));
          if (recu && ailleurs) nonLus++;
        }
        afficherEpingles(); afficherPieces(); majSujets();
        // seul un message reçu, et nouveau, se signale : pas une mise à jour, pas l'écho d'un message envoyé
        if (recu && !options.visible()) options.notifier?.(`Nouveau message de ${nomsAgents.get(m.agent) || m.agent}.`);
      } else if (e.type === 'historique') {
        const hauteur = fil.scrollHeight, haut = fil.scrollTop;
        fil.replaceChildren(); jourRendu = '';
        afficherListe(SOURCE.messages({ limite: Math.max(40, offsetAncien) }).reverse());
        fil.scrollTop = haut + fil.scrollHeight - hauteur;
      } else if (e.type === 'etat' || e.type === 'pret' || e.type === 'deconnecte') {
        enLigne = SOURCE.etat().connecte || SOURCE.etat().rejeu;
        boutonHorsLigne.textContent = SOURCE.etat().rejeu ? 'Conversation rejouée' : enLigne ? 'Liaison en ligne' : 'Hors ligne';
      } else if (e.type === 'piece') {
        // issue du sélecteur natif ouvert par choisirPieceReelle : pièce envoyée (la bulle arrive comme un message),
        // mode essai, refus, trop grosse ou sélecteur annulé (tout dans e.message, préparé côté pont).
        if (e.etat === 'envoyee' && e.m) {
          const id = e.m.id;
          garder(id, destinataire.value);
          if (!fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`)) {
            afficherListe([e.m]); apparaitre(fil.querySelector(`[data-id="${CSS.escape(String(id))}"]`));
          }
          afficherEpingles(); afficherPieces(); majSujets();
          apercu.textContent = 'Pièce envoyée.';
        } else {
          apercu.textContent = e.message || 'L’envoi de la pièce a échoué.';
        }
      }
      majBas();
    }
    majBas();

    global.Conversation.evenement = evenement;
    global.Conversation.selectionner = selectionner;
    global.Conversation.piloter = piloter;
    global.Conversation.recevoir = recevoir;
    global.Conversation.allerAu = allerAu;
    global.Conversation.ajouterEnvoye = ajouterEnvoye;
    return { envoyer, piloter, selectionner, recevoir, ouvrirPiece, allerAu, rechercher: (q) => { barreRecherche.value = q; recherche = sansAccentsConv(q); appliquerFiltres(); } };
  }

  const sansAccentsConv = (t) => String(t).normalize('NFD').replace(/[̀-ͯ]/g, '').toLocaleLowerCase('fr');
  global.Conversation = { monter };
})(window);
