// Démarrage de la page : film ou version interactive, buste, réglages et boucle de rendu.
// Ce fichier était un script écrit dans index.html ; il en est sorti pour que la politique de contenu n'autorise
// plus aucun script en ligne ('unsafe-inline'), donc aucun gestionnaire d'événement venu d'une donnée.
(async function () {
  'use strict';
  const params = new URLSearchParams(location.search);
  const mode = params.get('mode') || 'interactif';
  const canvas = document.getElementById('ecran');

  if (mode === 'film') {
    document.body.classList.add('film');
    canvas.width = 1600; canvas.height = 1080;
    const P = await Personnage.creer(canvas, DONNEES);
    const F = Film.creerFilm(P);
    window.allerA = (t) => { P.rendre(F.etat(t)); return true; };
    window.filmPret = true;
    if (params.get('rim')) params.get('rim').split(',').forEach((v, i) => { Film.REGLAGES.rim[i] = +v; });
    if (params.get('capture')) { allerA(0); return; }
    const barre = document.createElement('div'); barre.id = 'controles';
    barre.innerHTML = '<button id="lecture">Lecture</button><span id="temps">0,00 s</span><a href="?mode=interactif" style="color:#8fb8e8">Version interactive</a>';
    document.body.appendChild(barre);
    let enCours = true, t0 = performance.now(), tPause = 0;
    document.getElementById('lecture').onclick = () => { enCours = !enCours; if (enCours) t0 = performance.now() - tPause * 1000; };
    (function boucle() {
      if (enCours) tPause = ((performance.now() - t0) / 1000) % F.DUREE;
      allerA(tPause);
      document.getElementById('temps').textContent = tPause.toFixed(2).replace('.', ',') + ' s';
      requestAnimationFrame(boucle);
    })();
    return;
  }

  // ---------- version interactive ----------
  // logo sur le front, par défaut : centre et rayon dans le repère local de la tête ; index.html?logo=aucun le retire
  const logo = params.get('logo') === 'aucun' ? null : [799.5, 258, 42, 1];
  const borne = (x) => Math.min(1, Math.max(0, x));
  const lisse = (a, b, x) => { const u = borne((x - a) / (b - a)); return u * u * (3 - 2 * u); };
  const TAU = 2 * Math.PI;
  // courbes : doux (entrée et sortie lentes), sortie (arrivée amortie), rebond (arrivée avec un dépassement de 3,7 %)
  const doux = (u) => (u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2);
  const sortie = (u) => 1 - Math.pow(1 - u, 3);
  const rebond = (u) => 1 + 2 * Math.pow(u - 1, 3) + Math.pow(u - 1, 2);

  // horloge de la page : le temps réel, multiplié par window.__vitesse (1 par défaut ; les bandes de preuve la ralentissent)
  window.__vitesse = 1;
  let horloge = 0, reelAvant = performance.now();
  const maintenantPage = () => horloge + (window.__pas != null ? 0 : (performance.now() - reelAvant) * window.__vitesse);

  // sentiments : chaque sentiment fixe une cible ; on la rejoint en 560 ms (forme et yeux avec un léger dépassement).
  // Couleur : pal (trois teintes), mel (0 : les couleurs d'origine, 1 : la palette), flux, lum.
  // Duvet et piquants : pL longueur (px modèle), pD densité, pC crâne seul, pX crête, po points sur la surface,
  //   fl flammes, co collier, pa pâleur, bw largeur à la base, bs espacement (px modèle), bz pointes claires, br raideur.
  // Visage : so sourire des yeux (croissants), ex, ey échelle des yeux, pau, pente paupière haute, la, ta, ro lacet,
  //   tangage, roulis (rad), dy hauteur de la tête, ox, oy regard dans le visage, suivi part du suivi du pointeur,
  //   pensif logo animé, affaisse buste enfoncé, balance la tête qui tourne doucement d'elle-même.
  const NEUTRE = { mel: 1, flux: 0.5, lum: 1, pL: 0, pD: 0, pC: 0, pX: 0, po: 0, fl: 0, co: 0, pa: 0, bw: 0.5, bs: 7, bz: 0.5, br: 0,
    so: 0, ex: 1, ey: 1, pau: 0, pente: 0, la: 0, ta: 0, ro: 0, dy: 0, ox: 0, oy: 0, suivi: 1, pensif: 0, affaisse: 0, balance: 0, lg: 0 };
  // lg : taille du logo du front (0 à 1). La vidéo n'en montre sur aucun sentiment ; Calme garde celui d'origine,
  // et Réfléchir le fait paraître le temps de son animation.
  // palettes relevées sur la vidéo ; Calme garde le dégradé d'origine (sa palette ne sert qu'aux passages)
  const PAL = {
    calme: [[0.93, 0.42, 0.52], [0.98, 0.62, 0.30], [0.62, 0.55, 0.86]],
    chaleureux: [[1.0, 0.58, 0.22], [0.66, 0.44, 0.96], [1.0, 0.44, 0.66]],
    ecoute: [[0.36, 0.68, 1.0], [0.55, 0.92, 0.45], [0.30, 0.90, 0.90]],
    curieux: [[0.32, 0.55, 1.0], [0.60, 0.40, 0.96], [0.34, 0.86, 0.56]],
    surpris: [[0.62, 0.82, 1.0], [1.0, 0.92, 0.52], [0.80, 0.90, 1.0]],
    colere: [[0.93, 0.15, 0.13], [1.0, 0.48, 0.12], [0.96, 0.30, 0.50]],
    abattu: [[0.53, 0.59, 0.67], [0.61, 0.65, 0.69], [0.47, 0.53, 0.61]],
    ravi: [[1.0, 0.50, 0.74], [1.0, 0.86, 0.40], [1.0, 0.66, 0.86]],
  };
  const EMOTIONS = {
    calme: ['Calme', { pal: PAL.calme, mel: 0, flux: 0.5, pL: 7, pD: 0.6, bs: 4.5, bw: 0.45, po: 0.12, balance: 1, lg: 1 }],
    chaleureux: ['Chaleureux', { pal: PAL.chaleureux, flux: 0.9, lum: 1.02, pL: 28, pD: 0.5, pC: 1, bs: 9, bw: 0.55, br: 0.1, po: 0.25, so: 0.5, ex: 1.42, ey: 1.05, ta: 0.08, ro: 0.04 }],
    ecoute: ['À l’écoute', { pal: PAL.ecoute, flux: 0.5, lum: 1.0, pL: 11, pD: 1, bs: 4, bw: 0.45, po: 0.15, ex: 1.12, ey: 1.22, ta: -0.08, la: -0.05, ro: 0.07, suivi: 0.9 }],
    curieux: ['Curieux', { pal: PAL.curieux, flux: 1.2, lum: 1.04, pL: 18, pD: 1, bs: 4, bw: 0.5, po: 0.5, ex: 1.1, ey: 1.2, la: 0.12, ro: -0.08 }],
    surpris: ['Surpris', { pal: PAL.surpris, flux: 1.2, lum: 1.04, pa: 0.45, pL: 110, pD: 1, pC: 1, pX: 0.65, bs: 22, bw: 1.6, br: 0.4, bz: 1, po: 0.35, ex: 1.2, ey: 1.42, ta: 0.08, dy: -6 }],
    colere: ['En colère', { pal: PAL.colere, flux: 1.5, lum: 0.96, pL: 78, pD: 1, fl: 1, bs: 20, bw: 0.9, br: 0.55, bz: 0.9, po: 0.75, pau: 0.52, pente: -0.55, ex: 1.45, ey: 0.72, ta: -0.1, ro: 0.04 }],
    abattu: ['Abattu', { pal: PAL.abattu, flux: 0.25, lum: 0.86, po: 0.8, co: 1.8, pau: 0.53, pente: 0.45, ex: 0.95, ta: -0.2, ro: 0.06, dy: 10, oy: 6, affaisse: 1 }],
    ravi: ['Ravi', { pal: PAL.ravi, flux: 1.1, lum: 1.05, pL: 24, pD: 0.9, pC: 1, bs: 5, bw: 0.5, po: 0.3, so: 0.9, ex: 1.42, ey: 1.0, ta: 0.06, ro: 0.05 }],
    // 3.0.10 : Pensif rejoint la liste (et la consigne des agents) : les couleurs de Calme, la tête qui se tourne,
    // le regard ailleurs et le logo du front qui s'anime, comme pendant la réflexion
    pensif: ['Pensif', { pal: PAL.calme, mel: 0, flux: 0.5, pL: 7, pD: 0.6, bs: 4.5, bw: 0.45, po: 0.12, lg: 1, pau: 0.18, la: 0.24, ta: 0.17, ro: -0.1, ox: 12, oy: -10, suivi: 0.3, pensif: 1 }],
  };
  // anciens noms, toujours acceptés par le pilotage
  EMOTIONS.neutre = ['Calme', EMOTIONS.calme[1]];
  EMOTIONS.joyeux = ['Ravi', EMOTIONS.ravi[1]];
  EMOTIONS.triste = ['Abattu', EMOTIONS.abattu[1]];
  const BOUTON = { neutre: 'calme', joyeux: 'ravi', triste: 'abattu' };
  // actions : durée (s) et écarts ajoutés au sentiment courant selon l'avancement u (0 à 1) et l'enveloppe e
  const ACTIONS = {
    saluer: ['Saluer', 1.6, (u, e) => ({ so: 0.9 * e, ro: 0.16 * e, la: 0.06 * e, ta: -0.14 * Math.sin(Math.PI * u) ** 2 })],
    oui: ['Dire oui', 1.3, (u, e) => ({ ta: -0.17 * Math.sin(TAU * 2 * u) * e, so: 0.3 * e })],
    non: ['Dire non', 1.4, (u, e) => ({ la: 0.3 * Math.sin(TAU * 2.5 * u) * e })],
    clin: ['Clin d’œil', 1.0, (u, e) => ({ clin: lisse(0.15, 0.32, u) * (1 - lisse(0.62, 0.8, u)), so: 0.45 * e, ro: -0.08 * e })],
    rire: ['Rire', 1.8, (u, e) => ({ so: e, ta: (0.1 + 0.035 * Math.sin(TAU * 5 * u)) * e, dy: -6 * Math.abs(Math.sin(TAU * 2.5 * u)) * e, ro: 0.04 * Math.sin(TAU * 2.5 * u) * e })],
  };
  const GEOMETRIE = new Set(['pL', 'bs', 'ex', 'ey', 'dy', 'la', 'ta', 'ro']);   // ce qui pousse ou bouge : arrivée avec dépassement
  const PLACE = new Set(['pC', 'pX', 'fl']);
  const DUREE_SENTIMENT = 560;
  let emotion = 'neutre', action = null;
  const etatE = { ...NEUTRE, ...EMOTIONS.calme[1] }; delete etatE.pal;
  const palE = PAL.calme.flat();
  let passageE = null;   // { de, palDe, t0 } : transition de sentiment en cours
  // tenir (3.0.10) : la réflexion monte puis tient, jusqu'à reflechir(0), qui la fait retomber ; dans l'application,
  // Williams réfléchit ainsi entre l'envoi d'un message et la réponse de l'agent
  let reflechirDebut = -1, reflechirDuree = 3400, reflechirTenu = false;
  function reflechir(secondes = 3.4, tenir = false) {
    if (secondes === 0) {
      if (reflechirDebut >= 0) { reflechirTenu = false; reflechirDebut = Math.min(reflechirDebut, maintenantPage() - 0.86 * reflechirDuree); }
      return;
    }
    reflechirDuree = Math.max(1, Math.min(10, Number(secondes) || 3.4)) * 1000;
    reflechirTenu = Boolean(tenir);
    reflechirDebut = maintenantPage();
  }

  const SOURCE_E = window.SourceWilliams.active;
  // dock, couronne, navigation et panneau ; la partie Réglages porte les sentiments, les gestes et les réglages fins
  const ui = Couronne.monter();
  window.WilliamsUI = ui;
  const corpsR = ui.corps('reglages');
  const reglages = [
    ['taille', 'Taille', 40, 160, 100], ['lEyeBlink', 'Paupière droite', 0, 100, 0], ['rEyeBlink', 'Paupière gauche', 0, 100, 0],
    ['smileEyes', 'Sourire des yeux', 0, 100, 0], ['glow', 'Halo', 0, 100, 75], ['glowWidth', 'Largeur du halo', 0, 100, 50],
  ];
  const teinte = (c) => c === 'calme' || c === 'pensif' ? 'linear-gradient(160deg, #e9567d, #f59a3d 45%, #f6d63e 60%, #9b8ad8)'
    : `linear-gradient(140deg, ${PAL[c].map((v) => `rgb(${v.map((x) => Math.round(x * 255)).join(',')})`).join(', ')})`;
  corpsR.innerHTML = '<div class="grille grille-3">' +
    // interrupteur « Émotion » (3.0.9), en tête des Réglages et dans l'application seulement : la démo du site
    // n'écrit à aucun agent. Il règle la discussion, pas le visage : d'où sa carte à lui, avant Sentiment.
    (SOURCE_E.mode === 'faucon' ? '<section class="bloc"><h3>Discussion</h3>' +
      '<label class="case"><input type="checkbox" id="emotion" role="switch" checked><span>Émotion</span></label>' +
      '<p class="note">Demande aux agents une émotion et un geste à la fin de leur réponse.</p></section>' : '') +
    '<section class="bloc"><h3>Sentiment</h3><div class="choix">' +
    ['calme', 'chaleureux', 'ecoute', 'curieux', 'surpris', 'colere', 'abattu', 'ravi', 'pensif'].map((c) =>
      `<button type="button" data-emotion="${c}" aria-pressed="${c === (BOUTON[emotion] || emotion)}"><i class="teinte" style="background:${teinte(c)}" aria-hidden="true"></i>${EMOTIONS[c][0]}</button>`
    ).join('') + '</div><p class="note">Le sentiment change aussi de lui-même pendant la discussion.</p></section>' +
    '<section class="bloc"><h3>Gestes</h3><div class="choix">' +
    Object.entries(ACTIONS).map(([c, [nom]]) => `<button type="button" data-action="${c}">${nom}</button>`).join('') +
    '<button type="button" data-reflechir="3.4">Réfléchir</button></div><p class="note">Réfléchir anime le logo du front, le buste reste en place.</p></section>' +
    '<section class="bloc"><h3>Réglages fins</h3>' +
    reglages.map(([id, nom, a, b, v]) => `<label class="curseur"><span class="curseur-nom">${nom}</span><input type="range" id="${id}" min="${a}" max="${b}" value="${v}"><output id="v_${id}">${v}</output></label>`).join('') +
    '<label class="case"><input type="checkbox" id="suivre" checked><span>Le regard suit le pointeur</span></label>' +
    '<label class="case"><input type="checkbox" id="auto" checked><span>Clignements automatiques</span></label>' +
    '<p class="note">Le mouvement suit le réglage du système : s’il est réduit, Williams passe d’un état à l’autre par fondus.</p>' +
    '<a class="lien" href="?mode=film">Rejouer la vidéo</a></section></div>';
  const val = (id) => +document.getElementById(id).value;
  // pastille liquide du sentiment : elle glisse d'un sentiment à l'autre, comme celle de la barre de navigation
  const choixSentiment = corpsR.querySelector('.choix');
  const glisseSentiment = Liquide.glisseur(choixSentiment, { cadre: () => choixSentiment.closest('.bloc') || choixSentiment });
  for (const [id] of reglages) document.getElementById(id).oninput = () => { document.getElementById('v_' + id).textContent = val(id); };
  // sentiments et gestes : mêmes fonctions pour les boutons, la conversation et le pilotage
  const choisirEmotion = (cle) => {
    if (!EMOTIONS[cle]) return;
    if (cle !== emotion) passageE = { de: { ...etatE }, palDe: palE.slice(), t0: maintenantPage() };
    emotion = cle;
    for (const x of corpsR.querySelectorAll('[data-emotion]')) x.setAttribute('aria-pressed', String(x.dataset.emotion === (BOUTON[cle] || cle)));
    glisseSentiment.placer();
  };
  const jouerAction = (cle) => {
    const b = corpsR.querySelector(`[data-action="${cle}"]`);
    if (!b) return;
    if (action) action.bouton.classList.remove('joue');
    action = { cle, t0: maintenantPage(), bouton: b }; b.classList.add('joue');
  };
  // émotion et geste qui terminent une réponse d'agent (ligne lue et retirée côté Java, Emotion.lire) : la clé ou le nom
  // affiché, sans accents ni majuscules ; une valeur inconnue est ignorée, sans erreur. Rend vrai si quelque chose est joué.
  const sansAccentsE = (t) => String(t ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[’`]/g, "'").toLowerCase().trim();
  const reconnaitre = (table, v) => { const n = sansAccentsE(v); return n ? Object.keys(table).find((c) => c === n || sansAccentsE(table[c][0]) === n) || null : null; };
  const jouerReponse = (e, g) => {
    const cle = reconnaitre(EMOTIONS, e), geste = reconnaitre(ACTIONS, g);
    if (cle) choisirEmotion(cle);
    if (geste) jouerAction(geste);
    return Boolean(cle || geste);
  };
  // l'interrupteur se garde dans les préférences de l'application, que le pont relit à chaque envoi (PontWilliams)
  const caseEmotion = document.getElementById('emotion');
  if (caseEmotion) {
    try { caseEmotion.checked = SOURCE_E.preference('emotion') !== 'non'; } catch (erreur) { /* reste actif */ }
    caseEmotion.onchange = () => {
      try { SOURCE_E.preference('emotion', caseEmotion.checked ? 'oui' : 'non'); }
      catch (erreur) { caseEmotion.checked = !caseEmotion.checked; ui.notifier('Le réglage n’a pas pu être enregistré.', { signal: false }); }
    };
  }
  for (const b of corpsR.querySelectorAll('[data-emotion]')) b.onclick = () => choisirEmotion(b.dataset.emotion);
  for (const b of corpsR.querySelectorAll('[data-action]')) b.onclick = () => jouerAction(b.dataset.action);
  for (const b of corpsR.querySelectorAll('[data-reflechir]')) b.onclick = () => reflechir(Number(b.dataset.reflechir));

  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  let dernier = null;   // état de la dernière image dessinée : on ne redessine que s'il a changé
  let canvasCle = '';
  let premiereImage = false;   // signale à Principal (pretVisuel) que la vue d'attente native peut disparaître
  // région de l'écran couverte par le canvas (px du canvas plein écran) ; réduit, il est posé en fixe sur la boule
  function poserCanvas(r, petit) {
    canvas.width = r[2] - r[0]; canvas.height = r[3] - r[1];
    canvas.style.position = petit ? 'fixed' : ''; canvas.style.left = petit ? r[0] / dpr + 'px' : ''; canvas.style.top = petit ? r[1] / dpr + 'px' : '';
    canvas.style.width = (r[2] - r[0]) / dpr + 'px'; canvas.style.height = (r[3] - r[1]) / dpr + 'px';
  }
  function dimensionner() { dernier = null; canvasCle = ''; poserCanvas([0, 0, Math.round(innerWidth * dpr), Math.round(innerHeight * dpr)], false); }
  dimensionner(); addEventListener('resize', dimensionner);
  // Sans WebGL2 (ou si le moteur du buste échoue), l'interface se monte quand même : dock, couronne, vues et
  // Discussion restent utilisables, seul le buste manque. La boucle continue, elle place le panneau.
  let P = null, F = null;
  try {
    P = await Personnage.creer(canvas, DONNEES, false);
    F = Film.creerFilm(P);
  } catch (erreur) {
    P = null; F = null;
    canvas.style.display = 'none';
    document.documentElement.dataset.buste = 'absent';
    // sans buste, la boucle de rendu ne dessine jamais rien : le signal de première image part dès que l'interface
    // (dock, couronne, vues) est montée, un peu plus bas, au lieu d'attendre un P.rendre() qui ne viendra pas.
    requestAnimationFrame(() => { if (!premiereImage) { premiereImage = true; window.FauconPont?.requete?.('pretVisuel', '{}'); } });
  }

  const conversation = Conversation.monter(ui.corps('discussion'), {
    choisirEmotion, jouerAction, emotion: () => emotion, jouerReponse, emotionActive: () => Boolean(caseEmotion?.checked),
    statut: ui.statut, etape: ui.etape, visible: () => ui.partie() === 'discussion', notifier: (t) => window.Williams.notifier(t), reflechir,
  });
  const dansUi = (ev) => ui.contient(ev.target);
  const aura = document.getElementById('aura'); let auraCle = '', auraOp = -1;
  let leve = 0, basDispo = 0;   // montée du buste (px écran) pour que le dock ou la couronne ne cachent pas le visage
  const reduit = matchMedia('(prefers-reduced-motion: reduce)');

  let cibleRegard = [0, 0], regardTete = [0, 0], vitTete = [0, 0], regardYeux = [0, 0], vitYeux = [0, 0];
  let pointeur = null, regardPilote = null, regardLibre = null, finRegardLibre = 0;
  let sommeil = false, niveauSommeil = 0, surpriseDebut = -1, derniereActivite = 0, prochainRegard = 5500;
  const activite = () => { derniereActivite = maintenantPage(); if (sommeil) eveiller(); };
  const viser = (ev) => { pointeur = [ev.clientX * dpr, ev.clientY * dpr]; activite(); };
  addEventListener('pointermove', viser, { passive: true });
  addEventListener('pointerleave', () => { pointeur = null; });
  addEventListener('pointercancel', () => { pointeur = null; });
  let prochainClin = 2500, clinDebut = -1, clinDouble = false;
  addEventListener('pointerdown', (ev) => { activite(); if (dansUi(ev)) return; viser(ev); clinDebut = maintenantPage(); });

  // chargement : les 1,5 premières secondes de la vidéo (montée depuis le bas, pose, yeux, opacité, flou)
  const INTRO = 1.5, RELAIS = 1.1;
  let debut = -1;
  let phaseEtoile = 0, rotEtoile = 0;
  function dormir() { sommeil = true; regardPilote = null; }
  function eveiller() { sommeil = false; derniereActivite = maintenantPage(); choisirEmotion('neutre'); }
  function surprendre() { surpriseDebut = maintenantPage(); }
  function regarder(element) {
    if (!element?.getBoundingClientRect) return;
    const r = element.getBoundingClientRect();
    regardPilote = [(r.left + r.width / 2) * dpr, (r.top + r.height / 2) * dpr];
    finRegardLibre = maintenantPage() + 1800;
  }

  // ---------- forme compacte ----------
  // Une partie s'ouvre : Williams se ramasse en boule (le cou et les épaules rentrent sous la tête, la tête s'arrondit)
  // et file dans le coin ; le panneau prend la place à mesure qu'elle se libère. 600 ms. Fermeture : l'inverse.
  // b : forme (0 buste, 1 boule) ; e : trajet (0 au centre, 1 dans le coin) ; k : échelle (trajet avec un léger dépassement)
  const RAYON_BOULE = 165, CENTRE_BOULE = 360, DUREE_PASSAGE = 600;
  let passage = { vers: 0, t0: -1e9, b0: 0, e0: 0, k0: 0 }, bP = 0, eP = 0, kP = 0, fonduP = 1;
  // Réglages sur grand écran : le buste glisse dans la place libre à côté du panneau (aP : 0 au centre, 1 posé là)
  let aP = 0, scene = null;

  let avant = 0;
  function boucle(tReel) {
    const dtReel = Math.min(50, Math.max(0, tReel - reelAvant)); reelAvant = tReel;
    // contrôles et bandes de preuve : window.__pas fige l'horloge (0) ou l'avance d'un pas exact à l'image suivante
    if (window.__pas != null) { horloge += window.__pas; window.__pas = 0; } else horloge += dtReel * window.__vitesse;
    const maintenant = horloge;
    if (debut < 0) debut = maintenant;
    const dt = Math.min(0.05, (maintenant - avant) / 1000); avant = maintenant;
    const W = Math.round(innerWidth * dpr), H = Math.round(innerHeight * dpr);   // l'écran, même quand le canvas est réduit à la boule
    const mouvementNaturel = !reduit.matches;
    if (maintenant - derniereActivite > 180000) sommeil = true;
    if (mouvementNaturel && !sommeil && maintenant > prochainRegard) {
      regardLibre = [W * (0.28 + Math.random() * 0.44), H * (0.2 + Math.random() * 0.42)];
      finRegardLibre = maintenant + 1800 + Math.random() * 1800;
      prochainRegard = maintenant + 3500 + Math.random() * 6500;
    }
    if (maintenant > finRegardLibre) { regardPilote = null; regardLibre = null; }
    niveauSommeil += ((sommeil ? 1 : 0) - niveauSommeil) * (1 - Math.exp(-dt * (sommeil ? 0.7 : 1.8)));
    // respiration : 4,6 s par cycle, plus lente et plus ample dans le sommeil
    const respiration = mouvementNaturel ? 1 + (0.011 * (1 - niveauSommeil) + 0.006 * niveauSommeil) * Math.sin(maintenant * (0.00135 - niveauSommeil * 0.00055)) : 1;

    // ---- sentiment courant, rejoint en 560 ms ; geste en cours par-dessus ----
    const cibleE = { ...NEUTRE, ...EMOTIONS[emotion][1] };
    const palCible = (cibleE.pal || PAL.calme).flat();
    if (passageE) {
      const u = borne((maintenant - passageE.t0) / (reduit.matches ? 250 : DUREE_SENTIMENT));
      const kG = reduit.matches ? u : rebond(u), kC = reduit.matches ? u : doux(u);
      // l'endroit où poussent les piquants (crâne, crête, flammes) se décide AVANT qu'ils poussent, et ne se relâche
      // qu'APRÈS qu'ils se sont rétractés : sinon la longueur nouvelle s'applique d'abord partout, en hérisson
      const kP = Math.min(1, kG), avant = 1 - Math.pow(1 - kP, 8), apres = Math.pow(kP, 8);
      for (const c in etatE) etatE[c] = passageE.de[c] + (cibleE[c] - passageE.de[c]) * (GEOMETRIE.has(c) ? kG : PLACE.has(c) ? (cibleE[c] > passageE.de[c] ? avant : apres) : kC);
      for (let i = 0; i < 9; i++) palE[i] = passageE.palDe[i] + (palCible[i] - passageE.palDe[i]) * kC;
      if (u >= 1) passageE = null;
    } else {
      for (const c in etatE) etatE[c] = cibleE[c];
      for (let i = 0; i < 9; i++) palE[i] = palCible[i];
    }
    const x = { ...etatE }; let clinA = 0, suiviA = 1;
    if (action) {
      const [, duree, f] = ACTIONS[action.cle], u = (maintenant - action.t0) / 1000 / duree;
      if (u >= 1) { action.bouton.classList.remove('joue'); action = null; }
      else {
        const env = lisse(0, 0.15, u) * (1 - lisse(0.82, 1, u)), d = f(u, env);
        for (const c in d) if (c in x) x[c] += d[c];
        clinA = d.clin || 0; suiviA = 1 - env;
      }
    }
    // Réfléchir : l'animation du logo d'origine (vague autour de l'étoile, rotation lente), la tête qui se tourne vers
    // le haut ; le buste reste entier. Mouvement réduit : seule la couleur glisse vers celle de Curieux, puis revient.
    let pal = palE;
    if (reflechirDebut >= 0) {
      const u = reflechirTenu ? Math.min(0.5, (maintenant - reflechirDebut) / reflechirDuree) : (maintenant - reflechirDebut) / reflechirDuree;
      if (u >= 1) reflechirDebut = -1;
      else {
        const r = lisse(0, 0.14, u) * (1 - lisse(0.86, 1, u));
        if (reduit.matches) { const pc = PAL.curieux.flat(); pal = palE.map((v, i) => v + (pc[i] - v) * 0.6 * r); x.mel = Math.max(x.mel, 0.7 * r); }
        else { x.pensif = Math.max(x.pensif, r); x.lg = Math.max(x.lg, r); x.la += 0.24 * r; x.ta += 0.17 * r; x.ro -= 0.1 * r; x.ox += 12 * r; x.oy -= 10 * r; x.pau = Math.max(x.pau, 0.18 * r); x.suivi *= 1 - 0.7 * r; }
      }
    }

    // ---- place au repos : ordinateur, le buste d'origine posé en bas ; téléphone, centré entre le haut et le dock ----
    const c = ui.cadre();
    const debout = !c.large && H > W;
    let s0, ty0;
    if (debout) {
      const haut = 76 * dpr; basDispo += (ui.haut() * dpr - 16 * dpr - basDispo) * (basDispo ? 1 - Math.exp(-dt * 6) : 1);
      const bas = basDispo;
      s0 = Math.min(0.94 * W / 831, (bas - haut) / 1000) * val('taille') / 100 * respiration;
      ty0 = (haut + bas) / 2 - (134 + 1000 / 2) * s0;
    } else {
      s0 = Math.min(W / 1100, H / 1000) * val('taille') / 100 * respiration;
      // le buste monte juste assez pour que le menton passe au-dessus du dock ou de la couronne, sans que le crâne
      // remonte à moins de 48 px du haut
      const besoin = Math.max(0, Math.min(H - 1080 * s0 + 650 * s0 + 16 * dpr - ui.haut() * dpr, H - 1080 * s0 + 134 * s0 - 48 * dpr));
      leve += (besoin - leve) * (1 - Math.exp(-dt * 6));
      ty0 = H - 1080 * s0 - leve;
    }
    let cx0 = W / 2;
    if (c.atelier) scene = c.atelier;
    aP = reduit.matches ? (c.atelier ? 1 : 0) : aP + ((c.atelier ? 1 : 0) - aP) * (1 - Math.exp(-dt * 7));
    if (aP < 1e-3) aP = 0;
    if (scene && aP > 0) {
      // en grand dans la place libre : les épaules y tiennent (832 de large, un peu de marge), la crête reste à
      // 40 px du haut, le buste repose en bas de l'écran comme au repos sur l'ordinateur (le dock est caché)
      // Téléphone (scene.h) : la bande au-dessus des Réglages ; de la crête au haut des épaules (134 à 860) y tient,
      // le reste du buste passe derrière le verre du panneau
      const L = scene.x * dpr, R = (scene.x + scene.w) * dpr;
      const sA = Math.max(0.05, scene.h ? Math.min((R - L) / 900, scene.h * dpr / 726) : Math.min((R - L) / 900, (H - 40 * dpr) / 960)) * val('taille') / 100 * respiration;
      const tyA = scene.h ? (scene.y + 8) * dpr - 134 * sA : H - 1080 * sA;
      s0 += (sA - s0) * aP; ty0 += (tyA - ty0) * aP; cx0 += ((L + R) / 2 - cx0) * aP;
    }
    ty0 += x.affaisse * 24 * s0;   // Abattu : tête et épaules s'enfoncent
    ty0 = Math.max(ty0, 14 * dpr - (134 - Math.max(0, x.pL)) * s0);   // une crête ou des flammes restent dans l'écran
    const tx0 = cx0 - 799.5 * s0;

    // ---- passage vers la boule et retour ----
    const vers = c.partie && !c.atelier ? 1 : 0;
    if (vers !== passage.vers) passage = { vers, t0: maintenant, b0: bP, e0: eP, k0: kP };
    const u = borne((maintenant - passage.t0) / DUREE_PASSAGE);
    if (reduit.matches) {
      // fondu enchaîné : le buste s'efface, la boule paraît à sa place (ou l'inverse)
      const bascule = u >= 0.5 ? passage.vers : (passage.b0 > 0.5 ? 1 : 0);
      bP = eP = kP = bascule; fonduP = u >= 1 ? 1 : Math.abs(1 - 2 * u);
    } else if (vers) {
      bP = passage.b0 + (1 - passage.b0) * doux(borne(u / 0.75));
      eP = passage.e0 + (1 - passage.e0) * sortie(borne((u - 0.1) / 0.9));
      kP = passage.k0 + (1 - passage.k0) * rebond(borne((u - 0.1) / 0.9));
      fonduP = 1;
    } else {
      // la boule quitte d'abord le coin, puis grandit en route (sinon elle déborde de l'écran et mord le panneau)
      eP = passage.e0 * (1 - sortie(borne(u / 0.8)));
      kP = passage.k0 * (1 - rebond(borne((u - 0.15) / 0.85)));
      bP = passage.b0 * (1 - doux(borne((u - 0.25) / 0.75)));
      fonduP = 1;
    }
    // la boule : son rayon à l'écran (px CSS) compte les piquants, pour qu'une crête reste dans le coin
    const Lb = Math.max(0, x.pL) * (x.pX > 0.5 || x.fl > 0.5 ? 0.6 : 0.45);
    const sB = c.boule.r * dpr / (RAYON_BOULE + Lb) * respiration;
    const P0 = [tx0 + 799.5 * s0, ty0 + CENTRE_BOULE * s0], P1 = [c.boule.x * dpr, c.boule.y * dpr];
    const s = Math.pow(s0, 1 - kP) * Math.pow(sB, kP);
    // téléphone : la boule gagne la colonne de gauche avant de monter, elle passe sous le coin de la rangée d'onglets
    const eX = c.large ? eP : 1 - Math.sign(1 - eP) * Math.pow(Math.abs(1 - eP), 1.8);
    const centreB = [P0[0] + (P1[0] - P0[0]) * eX, P0[1] + (P1[1] - P0[1]) * eP];
    let contenu = [s, centreB[0] - 799.5 * s, centreB[1] - CENTRE_BOULE * s];
    // bord de la silhouette (px CSS) : le panneau s'y arrête. Tête ou boule, plus les piquants ; corps réduit vers le menton.
    {
      const kb = 1 - bP, ancre = 568 + (520 - 568) * bP;
      const demiTete = 159 + (RAYON_BOULE - 159) * bP + Math.max(0, x.pL) * 0.6 + 14;
      const demiCorps = 416 * kb + Math.max(0, x.pL) * 0.75 * kb;
      const basTete = 588 + (CENTRE_BOULE + RAYON_BOULE - 588) * bP + 10;
      const basCorps = kb > 0.004 ? ancre + (1160 - ancre) * kb : 0;
      ui.pousser({
        droite: (contenu[1] + (799.5 + Math.max(demiTete, demiCorps)) * s) / dpr,
        bas: (contenu[2] + Math.max(basTete, basCorps) * s) / dpr,
        avancement: Math.max(eP, aP),   // la navigation paraît aussi quand le buste est posé à côté des Réglages
      });
      ui.placerBoule(centreB[0] / dpr, centreB[1] / dpr, c.boule.r, bP > 0.9 && eP > 0.9);   // zone de clic : le rayon prévu, fixe
      const cleAura = pal.map((v) => Math.round(v * 255)).join(' ') + c.boule.x + ',' + c.boule.y;
      if (cleAura !== auraCle) {
        auraCle = cleAura;
        const rgb = (i) => pal.slice(i, i + 3).map((v) => Math.round(v * 255)).join(' ');
        aura.style.setProperty('--a1', rgb(0)); aura.style.setProperty('--a2', rgb(3)); aura.style.setProperty('--a3', rgb(6));
        aura.style.setProperty('--bx', c.boule.x + 'px'); aura.style.setProperty('--by', c.boule.y + 'px'); aura.style.setProperty('--br', c.boule.r + 'px');
      }
      const opAura = Math.round(eP * eP * 1000) / 1000;
      if (opAura !== auraOp) { auraOp = opAura; aura.style.opacity = String(opAura); }
    }

    const teteEcran = [contenu[1] + 799.5 * s, contenu[2] + 380 * s];   // le regard vise depuis la tête, où qu'elle soit
    const temps = reduit.matches ? 0 : maintenant / 1000;   // flux de couleur et piquants immobiles si le mouvement est réduit
    const pointRegard = regardPilote || pointeur || regardLibre;
    if (document.getElementById('suivre').checked && pointRegard) {
      const p = x.suivi * suiviA;
      cibleRegard = [p * Math.max(-1, Math.min(1, (pointRegard[0] - teteEcran[0]) / (W * 0.45))), p * Math.max(-1, Math.min(1, (pointRegard[1] - teteEcran[1]) / (H * 0.45)))];
    } else cibleRegard = [0, 0];
    // regard : les yeux partent d'abord (ressort vif, 0,2 s), la tête suit (ressort amorti, 0,5 s)
    for (let i = 0; i < 2; i++) {
      const kY = 280, aY = kY * (cibleRegard[i] - regardYeux[i]) - 2 * Math.sqrt(kY) * vitYeux[i];
      vitYeux[i] += aY * dt; regardYeux[i] += vitYeux[i] * dt;
      const kT = 48, aT = kT * (cibleRegard[i] - regardTete[i]) - 2 * Math.sqrt(kT) * vitTete[i];
      vitTete[i] += aT * dt; regardTete[i] += vitTete[i] * dt;
    }
    const amortiB = 1 - 0.7 * bP;   // sur la boule, le regard tourne à peine : la boule ne roule pas sur elle-même
    const lacet = regardTete[0] * 0.6 * amortiB, tangage = -regardTete[1] * 0.35 * amortiB, roulis = -lacet * 0.08;   // amplitudes de la vidéo
    // clignements : toutes les 2,5 à 6 s, parfois doublés
    if (document.getElementById('auto').checked && maintenant > prochainClin) {
      clinDebut = maintenant; clinDouble = Math.random() < 0.2; prochainClin = maintenant + 2500 + Math.random() * 3500;
    }
    let clin = 0;
    if (clinDebut >= 0) {
      const v = (maintenant - clinDebut) / 1000, un = (w) => (w < 0 ? 0 : w < 0.07 ? w / 0.07 : w < 0.22 ? 1 - (w - 0.07) / 0.15 : 0);
      clin = Math.max(un(v), clinDouble ? un(v - 0.28) : 0);
      if (v > (clinDouble ? 0.5 : 0.22)) clinDebut = -1;
    }
    const micro = mouvementNaturel && !sommeil ? 1 : 0;
    const surprise = surpriseDebut >= 0 && maintenant - surpriseDebut < 650 ? Math.sin((maintenant - surpriseDebut) / 650 * Math.PI) : 0;
    // Calme : la tête tourne et s'incline doucement d'elle-même (périodes de 6 à 11 s)
    const bal = x.balance * micro;
    let pose = [
      lacet + x.la + micro * 0.016 * Math.sin(maintenant / 2700 + 0.7) + bal * 0.075 * Math.sin(maintenant / 1700) + surprise * 0.08,
      tangage + x.ta + micro * 0.011 * Math.sin(maintenant / 3400 + 1.2) + bal * 0.04 * Math.sin(maintenant / 1350 + 1.1) - surprise * 0.06,
      roulis + x.ro + micro * 0.016 * Math.sin(maintenant / 4100) + bal * 0.03 * Math.sin(maintenant / 1900 + 2.3),
      0,
      x.dy + micro * 2.2 * Math.sin(maintenant / 4200) - surprise * 5,
    ];
    let yeux = [Math.max(val('lEyeBlink') / 100, clin, clinA), Math.max(val('rEyeBlink') / 100, clin), Math.max(val('smileEyes') / 100, Math.min(1, x.so))];
    yeux = yeux.map((v) => Math.min(1, v + niveauSommeil));
    // logo « pensif » : vague de 1,6 s autour de l'étoile, respiration au même rythme, rotation lente (un tour en 8 s) ;
    // hors de « pensif », la rotation revient au douzième de tour le plus proche, où l'étoile retrouve le logo exact
    if (mouvementNaturel) phaseEtoile = (phaseEtoile + dt / 1.6) % 1;
    rotEtoile += dt * 0.8 * x.pensif;
    if (x.pensif < 0.5) rotEtoile += (Math.round(rotEtoile / (TAU / 12)) * (TAU / 12) - rotEtoile) * (1 - Math.exp(-dt * 5));
    const logoE = logo && x.lg > 0.01 ? [logo[0], logo[1], logo[2] * x.lg * (1 + 0.06 * x.pensif * Math.sin(TAU * phaseEtoile)), 1] : null;
    let opacite = fonduP, flou = [0, 0, W / 2, H / 2, 0];
    const ti = (maintenant - debut) / 1000;
    if (F && ti < INTRO && !reduit.matches) {   // mouvement réduit : pas de montée, pose finale d'emblée
      const e = F.etat(ti), w = lisse(RELAIS, INTRO, ti);
      contenu = [s * e.contenu[0], contenu[1] + s * e.contenu[1], contenu[2] + s * e.contenu[2]];
      pose = pose.map((v, i) => e.pose[i] + (v - e.pose[i]) * w);
      yeux = yeux.map((v, i) => e.yeux[i] + (v - e.yeux[i]) * w);
      opacite = e.opacite; flou = [e.flou[0] * s, 0, W / 2, H / 2, 40 * s];
    }
    const halo = [0.42 * val('glow') / 75, Math.max(0.5, 6.5 * val('glowWidth') / 50)];
    // regard en avance sur la tête, et les yeux qui remontent un peu sur la boule
    const decalYeux = [x.ox + (regardYeux[0] - regardTete[0]) * 16, x.oy + (regardYeux[1] - regardTete[1]) * 12 - 30 * bP];
    const boule = [1 - bP, bP, 568 + (520 - 568) * bP, RAYON_BOULE];
    // au repos, rien ne bouge entre deux images : ne pas redessiner épargne le processeur graphique
    const etat = [W, H, ...contenu, ...pose, ...yeux, ...halo, opacite, ...flou, ...(logoE || [0, 0, 0, 0]), x.ex, x.ey, x.pau, x.pente,
      x.pensif > 1e-3 ? phaseEtoile : 0, x.pensif, rotEtoile, ...decalYeux, temps, ...pal, x.mel, x.flux, x.lum, x.pL, x.pD, x.pC, x.pX,
      x.po, x.fl, x.co, x.pa, x.bw, x.bs, x.bz, x.br, ...boule];
    // panneau posé : le canvas se réduit à la boule. Le verre du panneau n'a plus, derrière lui, un fond qui change à
    // chaque image (la respiration, les clignements) : son filtre n'est plus recalculé, l'image tient en 16 ms.
    const petit = Boolean(c.partie) && bP > 0.999 && eP > 0.999 && fonduP >= 1 && ti >= INTRO;
    let region = [0, 0, W, H];
    if (petit) {
      const rr = Math.ceil(c.boule.r * dpr * (RAYON_BOULE + Math.max(0, x.pL) * 1.1 + 30) / (RAYON_BOULE + Lb) / 16) * 16;
      region = [Math.max(0, Math.round(centreB[0] - rr)), Math.max(0, Math.round(centreB[1] - rr)), Math.min(W, Math.round(centreB[0] + rr)), Math.min(H, Math.round(centreB[1] + rr))];
    }
    if (region.join(',') !== canvasCle) { canvasCle = region.join(','); poserCanvas(region, petit); dernier = null; }
    if (window.__forcer) for (const [k, v] of Object.entries(window.__forcer)) x[k] = v;   // contrôles : une image sans piquants, sans collier
    // seuil relevé (était 1e-4) : au repos, la respiration et le balancement de tête changent chaque coordonnée de
    // moins de 1e-3 par image (mesuré : ~6e-4 rad par image sur le lacet) ; à 1e-4, ce frémissement dépassait déjà le
    // seuil à chaque image et redessinait en continu, WebGL et le flou de verre (backdrop-filter) du dock compris,
    // ce que ce test était censé éviter. Un vrai geste ou une transition déplace de bien plus que 1e-3 : la
    // réactivité ne change pas, seul le coût au repos baisse.
    if (P && (window.__forcer || !dernier || etat.some((v, i) => Math.abs(v - dernier[i]) > 1e-3))) {
      dernier = window.__forcer ? null : etat;
      // géométrie pour les contrôles : écran = t + modèle × s (px du canvas), et l'état de la forme compacte
      window.__williams = { s: contenu[0], tx: contenu[1], ty: contenu[2], boule: bP, trajet: eP, pose: pose.slice(), decalYeux: decalYeux.slice() };
      P.rendre({
        region, echelle: 1, vue: region, contenu, pose, yeux,
        halo, rim: Film.REGLAGES.rim, fondu: Film.REGLAGES.fondu,
        opacite, repere: null, ui: null, coins: null, flou, fond: [1, 1, 1], logo: logoE,
        forme: [x.ex, x.ey, x.pau, x.pente], etoile: [phaseEtoile, x.pensif, rotEtoile], decalYeux,
        palette: [pal.slice(0, 3), pal.slice(3, 6), pal.slice(6, 9)], melange: x.mel, temps, flux: x.flux, lum: x.lum,
        piquants: [x.pL, x.pD, x.pC, x.pX], aspect: [x.po, x.fl, x.co, x.pa], brins: [x.bw, x.bs, x.bz, x.br],
        boule,
      });
      window.__apresRendu?.(canvas, maintenant);
      if (!premiereImage) { premiereImage = true; window.FauconPont?.requete?.('pretVisuel', '{}'); }
    }
    requestAnimationFrame(boucle);
  }
  window.Williams = {
    emotion: choisirEmotion,
    action: jouerAction,
    regarder,
    surprendre,
    partie: (nom) => ui.ouvrirPartie(nom),
    fermer: () => ui.fermerPartie(),
    agent: (nom, etat) => ui.agent(nom, etat),
    notifier: (texte) => { ui.notifier(texte); regarder(ui.notice()); },
    reflechir,
    dormir,
    reveiller: eveiller,
    etat: () => ({ emotion, sommeil, regardPilote: Boolean(regardPilote), reflechit: reflechirDebut >= 0 }),
  };
  window.dispatchEvent(new Event('williams:ready'));
  requestAnimationFrame((t) => { reelAvant = t; boucle(t); });
})();
