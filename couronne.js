// Interface de Williams : un dock en bas, une couronne de pastilles qui en sort, et un grand panneau de verre blanc.
// Quand une partie s'ouvre, Williams se ramasse en boule dans le coin pour lui laisser la place : le panneau occupe
// l'espace libéré, la navigation passe dans une colonne (ordinateur) ou une rangée (téléphone) à côté de la boule.
// Tout est simulé dans cette page : aucune requête, aucune commande réelle sur la machine.
(function (global) {
  'use strict';

  const svg = (d, t = 18) => `<svg viewBox="0 0 24 24" width="${t}" height="${t}" aria-hidden="true" focusable="false">${d}</svg>`;
  // icônes au trait, toutes en 24 x 24, trait de 1,5 (feuille de style), dessinées pour un verre clair
  const I = {
    couronne: '<circle cx="4.5" cy="15.5" r="2"/><circle cx="9" cy="8.5" r="2"/><circle cx="15" cy="8.5" r="2"/><circle cx="19.5" cy="15.5" r="2"/>',
    haut: '<path d="m18 15-6-6-6 6"/>',
    fermer: '<path d="M18 6 6 18"/><path d="m6 6 12 12"/>',
    micro: '<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><path d="M12 19v3"/>',
    retour: '<path d="m15 18-6-6 6-6"/>',
    discussion: '<path d="M7.9 20A9 9 0 1 0 4 16.1L2 22Z"/>',
    agents: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
    poste: '<rect x="3" y="4" width="18" height="12" rx="2"/><path d="M2 20h20"/>',
    reglages: '<path d="M21 4h-7M10 4H3M21 12h-9M8 12H3M21 20h-5M12 20H3M14 2v4M8 10v4M16 18v4"/>',
    recherche: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
    redaction: '<path d="M12 20h9"/><path d="M16.4 3.6a2.1 2.1 0 1 1 3 3L7 19l-4 1 1-4Z"/>',
    code: '<path d="m16 18 6-6-6-6"/><path d="m8 6-6 6 6 6"/>',
    agenda: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>',
    batterie: '<rect x="2" y="7" width="16" height="10" rx="2"/><path d="M22 11v2"/>',
    reseau: '<path d="M2 9a15 15 0 0 1 20 0"/><path d="M5 12.5a10 10 0 0 1 14 0"/><path d="M8.5 16a5 5 0 0 1 7 0"/><path d="M12 19.5h.01"/>',
    memoire: '<rect x="5" y="5" width="14" height="14" rx="2"/><path d="M9 9h6v6H9zM9 2v3M15 2v3M9 19v3M15 19v3M2 9h3M2 15h3M19 9h3M19 15h3"/>',
    disque: '<ellipse cx="12" cy="6" rx="8" ry="3"/><path d="M4 6v12c0 1.7 3.6 3 8 3s8-1.3 8-3V6"/><path d="M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"/>',
    fenetre: '<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 9h18"/>',
    onglet: '<path d="M3 20V8a2 2 0 0 1 2-2h5l2 3h7a2 2 0 0 1 2 2v9"/><path d="M2 20h20"/>',
    fichier: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z"/><path d="M14 3v5h5"/>',
    tableur: '<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M3 9h18M3 15h18M9 3v18"/>',
    verrou: '<rect x="4" y="11" width="16" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/>',
    veille: '<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5Z"/>',
    volume: '<path d="M11 5 6 9H3v6h3l5 4Z"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/><path d="M18.5 5.5a9 9 0 0 1 0 13"/>',
    luminosite: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
    alerte: '<path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9"/><path d="M10 21h4"/>',
    activite: '<path d="M22 12h-4l-3 9L9 3l-3 9H2"/>',
    calendrier: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18M8 14h.01M12 14h.01M16 14h.01M8 18h.01M12 18h.01"/>',
    corbeille: '<path d="M3 6h18"/><path d="M8 6V4h8v2"/><path d="M19 6l-1 14H6L5 6"/>',
    galerie: '<rect x="3" y="5" width="18" height="14" rx="2"/><circle cx="8" cy="10" r="1.5"/><path d="m21 15-5-5-8 7"/><path d="M3 15l4-4 3 3"/>',
    video: '<rect x="2" y="5" width="14" height="14" rx="2"/><path d="m22 8-6 4 6 4Z"/>',
    pdf: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z"/><path d="M14 3v5h5"/><path d="M8 13h2.5a1.5 1.5 0 0 1 0 3H8v-3Zm0 3v2"/>',
    html: '<path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z"/><path d="M14 3v5h5"/><path d="m10 13-2 2 2 2M14 13l2 2-2 2"/>',
    audio: '<path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/>',
    appareil: '<rect x="6" y="2" width="12" height="20" rx="2"/><path d="M10 18h4"/>',
    ordinateur: '<rect x="3" y="4" width="18" height="12" rx="2"/><path d="M8 20h8M12 16v4"/>',
    lien: '<path d="M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7"/><path d="M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7"/>',
    espace: '<path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"/>',
    sujet: '<path d="M4 6h16M4 12h10M4 18h7"/>',
  };
  const f = ' ';   // espace fine insécable, avant ?, :, %
  const lisse = (a, b, x) => { const u = Math.min(1, Math.max(0, (x - a) / (b - a))); return u * u * (3 - 2 * u); };
  const px = (v) => v + 'px';
  // Le seul échappeur des gabarits de ce fichier. Toute valeur venue de la source (messages, noms, titres, types,
  // états, relevés du poste) y passe avant d'entrer dans du HTML, en texte comme en attribut.
  const echapper = (t) => String(t ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const sansAccents = (t) => String(t).normalize('NFD').replace(/[̀-ͯ]/g, '').toLocaleLowerCase('fr');

  const PARTIES = {
    discussion: { nom: 'Discussion', icone: I.discussion },
    medias: { nom: 'Médias', icone: I.galerie },
    agents: { nom: 'Agents', icone: I.agents },
    poste: { nom: 'Poste', icone: I.poste },
    appareils: { nom: 'Appareils', icone: I.appareil },
    reglages: { nom: 'Réglages', icone: I.reglages },
  };
  const ORDRE = Object.keys(PARTIES);

  // couronne : arc de cercle de rayon 176 px centré 30 px sous le centre du dock
  const POSITIONS = [-56, -34, -12, 12, 34, 56].map((a) => { const t = a * Math.PI / 180; return [Math.round(176 * Math.sin(t)), Math.round(30 - 176 * Math.cos(t))]; });
  const DESSUS_ARC = -Math.min(...POSITIONS.map((p) => p[1])) + 28 - 26;   // de combien la couronne dépasse le haut du dock
  const DOCK = { l: 280, h: 52 };
  // forme compacte : centre et rayon de la boule (px CSS), largeur de la colonne qui la porte sur ordinateur,
  // hauteur de la bande des notifications au-dessus du panneau ; téléphone : hauteur de la rangée de la boule
  const BOULE = { ordi: { x: 74, y: 72, r: 44 }, tel: { x: 38, y: 40, r: 26 } };
  const COLONNE = 148, BANDE = 72, MARGE = 24, RANGEE_TEL = 80, MARGE_TEL = 8;
  const ATELIER_MIN = 1000;   // largeur (px CSS) à partir de laquelle les Réglages gardent Williams en grand à côté
  const ATELIER_TEL = 0.4;    // téléphone (3.0.10) : part de l'écran laissée au-dessus des Réglages pour Williams en grand

  // ---------- verre blanc : arête qui réfracte sur 24 px, centre pur à peine adouci, légère teinte blanche ----------
  // Chaque élément de verre reçoit son filtre, à sa taille : quatre bandes de 24 px posées au pixel près le long de ses
  // bords droits (sous-régions de primitives en px), faites de toutes petites images de 24 × 1 px étirées, et quatre
  // coins de la taille de son arrondi, où le décalage suit la normale de l'arc : c'est là que les lignes du fond se
  // courbent. Une image de la taille du panneau coûtait 50 ms par image au moteur ; ces morceaux ne coûtent rien.
  // Cartes : rouge = décalage horizontal, vert = vertical, 128 = aucun ; masque : alpha de l'arête.
  const B = 24;   // largeur de l'arête ; le décalage y va jusqu'à 13 px : les lignes du fond se resserrent et se courbent sans se replier
  const ECLAIRCIR = ['R', 'G', 'B'].map((c) => `<feFunc${c} type="linear" slope=".86" intercept=".14"/>`).join('');
  function bande(vertical, f) {   // f(t) -> [r, v, b, a], t = 0 au bord, 1 à B px dedans
    const c = document.createElement('canvas'); c.width = vertical ? 1 : B; c.height = vertical ? B : 1;
    const g = c.getContext('2d'), im = g.createImageData(c.width, c.height);
    for (let i = 0; i < B; i++) im.data.set(f((i + 0.5) / B).map(Math.round), 4 * i);
    g.putImageData(im, 0, 0); return c.toDataURL();
  }
  let BANDES = null;
  function bandes() {
    if (BANDES) return BANDES;
    const k = (t) => Math.pow(1 - t, 1.6);   // le décalage s'éteint sur la largeur de l'arête, plus vite près du dedans
    const retourne = (f) => (t) => f(1 - t);
    const g = (t) => [128 + 127 * k(t), 128, 0, 255], h = (t) => [128, 128 + 127 * k(t), 0, 255];
    const masque = (t) => [255, 255, 255, 255 * (1 - t)];
    BANDES = {
      g: bande(false, g), d: bande(false, retourne((t) => [128 - 128 * k(t), 128, 0, 255])),
      h: bande(true, h), b: bande(true, retourne((t) => [128, 128 - 128 * k(t), 0, 255])),
      mg: bande(false, masque), md: bande(false, retourne(masque)), mh: bande(true, masque), mb: bande(true, retourne(masque)),
    };
    return BANDES;
  }
  // Coins : carrés de côté c (au moins l'arrondi r, jusqu'à 72 px). L'épaisseur de l'arête suit la vraie distance au
  // bord arrondi ; la direction du décalage tourne, elle, sur tout le carré, comme autour d'un arc de rayon c : le long
  // du bord, à l'approche du coin, les lignes qui le traversent sont tirées de côté et se courbent.
  const COINS = {};
  function coins(r, c) {
    const cle = r + '-' + c;
    if (COINS[cle]) return COINS[cle];
    const fait = (sx, sy, masque) => {   // sx, sy : -1 coin gauche ou haut, +1 coin droit ou bas
      const cv = document.createElement('canvas'); cv.width = cv.height = c;
      const g = cv.getContext('2d'), im = g.createImageData(c, c);
      for (let j = 0; j < c; j++) for (let i = 0; i < c; i++) {
        const x = sx < 0 ? i + 0.5 : c - i - 0.5, y = sy < 0 ? j + 0.5 : c - j - 0.5;   // repère du coin haut gauche
        const dist = x < r && y < r ? r - Math.hypot(x - r, y - r) : Math.min(x, y);       // distance au bord arrondi
        const t = Math.min(1, Math.max(0, dist / B)), k = Math.pow(1 - t, 1.6);
        const vx = x - c, vy = y - c, d = Math.hypot(vx, vy) || 1;
        const nx = (sx < 0 ? 1 : -1) * vx / d, ny = (sy < 0 ? 1 : -1) * vy / d;   // normale sortante, à l'écran
        im.data.set(masque ? [255, 255, 255, 255 * (1 - t)] : [128 - 127 * k * nx, 128 - 127 * k * ny, 0, 255].map(Math.round), 4 * (j * c + i));
      }
      g.putImageData(im, 0, 0); return cv.toDataURL();
    };
    COINS[cle] = { hg: fait(-1, -1), hd: fait(1, -1), bg: fait(-1, 1), bd: fait(1, 1), mhg: fait(-1, -1, true), mhd: fait(1, -1, true), mbg: fait(-1, 1, true), mbd: fait(1, 1, true) };
    return COINS[cle];
  }
  function filtreVerre(id, w, h, ra) {
    const r = Math.max(B, Math.min(72, Math.floor(w / 2), Math.floor(h / 2), Math.max(ra, 72)));   // côté des carrés de coin
    const I = bandes(), K = coins(Math.min(ra, r), r), im = (href, x, y, l, t, res) => l > 0 && t > 0 ? `<feImage href="${href}" x="${x}" y="${y}" width="${l}" height="${t}" preserveAspectRatio="none" result="${res}"/>` : '';
    const noeuds = (n) => n.map((x) => `<feMergeNode in="${x}"/>`).join('');
    const pres = [h - 2 * r > 0, h - 2 * r > 0, w - 2 * r > 0, w - 2 * r > 0];   // bords droits présents (un dock en pilule n'en a que deux)
    const garder = (n) => n.filter((x, i) => i >= 4 || pres[i]);
    return `<filter id="${id}" filterUnits="userSpaceOnUse" primitiveUnits="userSpaceOnUse" x="0" y="0" width="${w}" height="${h}" color-interpolation-filters="sRGB">
      <feFlood flood-color="rgb(128,128,0)" result="neutre"/>
      ${im(I.g, 0, r, B, h - 2 * r, 'g')}${im(I.d, w - B, r, B, h - 2 * r, 'd')}${im(I.h, r, 0, w - 2 * r, B, 'h')}${im(I.b, r, h - B, w - 2 * r, B, 'b')}
      ${im(K.hg, 0, 0, r, r, 'chg')}${im(K.hd, w - r, 0, r, r, 'chd')}${im(K.bg, 0, h - r, r, r, 'cbg')}${im(K.bd, w - r, h - r, r, r, 'cbd')}
      <feMerge result="carte"><feMergeNode in="neutre"/>${noeuds(garder(['g', 'd', 'h', 'b', 'chg', 'chd', 'cbg', 'cbd']))}</feMerge>
      ${im(I.mg, 0, r, B, h - 2 * r, 'mg')}${im(I.md, w - B, r, B, h - 2 * r, 'md')}${im(I.mh, r, 0, w - 2 * r, B, 'mh')}${im(I.mb, r, h - B, w - 2 * r, B, 'mb')}
      ${im(K.mhg, 0, 0, r, r, 'mchg')}${im(K.mhd, w - r, 0, r, r, 'mchd')}${im(K.mbg, 0, h - r, r, r, 'mcbg')}${im(K.mbd, w - r, h - r, r, r, 'mcbd')}
      <feMerge result="bord">${noeuds(garder(['mg', 'md', 'mh', 'mb', 'mchg', 'mchd', 'mcbg', 'mcbd']))}</feMerge>
      <feGaussianBlur in="SourceGraphic" stdDeviation="1.5" edgeMode="duplicate" result="net"/>
      <feDisplacementMap in="net" in2="carte" scale="26" xChannelSelector="R" yChannelSelector="G" result="refracte"/>
      <feComposite in="refracte" in2="bord" operator="in" result="arete"/>
      <feComposite in="arete" in2="net" operator="over" result="verre"/>
      <feColorMatrix in="verre" type="saturate" values="1.2" result="vif"/>
      <feComponentTransfer in="vif">${ECLAIRCIR}</feComponentTransfer>
    </filter>`;
  }
  // chaque .verre (hors billes de la couronne) suit sa taille ; son filtre est refait quand elle change
  let nVerre = 0;
  const filtres = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  filtres.setAttribute('class', 'verre-filtres'); filtres.setAttribute('aria-hidden', 'true'); filtres.setAttribute('width', '0'); filtres.setAttribute('height', '0');
  // reconstruire ce filtre coute cher (SVG tissé a la main, feDisplacementMap, feImage vers des PNG generes) : mesure
  // sur Edge, de 100 a 340 ms par reconstruction (essais/mesures/3.0.7/*.json, ResizeObserverCallback). Le panneau
  // anime sa taille pendant 440 a 520 ms (morpher(), plus haut) : sans filtre a cette etape, ResizeObserver y
  // declenchait une reconstruction COMPLETE a chaque image, bloquant le thread principal l'essentiel de l'ouverture.
  // On ne reconstruit donc qu'une fois la taille stabilisee (attente courte, invisible ; le dernier etat gagne).
  const attenteVerre = new Map();
  const suiviVerre = new ResizeObserver((entrees) => {
    for (const e of entrees) {
      const el = e.target, w = Math.round(el.offsetWidth), h = Math.round(el.offsetHeight);
      clearTimeout(attenteVerre.get(el));
      if (!w && !h) continue;   // masqué : il garde son filtre pour sa prochaine apparition
      if (w < 2 * B || h < 2 * B) { el.style.removeProperty('--refraction'); delete el.dataset.verreTaille; continue; }
      // 3.0.11 : pendant un morphing (data-morphe), le verre garde le flou simple ; son filtre se refait après
      const essai = () => { if (el.hasAttribute('data-morphe')) attenteVerre.set(el, setTimeout(essai, 120)); else reconstruireVerre(el, w, h); };
      attenteVerre.set(el, setTimeout(essai, 90));
    }
  });
  function reconstruireVerre(el, w, h) {
    if (!el.dataset.verre) el.dataset.verre = 'verre-' + ++nVerre;
    const r = Math.max(B, Math.min(Math.round(parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0), Math.floor(w / 2), Math.floor(h / 2)));
    const id = el.dataset.verre, cle = w + 'x' + h + 'r' + r;
    if (el.dataset.verreTaille === cle) return;
    el.dataset.verreTaille = cle;
    filtres.querySelector('#' + id)?.remove();
    filtres.insertAdjacentHTML('beforeend', filtreVerre(id, w, h, r));
    el.style.setProperty('--refraction', `url(#${id})`);
  }
  function refracter(racine) { for (const el of racine.querySelectorAll ? [racine, ...racine.querySelectorAll('.verre')] : []) if (el.classList?.contains('verre') && !el.classList.contains('bille')) suiviVerre.observe(el); }

  // ---------- source unique : démonstration sur le web, cœur Faucon dans l'APK ----------
  const SOURCE = global.SourceWilliams.active;
  const REEL = SOURCE.mode === 'faucon';

  // ---------- message vocal : un seul geste, à l'accueil comme dans la discussion ----------
  // Maintenir enregistre, glisser le pouce loin du bouton annule (comme WhatsApp), relâcher envoie. Une interruption
  // du système (pointercancel : appel, geste de navigation, application quittée) annule toujours, n'envoie jamais.
  // Clavier et lecteur d'écran (activation sans doigt posé) : une activation commence, la suivante envoie, Échap annule.
  // signaler(texte) : retour à l'utilisateur ; donnees() : destinataire et citation ; envoye(m) : la bulle partie.
  const SEUIL_ANNULATION = 80;
  const branchesVocal = new Set();
  // aide (facultative) : rappel du geste, affiché quand l'enregistrement commence sous le doigt
  function brancherVocal(bouton, { signaler, donnees = () => ({}), envoye = () => {}, aide = '' }) {
    const libelle = bouton.getAttribute('aria-label');
    let mode = null, pid = null, departX = 0, dernierAppui = -Infinity;   // mode : null, 'maintien' ou 'bascule'
    const remettre = () => {
      mode = null; pid = null;
      bouton.classList.remove('enregistre', 'annulation');
      bouton.setAttribute('aria-label', libelle);
    };
    const commencer = () => {
      try { SOURCE.commencerVocal(donnees()); }
      catch (erreur) { signaler(erreur.message); return false; }
      bouton.classList.add('enregistre');
      navigator.vibrate?.(10);
      return true;
    };
    const finir = (annuler, raison) => {
      if (!mode) return;
      annuler = annuler || bouton.classList.contains('annulation');
      remettre();
      try {
        const r = SOURCE.terminerVocal(annuler);
        if (r.annulee) signaler(raison || (annuler ? 'Message vocal annulé.' : 'Message vocal trop court, annulé.'));
        else { signaler('Message vocal envoyé.'); if (r.m) envoye(r.m); }
      } catch (erreur) { signaler(raison || erreur.message); }
    };
    bouton.addEventListener('pointerdown', (ev) => {
      dernierAppui = ev.timeStamp;
      if (mode === 'bascule') { ev.preventDefault(); finir(false); return; }
      if (mode || (ev.pointerType === 'mouse' && ev.button !== 0)) return;
      ev.preventDefault();
      if (!commencer()) return;
      mode = 'maintien'; pid = ev.pointerId; departX = ev.clientX;
      if (aide) signaler(aide);
      try { bouton.setPointerCapture(ev.pointerId); } catch (e) { /* pointeur déjà relâché */ }
    });
    bouton.addEventListener('pointermove', (ev) => {
      if (mode !== 'maintien' || ev.pointerId !== pid) return;
      const loin = Math.abs(ev.clientX - departX) > SEUIL_ANNULATION;
      if (loin !== bouton.classList.contains('annulation')) { bouton.classList.toggle('annulation', loin); navigator.vibrate?.(10); }
    });
    bouton.addEventListener('pointerup', (ev) => { dernierAppui = ev.timeStamp; if (mode === 'maintien' && ev.pointerId === pid) finir(false); });
    const interrompre = (ev) => { dernierAppui = ev.timeStamp; if (mode === 'maintien' && ev.pointerId === pid) finir(true, 'Message vocal annulé.'); };
    bouton.addEventListener('pointercancel', interrompre);
    bouton.addEventListener('lostpointercapture', interrompre);
    bouton.addEventListener('contextmenu', (ev) => ev.preventDefault());   // l'appui long est le geste lui-même
    // activation sans doigt posé (clavier, lecteur d'écran) : aucun évènement de pointeur juste avant ce clic
    bouton.addEventListener('click', (ev) => {
      if (mode === 'maintien' || ev.timeStamp - dernierAppui < 1000) return;
      if (mode === 'bascule') { finir(false); return; }
      if (!commencer()) return;
      mode = 'bascule'; bouton.setAttribute('aria-label', 'Envoyer le message vocal');
      signaler('Enregistrement en cours. Activez à nouveau le bouton pour envoyer, ou Échap pour annuler.');
    });
    bouton.addEventListener('keydown', (ev) => {
      if (ev.key === 'Escape' && mode === 'bascule') { ev.preventDefault(); ev.stopPropagation(); finir(true, 'Message vocal annulé.'); }
    });
    const branche = {
      // l'application passe en arrière-plan : on arrête ici aussi (le pont abandonne de son côté, voir evenementVocal)
      cacher: () => finir(true, 'Message vocal annulé.'),
      // le pont a déjà abandonné l'enregistrement : il n'y a plus rien à arrêter, seulement l'affichage à remettre
      abandonne: (message) => { if (!mode) return; remettre(); signaler(message || 'Message vocal annulé.'); },
    };
    branchesVocal.add(branche);
    return branche;
  }
  document.addEventListener('visibilitychange', () => { if (document.hidden) for (const b of branchesVocal) b.cacher(); });
  function evenementVocal(e) {
    if (e?.type === 'vocal' && e.etat === 'annule') for (const b of branchesVocal) b.abandonne(e.message);
  }
  const AGENT_ICONES = { recherche: I.recherche, redaction: I.redaction, code: I.code, agenda: I.agenda,
    kevin: I.redaction, techlead: I.redaction, releve: I.agenda, agy: I.code, garde: I.recherche,
    humain: I.redaction, techleadFamille: I.redaction, session: I.code, prime: I.code };
  const iconeAgent = (a) => AGENT_ICONES[a.id] || AGENT_ICONES[a.famille] || I.agents;
  // 3.0.10 : les visages des agents de la 2.4.1 (encre et blanc, les familles se distinguent par la forme) ;
  // Kevin garde sa pastille « K ». La démonstration, dont les agents n'ont pas ces familles, garde ses icônes.
  const AVATARS = {
    techlead: '<path d="M7.5,27 v-5 a16.5,16.5 0 0,1 33,0 v5" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><path d="M18,13 h12 a9,9 0 0,1 9,9 v7 a9,9 0 0,1 -9,9 h-12 a9,9 0 0,1 -9,-9 v-7 a9,9 0 0,1 9,-9 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M7.5,21.5 h0 a3,3 0 0,1 3,3 v5 a3,3 0 0,1 -3,3 h0 a3,3 0 0,1 -3,-3 v-5 a3,3 0 0,1 3,-3 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M40.5,21.5 h0 a3,3 0 0,1 3,3 v5 a3,3 0 0,1 -3,3 h0 a3,3 0 0,1 -3,-3 v-5 a3,3 0 0,1 3,-3 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M40.5,32.5 c0,4.5 -3,7 -8.5,7" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><path d="M29.1,39.5 a1.9,1.9 0 1,0 3.8,0 a1.9,1.9 0 1,0 -3.8,0 Z" fill="#17191c"/><path d="M13.7,24.5 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M24.7,24.5 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M15.908,24.5 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M18.798,23.396 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M26.908,24.5 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M29.798,23.396 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M21.5,32 h5" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>',
    agy: '<path d="M17,44.5 a7,1.5 0 1,0 14,0 a7,1.5 0 1,0 -14,0 Z" fill="#17191c" fill-opacity="0.16"/><path d="M9,22 a15,15 0 1,0 30,0 a15,15 0 1,0 -30,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M5.5,27.5 c2,3.6 9.6,5.8 18.5,5.8 s16.5,-2.2 18.5,-5.8" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><path d="M13.7,19.5 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M24.7,19.5 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M15.908,19.5 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M18.798,18.396 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M26.908,19.5 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M29.798,18.396 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M21.5,26.5 h5" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>',
    garde: '<path d="M10,17 h28 v11 c0,6.8 -6.1,11.5 -14,11.5 S10,34.8 10,28 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M12.5,17 l1.8,-8.5 h19.4 l1.8,8.5 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M7.5,17 h33" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><path d="M22.3,12.5 a1.7,1.7 0 1,0 3.4,0 a1.7,1.7 0 1,0 -3.4,0 Z" fill="#17191c"/><path d="M13.7,25 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M24.7,25 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M15.908,25 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M18.798,23.896 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M26.908,25 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M29.798,23.896 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M21.5,32.5 h5" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>',
    session: '<path d="M11.5,10.5 h25 a5,5 0 0,1 5,5 v16 a5,5 0 0,1 -5,5 h-25 a5,5 0 0,1 -5,-5 v-16 a5,5 0 0,1 5,-5 Z" fill="#ffffff" stroke="#17191c" stroke-width="2" stroke-linejoin="round"/><path d="M24,36.5 v4.5 M18,41 h12" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/><path d="M13.2,22 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M25.2,22 a4.8,4.8 0 1,0 9.6,0 a4.8,4.8 0 1,0 -9.6,0 Z" fill="#ffffff" stroke="#17191c" stroke-width="1.75"/><path d="M15.408,22 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M18.298,20.896 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M27.408,22 a2.592,2.592 0 1,0 5.184,0 a2.592,2.592 0 1,0 -5.184,0 Z" fill="#14211d"/><path d="M30.298,20.896 a0.765,0.765 0 1,0 1.529,0 a0.765,0.765 0 1,0 -1.529,0 Z" fill="#f4f3ef"/><path d="M21.5,29.5 h5" fill="none" stroke="#17191c" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>',
  };
  const BOTS = { techlead: 'techlead', agy: 'agy', garde: 'garde', session: 'session', prime: 'session' };
  const avatarAgent = (a) => a.famille === 'humain' ? '<span class="avatar avatar-k" aria-hidden="true">K</span>'
    : REEL || BOTS[a.famille] ? `<span class="avatar" data-actif="${a.etat === 'occupe'}"><svg viewBox="0 0 48 48" aria-hidden="true">${AVATARS[BOTS[a.famille] || 'techlead']}</svg></span>`
    : `<span class="puce">${svg(a.icone)}</span>`;
  // les sujets d'un agent : rendus par le cœur (tout l'historique) ; à défaut, tirés des messages chargés
  const sujetsAgent = (a) => (Array.isArray(a.sujets) ? a.sujets : SOURCE.tousLesMessages().filter((m) => m.agent === a.id && m.sujet)
    .reduce((acc, m) => { const s = acc.find((x) => x.nom === m.sujet); if (s) s.nb++; else acc.push({ nom: m.sujet, nb: 1 }); return acc; }, [])).slice(0, 30);
  const agentsDeplies = new Set();
  const agentAffiche = (a) => ({ ...a, nonLus: Number(a.nonLus) || 0, icone: iconeAgent(a) });
  const AGENTS = SOURCE.agents().map(agentAffiche);
  const ETATS = { repos: 'Au repos', occupe: 'Occupé', termine: 'Terminé' };
  // sous et ligne reçoivent du TEXTE (titre, sous-titre) et l'échappent ; detail et droite sont des morceaux de HTML
  // déjà construits ici (jauge, sous, boutons), dont les valeurs ont été échappées par qui les a construits
  const sous = (t) => `<span class="sous">${echapper(t)}</span>`;
  const jauge = (p) => `<span class="jauge" aria-hidden="true"><i style="width:${Math.max(0, Math.min(100, Number(p) || 0))}%"></i></span>`;
  const ligne = (icone, titre, detail, droite = '') => `<li class="ligne"><span class="puce">${svg(icone)}</span>` +
    `<span class="texte"><span class="titre-ligne">${echapper(titre)}</span>${detail}</span>${droite}</li>`;
  const ICONE_TYPE = (m) => ({ image: I.galerie, sticker: I.galerie, video: I.video, audio: I.audio }[m.type]) || (m.piece?.type === 'PDF' ? I.pdf : m.piece?.type === 'HTML' ? I.html : I.fichier);
  const GENRE = (m) => m.type === 'image' || m.type === 'sticker' ? 'Images' : m.type === 'video' ? 'Vidéos' : m.type === 'audio' ? 'Audio' : m.piece?.type === 'PDF' ? 'PDF' : m.piece?.type === 'HTML' ? 'HTML' : 'Documents';
  // vignette dessinée : deux teintes par type, pour qu'une galerie de démonstration ne soit pas une liste d'icônes
  const TEINTES = { Images: ['#f9c4d2', '#fde7b0'], Vidéos: ['#c9d7ff', '#d9c8ff'], Audio: ['#c8f0de', '#d6ecff'], PDF: ['#ffd4c2', '#ffe9d6'], HTML: ['#d7e9ff', '#e4f7ef'], Documents: ['#e9e4f7', '#f4eee2'] };

  function monter() {
    document.body.appendChild(filtres);
    // la réfraction par filtre SVG en arrière-plan n'existe que dans les moteurs Chromium ; ailleurs, flou et éclat seuls
    if (/Chrome\/\d/.test(navigator.userAgent)) document.documentElement.classList.add('refraction');
    const reduit = matchMedia('(prefers-reduced-motion: reduce)');
    // innerWidth relu à chaque image par pousser() forçait une mise en page (profil de la 3.0.10) : lu au redimensionnement
    let estLarge = innerWidth >= 820;
    addEventListener('resize', () => { estLarge = innerWidth >= 820; });
    const large = () => estLarge;
    const finePointe = matchMedia('(pointer: fine)');

    // ---------- dock et couronne ----------
    const basEl = document.createElement('div'); basEl.id = 'bas';
    basEl.innerHTML =
      '<div id="couronne" role="group" aria-label="Parties" data-ouverte="false">' +
        ORDRE.map((c, i) => `<button type="button" class="pastille" data-partie="${c}" aria-label="${PARTIES[c].nom}" style="--x:${POSITIONS[i][0]}px;--y:${POSITIONS[i][1]}px">` +
          `<span class="bille verre">${svg(PARTIES[c].icone)}<span class="signal" aria-hidden="true"></span></span><span class="nom" aria-hidden="true">${PARTIES[c].nom}</span></button>`).join('') +
      '</div>' +
      '<div id="dock" class="verre">' +
        `<button type="button" class="dock-rond" aria-label="Parties" aria-expanded="false" aria-controls="couronne">${svg(I.couronne)}</button>` +
        `<button type="button" class="dock-texte" aria-controls="vue" aria-expanded="false"><span class="dock-libelle">Écrire à Williams</span><span class="dock-fleche">${svg(I.haut)}</span></button>` +
        (REEL ? `<button type="button" class="dock-micro" aria-label="Message vocal, maintenir pour enregistrer">${svg(I.micro)}</button>` : '') +
      '</div>' + (REEL ? '<p class="accueil-ligne" role="status" hidden></p>' : '');
    document.body.appendChild(basEl);
    const couronne = basEl.querySelector('#couronne'), pastilles = [...couronne.querySelectorAll('.pastille')];
    const dock = basEl.querySelector('#dock'), rond = dock.querySelector('.dock-rond'), texte = dock.querySelector('.dock-texte');
    const libelle = dock.querySelector('.dock-libelle');
    const micro = dock.querySelector('.dock-micro');
    couronne.inert = true;
    // ---------- Accueil (3.0.10) : sous le buste, une ligne calme ; le poste, les non-lus, WhatsApp s'il est coupé ----------
    const ligneAccueil = basEl.querySelector('.accueil-ligne');
    let hauteurLigne = 0;
    function majAccueil() {
      if (!ligneAccueil) return;
      const e = SOURCE.etat(), agents = SOURCE.agents().filter((a) => a.id !== 'kevin' && Number(a.nonLus) > 0);
      const n = agents.reduce((t, a) => t + Number(a.nonLus), 0);
      const nonLus = !n ? '' : agents.length === 1 ? `${n} réponse${n > 1 ? 's' : ''} de ${agents[0].nom}` : `${n} messages non lus`;
      const wa = e.rejeu || e.connecte ? '' : e.appaire ? 'WhatsApp en reconnexion' : 'WhatsApp non relié';
      const t = [global.PosteWilliams.resume(SOURCE.poste()), nonLus, wa].filter(Boolean).join(' · ');
      if (ligneAccueil.textContent !== t) ligneAccueil.textContent = t;
      ligneAccueil.hidden = !t;
      hauteurLigne = t ? ligneAccueil.getBoundingClientRect().height + 8 : 0;
    }

    // ---------- navigation à côté de la boule : colonne (ordinateur) ou rangée (téléphone) ----------
    const rail = document.createElement('nav'); rail.id = 'rail'; rail.className = 'verre'; rail.setAttribute('aria-label', 'Parties');
    rail.innerHTML = ORDRE.map((c) => `<button type="button" class="onglet" data-partie="${c}" aria-label="${PARTIES[c].nom}">${svg(PARTIES[c].icone, 20)}<span class="onglet-nom">${PARTIES[c].nom}</span><span class="signal" aria-hidden="true"></span></button>`).join('');
    document.body.appendChild(rail);
    rail.inert = true;
    const onglets = [...rail.querySelectorAll('.onglet')];
    // pastille liquide de la barre (liquide.js, comme .ll-glisse d'un autre projet) : elle suit l'onglet actif d'un point
    // à l'autre et porte la copie blanche des onglets. Elle GLISSE seulement quand la partie change ; une simple
    // géométrie (rotation, forme, barre qui apparaît) la pose d'un coup. poserVue() puis majDock() l'appellent tous deux
    // pendant un changement d'onglet : le premier glisse, le second trouve la même cible et ne fait rien.
    const glisseRail = global.Liquide.glisseur(rail, { prefixe: 'rail', boutons: () => onglets, actif: () => onglets.find((o) => o.dataset.partie === partie),
      cle: () => partie, visible: () => !!rail.dataset.visible, forme: null });
    const placerIndicateur = glisseRail.placer;

    // ---------- panneau ----------
    const vue = document.createElement('section');
    vue.id = 'vue'; vue.className = 'verre'; vue.dataset.etat = 'ferme'; vue.setAttribute('aria-labelledby', 'vue-titre');
    vue.innerHTML = '<div class="vue-cadre"><div class="vue-tete"><h2 class="vue-titre" id="vue-titre" tabindex="-1"></h2><span class="vue-meta"></span>' +
      `<button type="button" class="vue-fermer" aria-label="Revenir à Williams" data-infobulle="Revenir à Williams">${svg(I.fermer)}</button></div>` +
      ORDRE.map((c) => `<div class="vue-corps" data-partie="${c}"></div>`).join('') + '</div>';
    document.body.appendChild(vue);
    vue.inert = true;
    const cadre = vue.querySelector('.vue-cadre'), titre = vue.querySelector('.vue-titre'), meta = vue.querySelector('.vue-meta');
    const corps = (c) => vue.querySelector(`.vue-corps[data-partie="${c}"]`);

    // la boule elle-même : une cible qui ramène Williams au centre (le dessin est dans le canvas, dessous)
    const boule = document.createElement('button'); boule.id = 'boule'; boule.type = 'button';
    boule.setAttribute('aria-label', 'Revenir à Williams'); boule.hidden = true;
    document.body.appendChild(boule);

    const voile = document.createElement('div'); voile.id = 'voile'; voile.hidden = true; document.body.appendChild(voile);
    const notice = document.createElement('div');
    notice.className = 'pilotage-notice verre'; notice.setAttribute('role', 'status'); notice.setAttribute('aria-live', 'polite');
    document.body.appendChild(notice);

    // ---------- géométrie ----------
    // ordinateur : la colonne de gauche porte la boule et la navigation, la bande du haut les notifications ;
    // téléphone : la rangée du haut porte la boule et les onglets, le panneau prend tout l'écran dessous
    // Réglages sur grand écran : Williams garde son buste, en grand, dans la place libre entre la navigation et le
    // panneau, qui devient une colonne à droite. On règle ce qu'on voit, au lieu de le régler sur une boule.
    // Téléphone (3.0.10) : Williams en grand au-dessus, les Réglages en feuille dessous.
    const enAtelier = (c) => c === 'reglages' && (!large() || innerWidth >= ATELIER_MIN);
    const hautAtelierTel = () => Math.round(RANGEE_TEL + (innerHeight - RANGEE_TEL) * ATELIER_TEL);
    // ---------- état ----------   (déclaré avant la géométrie : la forme du panneau dépend de la partie ouverte)
    let partie = null, statutConv = 'repos', fermeture = false;
    function rectCible() {
      const W = innerWidth, H = innerHeight;
      if (enAtelier(partie) && !large()) {
        const y = hautAtelierTel();
        return { x: MARGE_TEL, y, w: W - 2 * MARGE_TEL, h: H - y - MARGE_TEL, r: 24 };
      }
      if (enAtelier(partie)) {
        const w = Math.round(Math.min(460, Math.max(360, (W - COLONNE - MARGE) * 0.36)));
        return { x: W - MARGE - w, y: BANDE, w, h: H - BANDE - MARGE, r: 28 };
      }
      if (large()) return { x: COLONNE, y: BANDE, w: W - COLONNE - MARGE, h: H - BANDE - MARGE, r: 28 };
      // Discussion au téléphone : le fil va d'un bord à l'autre (demande de Kevin, 13/12), le panneau devient une feuille
      // posée sous la rangée, sans marge sur les côtés ni en bas, arrondie en haut seulement (rb : rayon du bas)
      if (partie === 'discussion') return { x: 0, y: RANGEE_TEL, w: W, h: H - RANGEE_TEL, r: 24, rb: 0 };
      return { x: MARGE_TEL, y: RANGEE_TEL, w: W - 2 * MARGE_TEL, h: H - RANGEE_TEL - MARGE_TEL, r: 24 };
    }
    const rayon = (c) => c.rb == null ? px(c.r) : `${px(c.r)} ${px(c.r)} ${px(c.rb)} ${px(c.rb)}`;
    let cible = rectCible();
    function poserVue() {
      cible = rectCible();
      Object.assign(vue.style, { left: px(cible.x), top: px(cible.y), width: px(cible.w), height: px(cible.h), borderRadius: rayon(cible) });
      rail.dataset.forme = large() ? 'colonne' : 'rangee';
      boule.dataset.forme = rail.dataset.forme;
      vue.toggleAttribute('data-atelier', enAtelier(partie));
      placerIndicateur();   // glisse si l'onglet actif vient de changer, se pose d'un coup sinon
    }
    // ---------- panneau morphique : il grandit depuis le bouton touché et s'y referme (comme sur l'ordinateur) ----------
    // 3.0.11, en FLIP : poserVue() pose le panneau UNE fois à sa forme de repos, puis seule sa transformation (origine
    // en haut à gauche) le fait partir de l'ancienne forme. En 3.0.10, left, top, width et height s'animaient : à chaque
    // image, tout le contenu était remis en page (les bulles de la Discussion recoupées à chaque largeur) et chaque
    // ResizeObserver du panneau (fil, pastilles des groupes, verre) relançait des lectures forcées. Chaque axe garde sa
    // courbe et son décalage (images clés échantillonnées). Le rayon s'anime à part, compensé par l'échelle (r / sx en
    // largeur, r / sy en hauteur) : une peinture du seul panneau, jamais une mise en page. Pendant le mouvement, le verre
    // passe au flou simple (data-morphe) : la réfraction SVG n'est ni recalculée à chaque image ni refaite en route.
    // pousser() garde la propriété translate, appliquée par-dessus cette transformation, et l'opacité.
    const rectDe = (el) => { const b = el.getBoundingClientRect(); return { x: b.left, y: b.top, w: b.width, h: b.height, r: Math.min(b.width, b.height) / 2 }; };
    let animsV = [];
    function morpher(de, vers, ouvrir, fondreCadre = true) {
      animsV.forEach((a) => a.cancel()); animsV = [];
      delete vue.dataset.morphe;
      if (reduit.matches) return;
      const L = cible;   // la forme posée : celle d'arrivée à l'ouverture, la forme de repos à la fermeture
      const { liquide, bezier, courbeBornee, borne } = global.Liquide, W = innerWidth, H = innerHeight;
      const jouer = (el, images, duree, delai, courbe, remplir = 'backwards') => { const a = el.animate(images, { duration: duree, delay: delai, easing: courbe, fill: remplir }); animsV.push(a); return a; };
      let axes;   // [départ, durée, courbe] : x (gauche et largeur), y (haut et hauteur), r (rayon)
      if (ouvrir) {
        // même courbe liquide que les pastilles (liquide.js) : le panneau dépasse un peu sa forme de repos puis s'y
        // pose. Chaque bord ne dépasse que de la place qu'il a jusqu'au bord de l'écran, et de 24 px au plus : sur un
        // panneau de 600 px, le dépassement plein de la courbe (un dixième de la course) ferait 50 px, un rebond de balle.
        const bord = (course, avant, apres) => borne(course, Math.min(26, course < 0 ? avant : apres));
        const kx = Math.min(bord(vers.x - de.x, vers.x, W), bord(vers.x + vers.w - de.x - de.w, W, W - vers.x - vers.w));
        const ky = Math.min(bord(vers.y - de.y, vers.y, H), bord(vers.y + vers.h - de.y - de.h, H, H - vers.y - vers.h));
        axes = { x: [0, 460, liquide(kx)], y: [70, 500, liquide(ky)], r: [0, 520, bezier(0.42, 0, 0.58, 1)] };
        if (fondreCadre) jouer(cadre, { opacity: [0, 1], transform: ['translateY(8px)', 'none'] }, 260, 320, 'ease-out');
      } else {
        jouer(cadre, { opacity: [getComputedStyle(cadre).opacity, 0] }, 160, 0, 'ease-in', 'both');
        axes = { y: [0, 440, bezier(0.5, 0, 0.2, 1)], x: [70, 480, bezier(0.45, 0, 0.15, 1.08)], r: [0, 480, bezier(0.42, 0, 0.58, 1)] };
      }
      const T = Math.max(...Object.values(axes).map(([d, t]) => d + t)), N = Math.ceil(T / 16);
      const av = (a, t) => a[2](Math.min(1, Math.max(0, (t - a[0]) / a[1])));
      const mix = (a, b, u) => a + (b - a) * u;
      const coins = (c) => [c.r, c.r, c.rb ?? c.r, c.rb ?? c.r];
      const forme = [], rayons = [];
      for (let i = 0; i <= N; i++) {
        const t = T * i / N, ux = av(axes.x, t), uy = av(axes.y, t), ur = av(axes.r, t);
        const x = mix(de.x, vers.x, ux), y = mix(de.y, vers.y, uy), sx = Math.max(0.01, mix(de.w, vers.w, ux) / L.w), sy = Math.max(0.01, mix(de.h, vers.h, uy) / L.h);
        const r = coins(de).map((v, j) => mix(v, coins(vers)[j], ur));
        forme.push({ offset: i / N, transform: `translate(${(x - L.x).toFixed(2)}px, ${(y - L.y).toFixed(2)}px) scale(${sx.toFixed(4)}, ${sy.toFixed(4)})` });
        rayons.push({ offset: i / N, borderRadius: r.map((v) => (v / sx).toFixed(1) + 'px').join(' ') + ' / ' + r.map((v) => (v / sy).toFixed(1) + 'px').join(' ') });
      }
      // la fermeture tient la forme du dock jusqu'à ce que le panneau ait disparu (terminerFermeture annule)
      vue.dataset.morphe = '';
      const a = jouer(vue, forme, T, 0, 'linear', ouvrir ? 'backwards' : 'both');
      // le rayon ne s'anime que si la forme change vraiment d'échelle (depuis le dock, vers lui, vers les Réglages) :
      // il repeint le panneau et son contenu à chaque image. D'une partie à l'autre (8 px de marge en plus ou en
      // moins), il prend sa valeur d'un coup, sous le mouvement
      if (Math.abs(de.w / L.w - 1) > 0.15 || Math.abs(de.h / L.h - 1) > 0.15 || Math.abs(vers.w / L.w - 1) > 0.15 || Math.abs(vers.h / L.h - 1) > 0.15)
        jouer(vue, rayons, T, 0, 'linear', ouvrir ? 'backwards' : 'both');
      if (ouvrir) a.finished.then(() => { delete vue.dataset.morphe; }, () => {});
    }
    poserVue();
    const dockRepos = () => ({ x: innerWidth / 2 - DOCK.l / 2, y: innerHeight - (large() ? 46 : 38) - DOCK.h, w: DOCK.l, h: DOCK.h });

    // Comme la 2.4.1 : tant que Poste reste ouvert et que le poste est lié en direct, un nouveau relevé toutes les
    // 5 s. Le téléphone n'en lance jamais deux à la fois ; la minuterie s'arrête d'elle-même quand la vue se ferme.
    let sondePoste = 0;
    const sonderPoste = () => {
      if (partie !== 'poste' || fermeture) { clearInterval(sondePoste); sondePoste = 0; return; }
      if (!document.hidden && SOURCE.poste().liaison?.appaire) SOURCE.actualiserPoste();
    };
    const reglage = {};
    const TEXTES_DOCK = { repos: 'Écrire à Williams', reflechit: 'Williams réfléchit', nouveau: 'Williams a répondu' };
    let quiRepond = '';   // 3.0.10 : le dock dit qui a répondu
    function majDock() {
      libelle.textContent = statutConv === 'nouveau' && quiRepond ? `${quiRepond.length > 22 ? quiRepond.slice(0, 21) + '…' : quiRepond} a répondu` : TEXTES_DOCK[statutConv];
      texte.setAttribute('aria-expanded', String(partie === 'discussion'));
      const signal = partie === 'discussion' ? 'repos' : statutConv;
      pastilles[0].dataset.signal = signal; onglets[0].dataset.signal = signal;
      for (const o of onglets) o.setAttribute('aria-current', o.dataset.partie === partie ? 'page' : 'false');
      placerIndicateur();
    }

    // ---------- couronne : les pastilles sortent de derrière le dock et s'étirent dans leur course ----------
    let animsC = [];
    const estOuverte = () => couronne.dataset.ouverte === 'true';
    function ouvrirCouronne(oui) {
      if (oui === estOuverte()) return;
      const depart = pastilles.map((p) => { const cs = getComputedStyle(p); return [cs.transform, cs.opacity]; });
      animsC.forEach((a) => a.cancel()); animsC = [];
      couronne.dataset.ouverte = String(oui); couronne.inert = !oui;
      rond.setAttribute('aria-expanded', String(oui));
      // 3.0.11 : visibility n'est plus dans les images clés. Propriété non composable, elle faisait jouer les six
      // animations (transform et opacity comprises) par le fil principal, image par image, sous le rendu de Williams ;
      // data-bouge garde les pastilles visibles le temps du mouvement, et le compositeur joue le reste seul.
      couronne.dataset.bouge = '';
      const finir = () => Promise.all(animsC.map((a) => a.finished)).then(() => { delete couronne.dataset.bouge; }, () => {});
      if (reduit.matches) {
        animsC = pastilles.map((p) => p.animate({ opacity: oui ? [0, 1] : [1, 0] }, { duration: 220, fill: 'backwards' }));
        finir();
        return;
      }
      pastilles.forEach((p, i) => {
        const [x, y] = POSITIONS[i], [tr, op] = depart[i];
        const images = oui
          ? [{ transform: tr, opacity: op },
            { transform: `translate(${x * 0.55}px, ${y * 0.6}px) scale(.86, 1.1)`, opacity: 1, offset: 0.4 },
            { transform: `translate(${x}px, ${y}px) scale(1.04, .97)`, offset: 0.76 },
            { transform: `translate(${x}px, ${y}px)` }]
          : [{ transform: tr, opacity: op },
            { transform: `translate(${x * 0.45}px, ${y * 0.5}px) scale(.88, 1.08)`, opacity: 1, offset: 0.5 },
            { transform: 'translate(0px, 0px) scale(.3)', opacity: 0 }];
        const centre = i === 2 || i === 3;   // les deux du milieu partent les premières et rentrent les dernières
        animsC.push(p.animate(images, oui
          ? { duration: 460, delay: centre ? 0 : 40 + 20 * Math.abs(i - 2.5), easing: 'cubic-bezier(.3,1.2,.5,1)', fill: 'backwards' }
          : { duration: 280, delay: centre ? 40 : 0, easing: 'cubic-bezier(.45,-0.2,.75,0)', fill: 'backwards' }));
      });
      finir();
    }

    // ---------- panneau : il prend la place que Williams libère ----------
    // Le rendu de Williams appelle pousser() à chaque image avec le bord de sa silhouette : le panneau glisse juste
    // assez pour ne jamais la toucher, et paraît à mesure que la place se libère. Seuls translate et opacity changent.
    let derniere = { dx: -1, dy: -1, o: -1, r: -1 };
    function pousser(b) {
      if (!partie && !fermeture) return;
      if (reduit.matches) return;   // mouvement réduit : fondus seulement (voir afficher et fermer)
      const ordi = large();
      // Réglages sur grand écran : le buste reste à côté du panneau, qui ne recule pas devant lui (agrandi par le
      // curseur Taille, il passe derrière le verre)
      const dx = ordi && !(enAtelier(partie) && !fermeture) ? Math.max(0, b.droite + 20 - cible.x) : 0;
      const dy = ordi || (enAtelier(partie) && !fermeture) ? 0 : Math.max(0, b.bas + 12 - cible.y);
      const part = ordi ? dx / cible.w : dy / cible.h;   // part du panneau encore repoussée
      const o = 1 - lisse(0.04, 0.32, part);
      // la navigation paraît quand la boule est presque posée, une pastille après l'autre
      const r = lisse(0.72, 1, b.avancement);
      if (Math.abs(dx - derniere.dx) > 0.05 || Math.abs(dy - derniere.dy) > 0.05) vue.style.translate = dx || dy ? `${dx.toFixed(1)}px ${dy.toFixed(1)}px` : '';
      if (Math.abs(o - derniere.o) > 0.002) vue.style.opacity = o.toFixed(3);
      if (Math.abs(r - derniere.r) > 0.002) rail.style.opacity = lisse(0, 0.3, r).toFixed(3);   // le verre de la navigation précède ses pastilles
      if (Math.abs(r - derniere.r) > 0.002) onglets.forEach((g, i) => {
        const k = lisse(i * 0.07, 0.58 + i * 0.07, r);
        // sa copie blanche, dans la pastille, entre du même pas : sans cela l'icône active apparaît avant son onglet
        const c = glisseRail.copies()[i], t = k < 1 ? (ordi ? `translate3d(${(-14 * (1 - k)).toFixed(1)}px, 0, 0)` : `translate3d(0, ${(-10 * (1 - k)).toFixed(1)}px, 0)`) : '';
        g.style.opacity = k.toFixed(3); g.style.transform = t;
        if (c) { c.style.opacity = g.style.opacity; c.style.transform = t; }
      });
      derniere = { dx, dy, o, r };
      if (fermeture && o <= 0.02 && basEl.dataset.retour) delete basEl.dataset.retour;
      if (fermeture && (o <= 0.001 || b.avancement <= 0.001)) terminerFermeture();
    }
    const placerBoule = (cx, cy, r, visible) => {
      boule.hidden = !visible || !partie;
      if (boule.hidden) return;
      boule.style.transform = `translate3d(${(cx - r).toFixed(1)}px, ${(cy - r).toFixed(1)}px, 0)`;
      if (boule.dataset.r !== String(Math.round(r))) { boule.dataset.r = String(Math.round(r)); boule.style.width = boule.style.height = px(2 * Math.round(r)); }
    };

    let dernierOrigine = null;
    function afficher(c, origine) {
      if (partie === c && !fermeture) { fermer(true); return; }   // l'onglet actif ramène Williams au centre
      // la forme à l'écran se lit AVANT toute écriture : lue après le changement de contenu, elle forçait une mise en
      // page entière de la nouvelle partie à l'ancienne taille, puis une seconde à la nouvelle, dans la même image
      const visible = partie && !fermeture ? rectDe(vue) : null;
      if (REEL && partie === 'poste' && c !== 'poste') posteReel.fermer();
      if (REEL && c === 'poste') {
        SOURCE.actualiserPoste(); posteReel.ouvrir();
        if (!sondePoste) sondePoste = setInterval(sonderPoste, 5000);
      }
      if (REEL && c === 'appareils') dessinerAppareils();
      if (REEL && c === 'medias') { SOURCE.chargerTout(); dessinerMedias(); }
      const deja = !!partie && !fermeture;
      fermeture = false;
      partie = c;
      if (c === 'discussion' && statutConv === 'nouveau') statutConv = 'repos';
      for (const el of vue.querySelectorAll('.vue-corps')) el.classList.toggle('actif', el.dataset.partie === c);
      vue.dataset.partie = c;
      titre.textContent = PARTIES[c].nom; meta.textContent = META[c] ? META[c]() : '';
      majDock();
      ouvrirCouronne(false);
      basEl.dataset.masque = 'true'; basEl.inert = true; delete basEl.dataset.retour;
      rail.inert = false; rail.dataset.visible = 'true';
      if (!deja) placerIndicateur();   // le rail vient de devenir visible : capter sa vraie géométrie, posée d'un coup
      if (deja) {
        // panneau déjà ouvert : seul le contenu change, sauf en entrant dans les Réglages ou en en sortant sur grand
        // écran, où le panneau change de forme (colonne à droite, ou toute la place). Au téléphone, la Discussion est
        // une feuille d'un bord à l'autre et les autres parties gardent leur marge de 8 px (3.0.9) : le panneau change
        // de forme en passant de l'une aux autres. Mise en page et dessin du panneau à chaque image, ce changement
        // privait la pastille de la barre d'images pendant sa glissade (16 à 23 images au lieu de 20 à 22,
        // essais/mesures/3.0.9/navbar-mesures.txt) : il attend que la pastille soit posée (420 ms, liquide.js), le
        // contenu, lui, change tout de suite, comme en 3.0.8.
        // 3.0.11 : en FLIP, le panneau ne prend plus d'images à la pastille ; il change de forme en même temps
        // qu'elle glisse, depuis la forme qu'il a à l'écran (un aller-retour rapide repart d'où il est, sans saut)
        const avant = cible; poserVue();
        const change = avant.x !== cible.x || avant.w !== cible.w || avant.h !== cible.h;
        // au téléphone aussi, quand la forme change d'échelle (les Réglages sous Williams en grand), le contenu attend
        // la fin du mouvement : sous la transformation, il paraissait étiré (jusqu'à 1,68 fois sa hauteur)
        const fondre = large() || Math.abs(visible.w / cible.w - 1) > 0.15 || Math.abs(visible.h / cible.h - 1) > 0.15;
        if (change) morpher({ ...avant, x: visible.x, y: visible.y, w: visible.w, h: visible.h }, cible, true, fondre);
        if ((!change || !fondre) && !reduit.matches) corps(c).animate({ opacity: [0, 1], transform: ['translate3d(0, 8px, 0)', 'none'] }, { duration: 260, easing: 'cubic-bezier(.3,1.25,.5,1)' });
      } else {
        dernierOrigine = origine || dock;
        const de = rectDe(dernierOrigine);
        poserVue();
        morpher(de, cible, true);
        vue.dataset.etat = 'ouvert'; vue.inert = false;
        derniere = { dx: -1, dy: -1, o: -1, r: -1 };
        if (reduit.matches) {
          vue.style.translate = ''; vue.style.opacity = '1'; rail.style.opacity = '1';
          onglets.forEach((g) => { g.style.opacity = '1'; g.style.transform = ''; });
          vue.animate({ opacity: [0, 1] }, { duration: 240, easing: 'linear' });
          rail.animate({ opacity: [0, 1] }, { duration: 240, easing: 'linear' });
        } else {
          // la première image vient de la boucle de rendu : en attendant, le panneau reste invisible
          vue.style.opacity = '0'; vue.style.translate = large() ? '100vw 0' : '0 100vh';
          onglets.forEach((g) => { g.style.opacity = '0'; }); rail.style.opacity = '0';
        }
      }
      const champ = corps(c).querySelector('[data-focus]');
      if (champ && finePointe.matches) champ.focus({ preventScroll: true }); else titre.focus({ preventScroll: true });
    }
    function fermer(focaliser) {
      if (!partie) return;
      if (REEL && partie === 'poste') posteReel.fermer();
      const avaitFocus = vue.contains(document.activeElement) || rail.contains(document.activeElement) || document.activeElement === boule;
      partie = null; fermeture = true;
      majDock();
      vue.inert = true; rail.inert = true; boule.hidden = true;
      // le dock reste transparent (mais atteignable au clavier) tant que le panneau n'a pas presque disparu :
      // les deux ne se croisent jamais à l'écran
      delete basEl.dataset.masque; basEl.inert = false; basEl.dataset.retour = 'true';
      morpher({ ...rectDe(vue), r: cible.r, rb: cible.rb }, rectDe(dernierOrigine || dock), false);
      if (reduit.matches) {
        const a = vue.animate({ opacity: [1, 0] }, { duration: 240, easing: 'linear', fill: 'forwards' });
        rail.animate({ opacity: [1, 0] }, { duration: 240, easing: 'linear' });
        a.onfinish = () => { a.cancel(); terminerFermeture(); };
      }
      ouvrirCouronne(false);
      if (focaliser || avaitFocus) texte.focus({ preventScroll: true });
    }
    function terminerFermeture() {
      if (!fermeture) return;
      fermeture = false; delete basEl.dataset.retour;
      animsV.forEach((a) => a.cancel()); animsV = []; delete vue.dataset.morphe;   // la forme du dock, tenue jusqu'ici
      vue.dataset.etat = 'ferme'; vue.style.translate = ''; vue.style.opacity = ''; rail.style.opacity = '';
      delete rail.dataset.visible;
      onglets.forEach((g) => { g.style.opacity = ''; g.style.transform = ''; });
    }

    // ---------- commandes ----------
    rond.addEventListener('click', () => { ouvrirCouronne(!estOuverte()); if (estOuverte()) pastilles[0].focus({ preventScroll: true }); });
    texte.addEventListener('click', () => afficher('discussion', texte));
    // message vocal depuis l'accueil : même geste que dans la discussion (brancherVocal, plus haut).
    // Nouveau dans la 3.0 : la 2.4.1 n'enregistrait pas elle-même.
    if (micro) brancherVocal(micro, { signaler: (t) => notifier(t, { signal: false }), envoye: (m) => global.Conversation?.ajouterEnvoye?.(m) });
    for (const p of pastilles) p.addEventListener('click', () => afficher(p.dataset.partie, p));
    for (const o of onglets) o.addEventListener('click', () => afficher(o.dataset.partie, o));
    vue.querySelector('.vue-fermer').addEventListener('click', () => fermer(true));
    boule.addEventListener('click', () => fermer(true));
    // Échap, et le retour du téléphone dans l'application : la couronne se referme, sinon la partie ouverte
    const retour = () => {
      if (estOuverte()) { ouvrirCouronne(false); rond.focus({ preventScroll: true }); return true; }
      if (partie) { fermer(true); return true; }
      return false;
    };
    document.addEventListener('keydown', (ev) => { if (ev.key === 'Escape') retour(); });
    // flèches : d'une pastille à l'autre, d'un onglet à l'autre
    const flecher = (liste) => (ev) => {
      const i = liste.indexOf(document.activeElement), d = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[ev.key];
      if (i < 0 || !d) return;
      ev.preventDefault(); liste[(i + d + liste.length) % liste.length].focus();
    };
    couronne.addEventListener('keydown', flecher(pastilles));
    rail.addEventListener('keydown', flecher(onglets));
    // un toucher ailleurs referme la couronne
    document.addEventListener('pointerdown', (ev) => { if (estOuverte() && !basEl.contains(ev.target)) ouvrirCouronne(false); });
    // geste : glisser l'en-tête du panneau vers le bas ramène Williams
    let glisse = null;
    const tete = vue.querySelector('.vue-tete');
    tete.addEventListener('pointerdown', (ev) => { if (!ev.target.closest('button')) glisse = ev.clientY; });
    addEventListener('pointerup', (ev) => { if (glisse !== null && ev.clientY - glisse > 64) fermer(false); glisse = null; });
    addEventListener('pointercancel', () => { glisse = null; });   // geste repris par le système : rien à fermer
    addEventListener('resize', () => { poserVue(); });

    // ---------- confirmation sur place : un premier appui arme le bouton, le second confirme ----------
    // (pas de boîte de dialogue du navigateur : elle couvrirait la page et casserait le fil)
    function confirmer(b, texteRetour, question) {
      if (b.dataset.arme === 'true') { delete b.dataset.arme; b.textContent = b.dataset.libelle; return true; }
      b.dataset.libelle = b.textContent; b.dataset.arme = 'true'; b.textContent = 'Confirmer';
      if (texteRetour) texteRetour.textContent = question + ' Appuyez de nouveau sur Confirmer.';
      setTimeout(() => { if (b.dataset.arme === 'true') { delete b.dataset.arme; b.textContent = b.dataset.libelle; } }, 4000);
      return false;
    }

    // ---------- Agents ----------
    let enCours = null, rechercheAgents = '';
    const META = {
      agents: () => `${AGENTS.length} agents, ${AGENTS.filter((a) => a.etat === 'occupe').length} en cours`,
      medias: () => `${SOURCE.media().length} éléments`,
      poste: () => REEL ? posteReel.meta() : 'Simulation, aucune commande réelle',
      appareils: () => `${SOURCE.poste().appareils.length} appareil${SOURCE.poste().appareils.length > 1 ? 's' : ''}`,
    };
    corps('agents').innerHTML = `<div class="grille grille-agents">
      <section class="bloc bloc-large"><div class="entete-bloc"><p class="resume" data-agents-resume></p>
        <label class="recherche">${svg(I.recherche)}<input type="search" data-agents-recherche placeholder="Rechercher un agent ou un sujet" aria-label="Rechercher un agent ou un sujet"></label></div>
        <ul class="cartes" data-agents-liste></ul></section>
      <section class="bloc"><h3>Sujets récents</h3><ul class="liste" data-agents-sujets></ul></section>
      <section class="bloc"><h3>Autres espaces</h3><ul class="liste">
        ${ligne(I.espace, 'Moi', sous(REEL ? 'Vos messages et vos notes' : 'Messages envoyés, 4 cette semaine'), `<button type="button" class="bouton" data-agent-filtre="${REEL ? 'kevin' : 'tout'}">Ouvrir</button>`)}
        ${ligne(I.poste, 'Poste de suivi', sous(REEL ? (SOURCE.poste().relie ? 'Poste relié' : 'Poste non relié') : 'Au repos, dernière activité à 09:18'), `<button type="button" class="bouton" data-ouvrir="poste">Ouvrir</button>`)}
        ${ligne(I.discussion, 'Sessions', sous(REEL ? 'Sessions présentes dans le fil chargé' : 'Échange général, 12 messages'), `<button type="button" class="bouton" data-agent-filtre="${REEL ? 'sessions' : 'tout'}">Ouvrir</button>`)}
      </ul></section></div>`;
    const champAgents = corps('agents').querySelector('[data-agents-recherche]');
    function dessinerAgents() {
      AGENTS.splice(0, AGENTS.length, ...SOURCE.agents().map(agentAffiche));
      majAccueil();
      const q = sansAccents(rechercheAgents.trim());
      const occupes = AGENTS.filter((a) => a.etat === 'occupe').length;
      const nonLus = AGENTS.reduce((n, a) => n + a.nonLus, 0);
      corps('agents').querySelector('[data-agents-resume]').textContent = `${AGENTS.length} agents, ${occupes} en cours, ${nonLus} message${nonLus > 1 ? 's' : ''} non lu${nonLus > 1 ? 's' : ''}.`;
      const visibles = AGENTS.filter((a) => !q || sansAccents(`${a.nom} ${a.sujet} ${a.activite}`).includes(q));
      corps('agents').querySelector('[data-agents-liste]').innerHTML = visibles.length ? visibles.map((a) => {
        const sj = sujetsAgent(a), deplie = agentsDeplies.has(a.id), caches = sj.length - 5;
        const puces = sj.length ? `<span class="sujets-agent" role="group" aria-label="Sujets de ${echapper(a.nom)}">${sj.map((s, i) => `<button type="button" class="sujet-puce" data-agent-filtre="${echapper(a.id)}" data-sujet="${echapper(s.nom)}"${i >= 5 && !deplie ? ' hidden' : ''}>${echapper(s.nom)}${s.nb > 1 ? ` · ${s.nb}` : ''}</button>`).join('')}`
          + (caches > 0 ? `<button type="button" class="sujet-plus" data-sujets-plus="${echapper(a.id)}" aria-expanded="${deplie}">${deplie ? 'Moins de sujets' : `${caches} autre${caches > 1 ? 's' : ''} sujet${caches > 1 ? 's' : ''}`}</button>` : '') + '</span>' : '';
        return `<li class="carte-agent" data-agent="${echapper(a.id)}">
          ${avatarAgent(a)}
          <span class="carte-texte"><span class="carte-ligne"><strong>${echapper(a.nom)}</strong><span class="etat" data-etat="${echapper(a.etat)}">${ETATS[a.etat] || echapper(a.etat)}</span>${a.nonLus ? `<span class="non-lus">${a.nonLus} non lu${a.nonLus > 1 ? 's' : ''}</span>` : ''}</span>
            <span class="sous">Dernière action${f}: ${echapper(a.activite)}</span>${puces || `<span class="sous">Sujet${f}: ${echapper(a.sujet)}</span>`}</span>
          <button type="button" class="bouton" data-agent-filtre="${echapper(a.id)}" aria-label="Ouvrir l’échange avec ${echapper(a.nom)}">Ouvrir l’échange</button></li>`;
      }).join('')
        : '<li class="vide">Aucun agent ne correspond à cette recherche.</li>';
      const sujets = SOURCE.tousLesMessages().filter((m) => m.agent !== 'vous' && AGENTS.some((a) => a.id === m.agent))
        .reduce((acc, m) => { if (!acc.some((x) => x.sujet === m.sujet)) acc.push(m); return acc; }, [])
        .filter((m) => !q || sansAccents(`${m.sujet} ${m.agent}`).includes(q)).slice(0, 6);
      corps('agents').querySelector('[data-agents-sujets]').innerHTML = sujets.length ? sujets.map((m) => {
        const a = AGENTS.find((x) => x.id === m.agent);
        return ligne(I.sujet, m.sujet, sous(`${a.nom}, ${String(m.jour).toLocaleLowerCase('fr')} à ${m.heure}`), `<button type="button" class="bouton" data-agent-filtre="${echapper(a.id)}" data-message="${echapper(String(m.id))}">Reprendre</button>`);
      }).join('') : '<li class="vide">Aucun sujet ne correspond.</li>';
      if (partie === 'agents') meta.textContent = META.agents();
    }
    champAgents.addEventListener('input', () => { rechercheAgents = champAgents.value; dessinerAgents(); });
    corps('agents').addEventListener('click', (ev) => {
      const plus = ev.target.closest('[data-sujets-plus]');
      if (plus) { const id = plus.dataset.sujetsPlus; if (!agentsDeplies.delete(id)) agentsDeplies.add(id); dessinerAgents(); return; }
      const b = ev.target.closest('[data-agent-filtre], [data-ouvrir]');
      if (!b) return;
      if (b.dataset.sujet) {   // un sujet : l'échange de l'agent, ouvert sur le dernier message de ce sujet
        const id = b.dataset.agentFiltre, m = SOURCE.tousLesMessages().find((x) => (x.agent === id || x.groupe === id) && x.sujet === b.dataset.sujet);
        global.Conversation?.selectionner(id); afficher('discussion');
        if (m) setTimeout(() => global.Conversation?.allerAu?.(m.id), 60);
        return;
      }
      if (b.dataset.ouvrir) { afficher(b.dataset.ouvrir); return; }
      global.Conversation?.selectionner(b.dataset.agentFiltre);
      afficher('discussion');
      // « Reprendre » un sujet : le fil s'ouvre sur son message, mis en évidence (le fil n'est plus filtré par sujet)
      if (b.dataset.message) setTimeout(() => global.Conversation?.allerAu?.(b.dataset.message), 60);
    });
    dessinerAgents();
    if (!REEL) setTimeout(() => { const a = AGENTS[2]; if (a.etat === 'occupe' && enCours !== a.nom) { a.etat = 'termine'; a.activite = 'À l’instant, correction vérifiée'; dessinerAgents(); } }, 9000);
    // appelée par la discussion : nom = agent consulté, null = consultation finie
    function etape(nom) {
      const fini = AGENTS.find((a) => a.nom === enCours);
      if (fini) {
        fini.etat = 'termine'; fini.activite = 'À l’instant, consulté pour votre message';
        SOURCE.changement('agent', { id: fini.id, etat: fini.etat, activite: fini.activite });
        global.Williams?.surprendre?.();
      }
      enCours = nom;
      const a = AGENTS.find((x) => x.nom === nom);
      if (a) { a.etat = 'occupe'; a.activite = 'En cours, lit votre message'; SOURCE.changement('agent', { id: a.id, etat: a.etat, activite: a.activite }); }
      dessinerAgents();
    }
    function agent(nom, etat, activite) {
      const a = AGENTS.find((x) => x.id === nom || x.nom === nom);
      if (!a) return false;
      a.etat = ETATS[etat] ? etat : 'repos';
      a.activite = activite || (a.etat === 'termine' ? 'À l’instant, travail terminé' : 'À l’instant, activité simulée');
      SOURCE.changement('agent', { id: a.id, etat: a.etat, activite: a.activite });
      dessinerAgents();
      global.Williams?.regarder(corps('agents').querySelector(`[data-agent="${CSS.escape(String(a.id))}"]`) || corps('agents'));
      if (etat === 'termine') global.Williams?.surprendre?.();
      return true;
    }

    // ---------- Médias : galerie en grille, filtres par type, visionneuse ----------
    const TYPES = ['Tout', 'Images', 'Vidéos', 'PDF', 'HTML', 'Audio', 'Documents'];
    let typeMedia = 'Tout', rechercheMedia = '', mediaChoisi = 0, vueMedia = 'galerie';
    corps('medias').innerHTML = `<div class="grille grille-medias" data-vue-media="galerie">
      <section class="bloc galerie"><div class="entete-bloc"><div class="filtres" role="group" aria-label="Type de média" data-media-types></div>
        <label class="recherche">${svg(I.recherche)}<input type="search" data-media-recherche placeholder="Rechercher un média" aria-label="Rechercher un média"></label></div>
        <div class="tuiles" data-tuiles></div></section>
      <section class="bloc visionneuse" aria-label="Visionneuse" data-visionneuse></section></div>`;
    const grilleMedia = corps('medias').querySelector('.grille-medias');
    // dans l'application, toucher une tuile ouvre la visionneuse native : la colonne de démonstration n'a rien à montrer
    grilleMedia.classList.toggle('reel', REEL);
    // 3.0.11 : vraies vignettes (celles que WhatsApp joint aux images, vidéos, autocollants et documents), demandées au
    // pont par paquets, gardées ici ; null = le message n'en a pas
    const vignettesMedia = new Map();
    const VISUELS = new Set(['image', 'video', 'sticker']);
    function demanderVignettes(liste) {
      if (!REEL || !SOURCE.vignettes) return;
      const ids = liste.filter((m) => !vignettesMedia.has(m.id)).map((m) => m.id).slice(0, 60);
      if (!ids.length) return;
      let r = {};
      try { r = SOURCE.vignettes(ids); } catch (erreur) { /* sans vignette, la tuile garde son icône */ }
      for (const id of ids) vignettesMedia.set(id, typeof r[id] === 'string' && r[id].startsWith('data:image/') ? r[id] : null);
      for (const id of ids) {
        const url = vignettesMedia.get(id), v = url && corps('medias').querySelector(`[data-tuiles] [data-id="${CSS.escape(id)}"] .vignette`);
        if (v) { const img = document.createElement('img'); img.alt = ''; img.decoding = 'async'; img.src = url; v.replaceChildren(img, ...v.querySelectorAll('.tuile-badge')); }
      }
      if (liste.some((m) => !vignettesMedia.has(m.id))) setTimeout(() => demanderVignettes(liste), 0);
    }
    // les boutons de type restent en place, la pastille liquide glisse de l'un à l'autre : seuls l'état et le compteur changent
    const typesMedia = corps('medias').querySelector('[data-media-types]');
    typesMedia.innerHTML = TYPES.map((t) => `<button type="button" data-media-type="${t}" aria-pressed="false">${t}<span class="compte"></span></button>`).join('');
    const glisseTypes = global.Liquide.glisseur(typesMedia, { cadre: () => typesMedia.closest('.bloc') || typesMedia });
    global.Liquide.bords(typesMedia);
    function dessinerMedias() {
      const medias = SOURCE.media();
      const q = sansAccents(rechercheMedia.trim());
      for (const b of typesMedia.querySelectorAll('[data-media-type]')) {
        const t = b.dataset.mediaType;
        b.setAttribute('aria-pressed', String(t === typeMedia));
        b.lastElementChild.textContent = String(medias.filter((m) => t === 'Tout' || GENRE(m) === t).length);
      }
      glisseTypes.placer();
      const montres = medias.map((m, i) => [m, i]).filter(([m]) => (typeMedia === 'Tout' || GENRE(m) === typeMedia) && (!q || sansAccents(`${m.piece.nom} ${m.texte}`).includes(q)));
      // 3.0.10 : rangée par mois, du plus récent au plus ancien (les messages arrivent déjà dans cet ordre)
      let moisRendu = '';
      // 3.0.11 : grille dense de vignettes carrées ; une image, une vidéo ou un autocollant ne porte aucun texte (le
      // message qui l'accompagne se lit à l'ouverture), un document ou un son garde son nom sur une ligne
      corps('medias').querySelector('[data-tuiles]').innerHTML = montres.length ? montres.map(([m, i]) => {
        const [a, b] = TEINTES[GENRE(m)];
        const mois = m.ts ? new Date(m.ts).toLocaleDateString('fr-FR', { month: 'long', year: 'numeric' }) : '';
        const tete = mois && mois !== moisRendu ? `<h4 class="mois-media">${echapper(mois.charAt(0).toUpperCase() + mois.slice(1))}</h4>` : '';
        if (mois) moisRendu = mois;
        const visuel = VISUELS.has(m.type), url = vignettesMedia.get(m.id);
        const resume = [GENRE(m) === 'Documents' ? m.piece.type : GENRE(m), m.piece.nom, m.piece.taille, String(m.jour).toLocaleLowerCase('fr')].filter(Boolean).join(', ');
        return `${tete}<button type="button" class="tuile${visuel ? ' tuile-visuelle' : ''}" data-media="${i}" data-id="${echapper(m.id)}"${REEL ? '' : ` aria-pressed="${i === mediaChoisi}"`} aria-label="${echapper(resume)}">
          <span class="vignette" style="background:linear-gradient(135deg, ${a}, ${b})">${url ? `<img alt="" decoding="async" src="${echapper(url)}">` : svg(ICONE_TYPE(m), 24)}${m.type === 'video' ? `<span class="tuile-badge">${svg('<path d="m8 5 11 7-11 7z"/>', 12)}</span>` : ''}</span>
          ${visuel ? '' : `<span class="tuile-nom">${echapper(m.piece.nom)}</span>`}</button>`;
      }).join('') : '<p class="vide">Aucun média dans cette catégorie.</p>';
      demanderVignettes(montres.map(([m]) => m).filter((m) => VISUELS.has(m.type) || m.type === 'document'));
      dessinerVisionneuse();
    }
    let zoomMedia = 1, lectureMedia = false;
    function dessinerVisionneuse() {
      const medias = SOURCE.media(), m = medias[mediaChoisi];
      const v = corps('medias').querySelector('[data-visionneuse]');
      if (!m) { v.innerHTML = '<p class="vide">Choisissez un média.</p>'; return; }
      const [a, b] = TEINTES[GENRE(m)];
      const note = m.type === 'audio' ? (lectureMedia ? 'Lecture simulée, sans fichier sonore.' : 'Lecteur audio de démonstration.')
        : m.type === 'image' ? 'Image de démonstration, zoom et navigation simulés.' : m.type === 'video' ? 'Vidéo de démonstration.'
        : m.piece.type === 'HTML' ? 'Aperçu isolé, sans contenu local ni accès réseau.' : 'Aperçu du document de démonstration.';
      v.innerHTML = `<button type="button" class="bouton bouton-retour" data-media-action="galerie">${svg(I.retour)}<span>Retour à la galerie</span></button>
        <div class="apercu-media" style="background:linear-gradient(135deg, ${a}, ${b})"><span style="transform:scale(${zoomMedia})">${svg(ICONE_TYPE(m), 56)}</span></div>
        <h3 class="media-titre">${echapper(m.piece.nom)}</h3>
        <dl class="infos"><dt>Type</dt><dd>${echapper(m.piece.type)}</dd><dt>Taille</dt><dd>${echapper(m.piece.taille)}</dd><dt>Reçu</dt><dd>${echapper(`${m.jour}, ${m.heure}`)}</dd><dt>Message</dt><dd>${echapper(m.texte)}</dd></dl>
        <p class="note">${note}</p>
        ${m.type === 'image' ? `<label class="curseur"><span class="curseur-nom">Zoom</span><input type="range" min="1" max="3" step="0.5" value="${zoomMedia}" data-media-zoom aria-label="Zoom de la visionneuse"><output>${String(zoomMedia).replace('.', ',')}${f}×</output></label>` : ''}
        <div class="commandes">
          <button type="button" class="commande" data-media-action="precedent">${svg(I.retour)}<span>Précédent</span></button>
          <button type="button" class="commande" data-media-action="suivant"><span>Suivant</span>${svg('<path d="m9 18 6-6-6-6"/>')}</button>
          ${m.type === 'audio' ? `<button type="button" class="commande" data-media-action="lire">${lectureMedia ? 'Pause' : 'Lire'}</button>` : ''}
          <button type="button" class="commande" data-media-action="recuperer">Récupérer</button>
          <button type="button" class="commande" data-media-action="partager">Partager ou enregistrer</button>
          <button type="button" class="commande" data-media-action="message">Voir le message</button>
        </div><p class="retour" role="status" aria-live="polite"></p>`;
    }
    corps('medias').addEventListener('click', (ev) => {
      const t = ev.target.closest('[data-media-type]');
      if (t) { typeMedia = t.dataset.mediaType; dessinerMedias(); return; }
      const tuile = ev.target.closest('[data-media]');
      if (tuile) {
        mediaChoisi = Number(tuile.dataset.media); zoomMedia = 1; lectureMedia = false;
        if (REEL) { const medias = SOURCE.media(); SOURCE.ouvrirMedia(medias[mediaChoisi], medias); return; }
        vueMedia = 'visionneuse'; grilleMedia.dataset.vueMedia = vueMedia; dessinerMedias(); return;
      }
      const b = ev.target.closest('[data-media-action]');
      if (!b) return;
      const n = SOURCE.media().length, retour = () => corps('medias').querySelector('[data-visionneuse] .retour');
      const action = b.dataset.mediaAction;
      if (action === 'galerie') { vueMedia = 'galerie'; grilleMedia.dataset.vueMedia = vueMedia; return; }
      if (action === 'precedent' || action === 'suivant') { mediaChoisi = (mediaChoisi + (action === 'suivant' ? 1 : -1) + n) % n; zoomMedia = 1; lectureMedia = false; dessinerMedias(); return; }
      if (action === 'lire') { lectureMedia = !lectureMedia; dessinerVisionneuse(); return; }
      if (action === 'recuperer') {
        if (REEL) { const medias = SOURCE.media(); SOURCE.ouvrirMedia(medias[mediaChoisi], medias); }
        else retour().textContent = 'Pièce disponible dans la simulation. Aucune récupération réseau.';
      }
      if (action === 'partager') {
        if (REEL) { const medias = SOURCE.media(); SOURCE.ouvrirMedia(medias[mediaChoisi], medias); }
        else retour().textContent = 'Partage et enregistrement restent simulés.';
      }
      if (action === 'message') { const m = SOURCE.media()[mediaChoisi]; afficher('discussion'); setTimeout(() => global.Conversation?.allerAu?.(m.id), 60); }
    });
    corps('medias').addEventListener('input', (ev) => {
      if (ev.target.matches('[data-media-recherche]')) { rechercheMedia = ev.target.value; dessinerMedias(); }
      if (ev.target.matches('[data-media-zoom]')) { zoomMedia = Number(ev.target.value); ev.target.nextElementSibling.textContent = String(zoomMedia).replace('.', ',') + f + '×'; corps('medias').querySelector('.apercu-media span').style.transform = `scale(${zoomMedia})`; }
    });
    dessinerMedias();

    // ---------- Appareils : session WhatsApp et liaison directe ----------
    let codeAppairage = REEL ? '' : '482 913';
    let numeroAppairage = null;   // numéro du compte à relier, saisi ici et gardé dans les préférences : aucun n'est écrit dans le code
    // 3.0.10, comme la 2.4.1 : le code se copie, ouvre WhatsApp, se compte à rebours et se renouvelle seul avant
    // d'expirer (six fois au plus, le pont tient la limite) ; l'échec et la réussite de l'appairage arrivent en évènements
    let codeInfo = null, minuterieCode = 0, messageCode = '', renouvellement = false;
    const codeLisible = (c) => (c.length === 8 ? `${c.slice(0, 4)}-${c.slice(4)}` : c);
    function prendreCode(r, message) {
      const c = String(r?.code || '').replace(/[^A-Za-z0-9]/g, '').toUpperCase();
      codeInfo = c ? { code: c, expire: Number(r.expire) || Date.now() + 160000, gen: r.gen } : null;
      codeAppairage = c ? codeLisible(c) : '';
      messageCode = message;
      clearInterval(minuterieCode); minuterieCode = c ? setInterval(compteCode, 1000) : 0;
    }
    function texteCompte() {
      const s = Math.max(0, Math.floor((codeInfo.expire - Date.now()) / 1000));
      return `Valable encore ${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
    }
    function compteCode() {
      if (!codeInfo) { clearInterval(minuterieCode); minuterieCode = 0; return; }
      if (codeInfo.expire - Date.now() <= 5000) { renouvelerCode('Ce code arrive à expiration : Williams en demande un nouveau.'); return; }
      const z = corps('appareils').querySelector('[data-compte-code]');
      if (z) z.textContent = texteCompte();
    }
    function renouvelerCode(pourquoi) {
      if (renouvellement || !codeInfo) return;
      renouvellement = true; clearInterval(minuterieCode); minuterieCode = 0;
      messageCode = pourquoi; dessinerAppareils();
      setTimeout(() => {   // la demande bloque le temps que WhatsApp réponde : le message s'affiche d'abord
        try { prendreCode(SOURCE.renouvelerCode(), 'Nouveau code : l’ancien ne vaut plus. Saisissez celui-ci dans WhatsApp.'); }
        catch (erreur) {
          codeInfo = null; codeAppairage = '';
          messageCode = /plusieurs fois/.test(erreur.message) ? 'Le code a été renouvelé plusieurs fois sans être saisi : touchez Obtenir un code quand vous êtes prêt.' : `Le code n’a pas pu être renouvelé${f}: ${erreur.message}`;
        }
        renouvellement = false; dessinerAppareils();
      }, 60);
    }
    function evenementAppareils(e) {
      if (!REEL || !e) return;
      if (e.type === 'appairage_echec' && codeInfo && (e.gen == null || e.gen === codeInfo.gen)) {
        if (e.raison === 'expire' || e.raison === 'coupure') {
          renouvelerCode(e.raison === 'coupure' ? 'La connexion à WhatsApp s’est coupée pendant l’attente : Williams demande un nouveau code.' : 'Le code a expiré : Williams en demande un nouveau.');
          return;
        }
        prendreCode(null, `Appairage non validé${f}: ${e.detail || 'WhatsApp a refusé'}. WhatsApp accepte quatre appareils connectés au plus : si les quatre sont pris, retirez-en un (Appareils connectés, touchez l’appareil, Déconnexion), puis touchez Obtenir un code.`);
      } else if (codeInfo && SOURCE.etat().appaire) prendreCode(null, 'Appairage fait : Williams est relié à WhatsApp.');
    }
    const DROITS = [['discussion', 'Voir et écrire dans la discussion'], ['notifications', 'Recevoir les notifications'], ['pilotage', 'Piloter Williams']];
    const droits = {};
    const journal = [['Aujourd’hui', 'Cet appareil a été relié.'], ['Hier', 'Téléphone de démonstration relié.'], ['Lundi', 'Tablette de démonstration reliée.']];
    const droitsDe = (id) => (droits[id] ||= new Set(['discussion', 'notifications']));
    function dessinerAppareils() {
      if (REEL) {
        const e = SOURCE.etat(), liaison = SOURCE.poste().liaison || {};
        if (numeroAppairage === null) { try { numeroAppairage = SOURCE.preference('numero_appairage') || ''; } catch (erreur) { numeroAppairage = ''; } }
        corps('appareils').innerHTML = `<div class="grille grille-2">
          <section class="bloc"><h3>Session WhatsApp</h3>
            <p class="resume">${e.rejeu ? 'Conversation fictive rejouée, aucun envoi possible.' : e.appaire ? (e.connecte ? 'Cet appareil est appairé et connecté.' : 'Cet appareil est appairé, reconnexion en cours.') : 'Cet appareil n’est pas appairé.'}</p>
            <p class="note">Une seule conversation est lue et gardée. Le compte et la base chiffrée restent ceux de Williams.</p>
            ${!e.appaire && !e.rejeu ? `<label class="recherche"><input type="tel" inputmode="tel" autocomplete="tel" data-numero value="${echapper(numeroAppairage)}" placeholder="Votre numéro, indicatif du pays compris" aria-label="Votre numéro WhatsApp, indicatif du pays compris"></label>` : ''}
            <div class="commandes"><button type="button" class="commande" data-appareil="code"${e.appaire || e.rejeu ? ' disabled' : ''}>${codeInfo ? 'Nouveau code' : 'Obtenir un code'}</button>
            <button type="button" class="commande" data-appareil="revoquer"${!e.appaire || e.rejeu ? ' disabled' : ''}>Oublier cette session</button></div>
            ${codeAppairage ? `<p class="code-appairage" aria-label="Code d’appairage ${echapper(codeAppairage.split('').join(' '))}">${echapper(codeAppairage)}</p>
            <p class="sous centre" data-compte-code>${codeInfo ? texteCompte() : ''}</p>
            <div class="commandes"><button type="button" class="commande principal" data-appareil="ouvrirWa">Copier le code et ouvrir WhatsApp</button><button type="button" class="commande" data-appareil="copierCode">Copier le code</button></div>
            <ol class="etapes"><li>Touchez Copier le code et ouvrir WhatsApp.</li><li>Dans WhatsApp, touchez les trois points en haut à droite, puis Appareils connectés.</li>
              <li>Touchez Connecter un appareil, et déverrouillez le téléphone si on vous le demande.</li><li>Sous le cadre de scan, touchez Connecter avec le numéro de téléphone à la place.</li><li>Collez ou saisissez le code.</li></ol>
            <p class="note">Un code vit un peu moins de trois minutes : Williams en demande un nouveau tout seul avant qu’il expire. Si WhatsApp affiche une notification pour connecter un appareil, touchez-la : elle mène droit à la saisie du code.</p>` : ''}
            <p class="retour" role="status" aria-live="polite" data-retour-session>${echapper(messageCode)}</p></section>
          <section class="bloc"><h3>Liaison directe avec le poste</h3>
            <p class="resume">${liaison.appaire ? (liaison.repond ? 'Le poste répond par Tailscale.' : 'Le poste est lié mais ne répond pas pour le moment.') : 'Aucun poste lié par Tailscale.'}</p>
            <p class="note">La demande de liaison utilise la conversation technique existante. Sans liaison directe, le dernier relevé reçu reste visible.</p>
            <div class="commandes"><button type="button" class="commande" data-appareil="${liaison.appaire ? 'oublierPoste' : 'lierPoste'}"${e.rejeu ? ' disabled' : ''}>${liaison.appaire ? 'Oublier ce poste' : 'Lier ce poste'}</button></div>
            <p class="retour" role="status" aria-live="polite"></p></section>
          <section class="bloc"><h3>Autres appareils</h3><p class="resume">Le cœur ne liste pas les autres appareils du compte.</p>
            <p class="note">Leur révocation se fait dans WhatsApp, sous Appareils connectés. Les autorisations individuelles de la maquette ne sont pas inventées.</p></section></div>`;
        if (partie === 'appareils') meta.textContent = e.appaire || e.rejeu ? 'Session active' : 'Session à relier';
        majAccueil();
        return;
      }
      const appareils = SOURCE.poste().appareils, autres = appareils.filter((a) => !a.actuel);
      corps('appareils').innerHTML = `<div class="grille grille-3">
        <section class="bloc"><h3>Appareils reliés</h3><ul class="liste">${appareils.map((a) => ligne(a.actuel ? I.ordinateur : I.appareil, a.nom,
          sous(`${a.actuel ? 'Cet appareil, ' : ''}relié ${String(a.date).toLocaleLowerCase('fr')}, ${a.actuel ? 'en ligne' : a.vu || 'vu à l’instant'}`),
          a.actuel ? '<span class="etat" data-etat="termine">Actif</span>' : `<button type="button" class="bouton" data-appareil="revoquer" data-cible="${echapper(a.id)}">Révoquer</button>`)).join('')}</ul>
          <p class="note">La révocation coupe l’accès de l’appareil à Williams. Ici, elle reste simulée.</p></section>
        <section class="bloc"><h3>Appairer un appareil</h3>
          <ol class="etapes"><li>Ouvrez Williams sur l’autre appareil.</li><li>Choisissez Appairer, puis saisissez ce code.</li><li>Confirmez ici quand l’appareil paraît.</li></ol>
          <p class="code-appairage" aria-label="Code d’appairage ${echapper(codeAppairage)}">${echapper(codeAppairage)}</p>
          <div class="commandes"><button type="button" class="commande" data-appareil="code">Nouveau code</button><button type="button" class="commande" data-appareil="appairer">${svg(I.lien)}<span>Simuler l’appairage</span></button></div>
          <p class="retour" role="status" aria-live="polite"></p></section>
        <section class="bloc"><h3>Autorisations</h3>
          ${autres.map((a) => `<fieldset class="droits"><legend>${echapper(a.nom)}</legend>${DROITS.map(([k, t]) => `<label class="case"><input type="checkbox" data-droit="${k}" data-cible="${echapper(a.id)}"${droitsDe(a.id).has(k) ? ' checked' : ''}><span>${t}</span></label>`).join('')}</fieldset>`).join('') || '<p class="note">Aucun autre appareil relié.</p>'}
          <h3>Journal des liaisons</h3><ul class="liste">${journal.slice(0, 5).map(([q, t]) => ligne(I.lien, t, sous(q))).join('')}</ul></section></div>`;
      if (partie === 'appareils') meta.textContent = META.appareils();
    }
    dessinerAppareils();
    // le numéro passe par le pont d'un appel synchrone, comme le brouillon : une fois la frappe posée (500 ms), et
    // tout de suite quand le champ perd le focus ou quand l'application passe en arrière-plan
    let numeroAEcrire = null, attenteNumero = 0;
    const ecrireNumero = () => {
      clearTimeout(attenteNumero);
      if (numeroAEcrire === null) return;
      try { SOURCE.preference('numero_appairage', numeroAEcrire); numeroAEcrire = null; }
      catch (erreur) { /* réessayé à la prochaine frappe, perte du focus ou mise en arrière-plan */ }
    };
    corps('appareils').addEventListener('input', (ev) => {
      if (!REEL || !ev.target.matches('[data-numero]')) return;
      numeroAppairage = numeroAEcrire = ev.target.value.trim();
      clearTimeout(attenteNumero); attenteNumero = setTimeout(ecrireNumero, 500);
    });
    corps('appareils').addEventListener('focusout', (ev) => { if (ev.target.matches('[data-numero]')) ecrireNumero(); });
    document.addEventListener('visibilitychange', () => { if (document.hidden) ecrireNumero(); });
    corps('appareils').addEventListener('change', (ev) => {
      const c = ev.target.closest('[data-droit]'); if (!c) return;
      const d = droitsDe(c.dataset.cible); if (c.checked) d.add(c.dataset.droit); else d.delete(c.dataset.droit);
      const r = corps('appareils').querySelector('.retour'); if (r) r.textContent = 'Autorisation modifiée dans la simulation.';
    });
    corps('appareils').addEventListener('click', (ev) => {
      const b = ev.target.closest('[data-appareil]');
      if (!b || b.disabled) return;
      const action = b.dataset.appareil;
      let message = '';
      try {
        if (REEL) {
          if (action === 'code') {
            const nouveau = Boolean(codeInfo);
            const champ = corps('appareils').querySelector('[data-numero]');
            if (champ) numeroAppairage = champ.value.trim();
            if (!numeroAppairage) throw new Error('Saisissez d’abord votre numéro WhatsApp, indicatif du pays compris : aucun code n’a été demandé.');
            const r = SOURCE.changement('appareil', { action: 'appairer', numero: numeroAppairage });
            prendreCode(r, r.code ? (nouveau ? 'Nouveau code : l’ancien ne vaut plus. Saisissez celui-ci dans WhatsApp.' : 'Saisissez ce code dans WhatsApp en suivant les étapes ci-dessous. Williams attend la confirmation.') : 'Code non obtenu.');
            dessinerAppareils(); return;
          } else if (action === 'ouvrirWa' || action === 'copierCode') {
            if (!codeInfo) return;
            if (action === 'copierCode') { SOURCE.copier(codeInfo.code); message = 'Code copié.'; }
            else { SOURCE.ouvrirWhatsapp(codeInfo.code); message = 'Code copié : collez-le dans WhatsApp.'; }
            corps('appareils').querySelector('[data-retour-session]').textContent = message;
            return;
          } else if (action === 'revoquer') {
            if (!confirmer(b, b.closest('.bloc').querySelector('.note'), 'Oublier cette session WhatsApp ?')) return;
            SOURCE.changement('appareil', { action: 'oublier' }); prendreCode(null, ''); message = 'Session oubliée.';
          } else if (action === 'lierPoste') {
            SOURCE.lierPoste(); message = 'Demande envoyée. La liaison se terminera à la réponse du poste.';
          } else if (action === 'oublierPoste') {
            if (!confirmer(b, b.closest('.bloc').querySelector('.note'), 'Oublier la liaison directe avec ce poste ?')) return;
            SOURCE.oublierPoste(); message = 'Liaison directe oubliée.';
          }
          dessinerAppareils();
          corps('appareils').querySelector('.retour').textContent = message;
          return;
        }
        if (action === 'code') { codeAppairage = `${100 + Math.floor(Math.random() * 900)} ${100 + Math.floor(Math.random() * 900)}`; message = 'Nouveau code de démonstration, valable dix minutes.'; }
        else if (action === 'appairer') { SOURCE.changement('appareil', { action: 'ajouter' }); message = 'Appareil de démonstration ajouté, aucun code n’a été envoyé.'; journal.unshift(['À l’instant', 'Appareil simulé relié.']); }
        else if (action === 'revoquer') {
          if (!confirmer(b, b.closest('.bloc').querySelector('.note'), 'Révoquer cet appareil ?')) return;
          const nom = SOURCE.poste().appareils.find((x) => x.id === b.dataset.cible)?.nom || 'Appareil';
          SOURCE.changement('appareil', { action: 'oublier', id: b.dataset.cible }); message = 'Appareil révoqué dans la simulation.';
          journal.unshift(['À l’instant', `${nom} révoqué.`]);
        }
      } catch (erreur) { message = erreur.message; }
      dessinerAppareils();
      const r = corps('appareils').querySelector('.retour'); if (r) r.textContent = message;
    });

    // ---------- Poste ----------
    // Application (3.0.10) : poste.js, branché sur la passerelle comme la 2.4.1. Démonstration : la maquette
    // ci-dessous, où tout est simulé et rien ne part vers l'ordinateur.
    const posteReel = REEL ? global.PosteWilliams.monter(corps('poste'), { SOURCE, echapper, notifier: (t, o) => notifier(t, o) }) : null;
    const P = SOURCE.poste();
    const mesure = (v, suffixe = '') => echapper(REEL && (v === null || v === undefined) ? 'Non relié' : `${v}${suffixe}`);
    const pourcent = (v) => REEL && (v === null || v === undefined) ? 0 : v;
    if (!REEL) corps('poste').innerHTML = `<div class="grille grille-poste">
      <section class="bloc carte"><h3>Système</h3><ul class="liste">
        ${ligne(I.batterie, 'Batterie', jauge(pourcent(P.systeme.batterie)), `<span class="valeur">${mesure(P.systeme.batterie, f + '%')}</span>`)}
        ${ligne(I.reseau, 'Réseau', sous(REEL ? (SOURCE.poste().relie ? 'Liaison disponible' : 'Aucune liaison active') : 'Wi-Fi, signal fort'), `<span class="valeur">${echapper(P.systeme.reseau)}</span>`)}
        ${ligne(I.memoire, 'Mémoire', jauge(pourcent(P.systeme.memoire)), `<span class="valeur">${REEL ? (P.systeme.memoireDetail ? echapper(P.systeme.memoireDetail) : mesure(P.systeme.memoire, f + '%')) : '9,4 / 16 Go'}</span>`)}
        ${ligne(I.activite, 'Processeur', jauge(pourcent(P.systeme.processeur)), `<span class="valeur">${mesure(P.systeme.processeur, f + '%')}</span>`)}
        ${ligne(I.disque, 'Stockage', jauge(pourcent(P.systeme.stockage)), `<span class="valeur">${mesure(P.systeme.stockage, f + '%')}</span>`)}
      </ul><p class="note">${REEL && !SOURCE.poste().relie ? 'Reliez le poste ou recevez un relevé pour afficher ses mesures.' : `Allumé depuis ${echapper(P.systeme.uptime)}.`}</p></section>
      <section class="bloc carte"><h3>Onglets du navigateur</h3><ul class="liste" data-poste-onglets></ul><p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Applications</h3><ul class="liste" data-poste-apps></ul><p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Commandes</h3><div class="commandes">
        <button type="button" class="commande" data-commande="verrou">${svg(I.verrou)}<span>Verrouiller</span></button>
        <button type="button" class="commande" data-commande="veille">${svg(I.veille)}<span>Mettre en veille</span></button></div>
        <label class="curseur"><span class="curseur-nom">${svg(I.volume)}Volume</span><input type="range" min="0" max="100" value="${echapper(P.commandes.volume)}" data-curseur="volume"><output>${echapper(P.commandes.volume)}${f}%</output></label>
        <label class="curseur"><span class="curseur-nom">${svg(I.luminosite)}Luminosité</span><input type="range" min="30" max="100" value="${echapper(P.commandes.luminosite)}" data-curseur="luminosite"><output>${echapper(P.commandes.luminosite)}${f}%</output></label>
        <p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Fichiers récents</h3><ul class="liste">${P.fichiers.map((x, i) =>
        ligne(x.type === 'Tableur' ? I.tableur : x.type === 'Image' ? I.galerie : I.fichier, x.nom, sous(`${x.type}, ${/^\d/.test(x.date) ? 'à ' + x.date : String(x.date).toLocaleLowerCase('fr')}`), `<button type="button" class="bouton" data-poste="fichier" data-cible="${i}">Ouvrir</button>`)).join('')}</ul>
        <p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Activité</h3>
        <div class="mini-courbe" role="img" aria-label="Activité simulée sur la journée">${SOURCE.historique().jour.map((n) => `<i style="height:${(Number(n) || 0) * 2}px"></i>`).join('')}</div>
        <ul class="liste">${SOURCE.historique().applications.map((a, i) => ligne(I.fenetre, a, sous('Temps simulé sur 7 jours'), `<span class="valeur">${['1 h 24', '52 min', '18 min'][i]}</span>`)).join('')}</ul>
        <div class="commandes"><button type="button" class="commande" data-poste="periode">Voir 7 jours</button><button type="button" class="commande" data-poste="export">Exporter le relevé</button></div>
        <p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Alertes</h3>
        ${Object.entries(P.seuils).map(([nom, v]) => `<label class="curseur"><span class="curseur-nom">${echapper({ memoire: 'Mémoire' }[nom] || nom.charAt(0).toLocaleUpperCase('fr') + nom.slice(1))}</span><input type="range" min="50" max="100" value="${echapper(v)}" data-seuil="${echapper(nom)}"><output>${echapper(v)}${f}%</output></label>`).join('')}
        <div class="commandes"><button type="button" class="commande" data-poste="alertes" aria-pressed="true">${svg(I.alerte)}<span>Alertes actives</span></button><button type="button" class="commande" data-poste="suspension">Suspendre 1 h</button></div>
        <p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Traitements et calendrier</h3><ul class="liste" data-poste-file></ul>
        <ul class="liste">${P.calendrier.map((x) => ligne(I.calendrier, x, '')).join('')}</ul><p class="retour" role="status" aria-live="polite"></p></section>
      <section class="bloc carte"><h3>Entretien</h3><p class="resume" data-poste-entretien></p>
        <div class="commandes"><button type="button" class="commande" data-poste="corbeille">${svg(I.corbeille)}<span>Vider la corbeille</span></button>
        <button type="button" class="commande" data-poste="temporaires">Nettoyer les temporaires</button></div>
        <p class="retour" role="status" aria-live="polite"></p></section></div>`;
    function dessinerPoste() {
      if (REEL) { posteReel.actualiser(); majAccueil(); if (partie === 'poste') meta.textContent = META.poste(); return; }
      const p = SOURCE.poste();
      corps('poste').querySelector('[data-poste-onglets]').innerHTML = p.onglets.length ? p.onglets.map((t, i) =>
        ligne(I.onglet, t, sous(`Onglet ${i + 1}`), `<button type="button" class="bouton" data-poste="onglet" data-cible="${i}">Fermer</button>`)).join('') : '<li class="vide">Aucun onglet ouvert.</li>';
      corps('poste').querySelector('[data-poste-apps]').innerHTML = p.applications.length ? p.applications.map((a, i) =>
        ligne(I.fenetre, a.nom, sous(`${a.genre === 'processus' ? 'Processus' : 'Application'}, ${String(a.details).toLocaleLowerCase('fr')}, ${String(a.etat).toLocaleLowerCase('fr')}`),
          `<span class="actions-ligne"><button type="button" class="bouton" data-poste="stop" data-cible="${i}">Arrêter</button><button type="button" class="bouton" data-poste="relancer" data-cible="${i}">Relancer</button></span>`)).join('') : '<li class="vide">Aucune application.</li>';
      corps('poste').querySelector('[data-poste-file]').innerHTML = p.file.map((x) =>
        ligne(I.activite, x.titre, sous(`${x.heure}, ${String(x.etat).toLocaleLowerCase('fr')}`), `<button type="button" class="bouton" data-poste="file" data-cible="${echapper(x.id)}">Lancer</button>`)).join('');
      corps('poste').querySelector('[data-poste-entretien]').textContent = `${p.corbeille} élément${p.corbeille > 1 ? 's' : ''} dans la corbeille, ${p.temporaires} élément${p.temporaires > 1 ? 's' : ''} temporaire${p.temporaires > 1 ? 's' : ''}.`;
    }
    dessinerPoste();
    let finVoile = 0;
    function voiler(type) {
      voile.dataset.type = type;
      voile.innerHTML = type === 'verrou' ? `<div class="voile-contenu">${svg(I.verrou)}<span>Verrouillé</span><span class="sous">Aucune commande réelle</span></div>` : '';
      voile.hidden = false;
      clearTimeout(finVoile);
      voile.getAnimations().forEach((a) => a.cancel());
      const b = reduit.matches ? 0.05 : 0.2;
      voile.animate([{ opacity: 0 }, { opacity: 1, offset: b }, { opacity: 1, offset: 1 - b }, { opacity: 0 }], { duration: 1800, easing: 'ease-in-out' });
      finVoile = setTimeout(() => { voile.hidden = true; }, 1800);
    }
    const MESSAGES = REEL
      ? { verrou: 'Le verrouillage n’est pas offert par la passerelle actuelle.', veille: 'La mise en veille n’est pas offerte par la passerelle actuelle.' }
      : { verrou: 'Démonstration' + f + ': l’ordinateur n’a pas été verrouillé.', veille: 'Démonstration' + f + ': l’ordinateur n’a pas été mis en veille.' };
    corps('poste').addEventListener('click', (ev) => {
      const c = ev.target.closest('[data-commande]');
      // REEL : la passerelle n'offre ni verrouillage ni veille ; aucun voile ne doit prétendre qu'une action a eu
      // lieu. Démo seulement : le voile « Verrouillé » reste une mise en scène, déjà annoncée comme simulée.
      if (c) {
        if (!REEL) voiler(c.dataset.commande);
        c.closest('.bloc').querySelector('.retour').textContent = MESSAGES[c.dataset.commande];
        return;
      }
      const b = ev.target.closest('[data-poste]');
      if (!b) return;
      const action = b.dataset.poste, cibleP = b.dataset.cible;
      const texteRetour = b.closest('.bloc').querySelector('.retour');
      const p = SOURCE.poste(), app = p.applications[Number(cibleP)];
      try {
      if (action === 'stop' || action === 'corbeille' || action === 'temporaires') {
        const q = { stop: `Arrêter ${app?.nom || 'cette application'} ?`, corbeille: 'Vider la corbeille de démonstration ?', temporaires: 'Nettoyer les éléments temporaires ?' }[action];
        if (!confirmer(b, texteRetour, q)) return;
      }
      if (action === 'stop' || action === 'relancer') {
        SOURCE.changement('poste', { cle: 'application', cible: Number(cibleP), valeur: action });
        texteRetour.textContent = REEL ? `${app?.nom || 'Application'}${f}: demande transmise au poste.` : `${app?.nom || 'Application'}${f}: ${action === 'stop' ? 'arrêt' : 'relance'} simulé, aucune commande envoyée.`;
        dessinerPoste();
      } else if (action === 'onglet') {
        texteRetour.textContent = REEL ? `${p.onglets[Number(cibleP)] || 'Onglet'}${f}: fermeture demandée.` : `${p.onglets[Number(cibleP)] || 'Onglet'}${f}: fermeture simulée.`;
        SOURCE.changement('poste', { cle: 'onglet', cible: Number(cibleP) }); dessinerPoste();
      } else if (action === 'fichier') {
        texteRetour.textContent = REEL ? 'L’ouverture des fichiers récents n’est pas offerte par la passerelle actuelle.' : `${p.fichiers[Number(cibleP)]?.nom}${f}: ouverture simulée.`;
      } else if (action === 'alertes') {
        const active = !SOURCE.poste().alertes.actives;
        SOURCE.changement('poste', { cle: 'alertes', valeur: active });
        b.setAttribute('aria-pressed', String(active)); b.querySelector('span').textContent = active ? 'Alertes actives' : 'Alertes coupées';
        texteRetour.textContent = REEL ? (active ? 'Les alertes du poste reprennent.' : 'Les alertes du poste sont coupées.') : (active ? 'Les alertes de démonstration reprennent.' : 'Les alertes de démonstration sont suspendues.');
      } else if (action === 'suspension') {
        SOURCE.changement('poste', { cle: 'suspension', valeur: true }); texteRetour.textContent = REEL ? 'Alertes du poste suspendues pendant une heure.' : 'Suspension simulée pendant une heure.';
      } else if (action === 'periode') {
        b.textContent = b.textContent.includes('7') ? 'Voir 24 heures' : 'Voir 7 jours';
        texteRetour.textContent = `Historique simulé${f}: ${SOURCE.historique().semaine.join(', ')} unités.`;
      } else if (action === 'export') {
        if (REEL) { SOURCE.exporter(); texteRetour.textContent = 'Choisissez où enregistrer le relevé JSON.'; }
        else texteRetour.textContent = 'Relevé de démonstration prêt. Aucun fichier n’a été créé.';
      } else if (action === 'file') {
        SOURCE.changement('poste', { cle: 'file', id: cibleP, valeur: 'En cours' }); dessinerPoste();
        texteRetour.textContent = REEL ? 'Lancement du traitement demandé.' : 'Traitement simulé, aucun travail n’a été lancé.';
      } else if (action === 'corbeille' || action === 'temporaires') {
        SOURCE.changement('poste', { cle: action }); dessinerPoste();
        texteRetour.textContent = REEL ? 'Nettoyage demandé au poste.' : 'Nettoyage simulé. Aucun fichier n’a été supprimé.';
      }
      } catch (erreur) { texteRetour.textContent = erreur.message; }
    });
    // 'input' (à chaque mouvement du doigt) ne fait que l'affichage local, local et gratuit ; le pont n'est appelé
    // qu'une fois, sur 'change', quand le geste se termine (relâchement, ou flèches du clavier) : un curseur qui
    // glisse n'envoie plus une rafale de demandes toutes refusées de la même façon.
    corps('poste').addEventListener('input', (ev) => {
      const r = ev.target;
      if (r.dataset.curseur || r.dataset.seuil) {
        r.nextElementSibling.textContent = r.value + f + '%';
        if (!REEL && r.dataset.curseur === 'luminosite') document.getElementById('ecran').style.filter = r.value < 100 ? `brightness(${r.value / 100})` : '';
      }
    });
    corps('poste').addEventListener('change', (ev) => {
      const r = ev.target;
      try {
        if (r.dataset.curseur) {
          SOURCE.changement('poste', { cle: r.dataset.curseur, valeur: r.value });
        } else if (r.dataset.seuil) {
          SOURCE.changement('poste', { cle: 'seuil', nom: r.dataset.seuil, valeur: r.value });
        }
      } catch (erreur) { r.closest('.bloc').querySelector('.retour').textContent = erreur.message; }
    });

    majDock();
    // ---------- notifications : jamais sur un panneau, jamais sur la boule ----------
    // repos : en haut à droite (ordinateur), en haut au centre (téléphone) ; partie ouverte : dans la bande au-dessus
    // du panneau (ordinateur), ou à la place des onglets, le temps de la lire (téléphone)
    let finNotice = 0;
    // signal : la pastille Discussion prend le point « nouveau » ; pas pour un simple retour (vocal envoyé, erreur)
    function notifier(texteNotice, { signal = true } = {}) {
      const ordi = large();
      notice.textContent = texteNotice;
      notice.dataset.place = partie ? (ordi ? 'bande' : 'rangee') : (ordi ? 'coin' : 'haut');
      notice.style.left = notice.style.right = '';
      if (partie && ordi) notice.style.left = px(Math.round(cible.x + cible.w / 2));
      rail.dataset.notice = notice.dataset.place === 'rangee' ? 'true' : 'false';
      notice.classList.add('visible');
      if (signal) { pastilles[0].dataset.signal = 'nouveau'; if (partie !== 'discussion') onglets[0].dataset.signal = 'nouveau'; }
      global.Williams?.surprendre?.();
      clearTimeout(finNotice);
      finNotice = setTimeout(() => { notice.classList.remove('visible'); rail.dataset.notice = 'false'; }, 4200);
    }
    refracter(document.body);

    // préchauffage : la première peinture d'un panneau (cartes de bord de son verre, contenu de chaque partie) coûte
    // plusieurs images. On la paie une fois, à l'arrêt après l'entrée, sous un panneau transparent à 1 % et inerte ;
    // une partie ouverte entre-temps l'interrompt sans rien défaire
    const deuxImages = () => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)));
    async function prechauffer() {
      const fini = () => { document.documentElement.dataset.prechauffe = 'true'; };
      if (partie || fermeture) return fini();
      vue.dataset.etat = 'ouvert'; vue.style.opacity = '0.01'; vue.style.translate = '';
      rail.dataset.visible = 'true'; rail.style.opacity = '0.01';
      for (const c of Object.keys(PARTIES)) {
        for (const el of vue.querySelectorAll('.vue-corps')) el.classList.toggle('actif', el.dataset.partie === c);
        await deuxImages();
        if (partie || fermeture) return fini();
      }
      vue.dataset.etat = 'ferme'; vue.style.opacity = ''; rail.style.opacity = ''; delete rail.dataset.visible;
      fini();
    }
    setTimeout(() => (global.requestIdleCallback || setTimeout)(prechauffer), 2200);   // après l'entrée (1,5 s)

    return {
      corps,
      partie: () => partie,
      contient: (el) => basEl.contains(el) || vue.contains(el) || voile.contains(el) || rail.contains(el) || el === boule,
      // géométrie pour placer Williams : le rectangle du panneau (px CSS), la boule visée
      // atelier : la place du buste quand les Réglages sont ouverts sur grand écran (px CSS), sinon null
      cadre: () => ({ large: large(), partie, panneau: cible, boule: large() ? BOULE.ordi : BOULE.tel,
        atelier: !enAtelier(partie) || fermeture ? null : large() ? { x: COLONNE, w: Math.max(0, cible.x - 24 - COLONNE) }
          : { x: 0, w: innerWidth, y: RANGEE_TEL, h: hautAtelierTel() - RANGEE_TEL } }),
      regler: (r) => Object.assign(reglage, r),
      // haut du dock au repos, ou de la couronne ouverte (px CSS), pour que le buste dégage le menton
      haut: () => dockRepos().y - (estOuverte() ? Math.max(DESSUS_ARC, hauteurLigne) : hauteurLigne),
      statut: (s, qui) => { statutConv = s; quiRepond = s === 'nouveau' && qui ? String(qui) : ''; majDock(); },
      etape,
      agent,
      actualiserAgents: dessinerAgents,
      actualiserMedias: dessinerMedias,
      actualiserPoste: dessinerPoste,
      actualiserAppareils: (e) => { evenementAppareils(e); dessinerAppareils(); },
      ouvrirPartie: (c) => { if (PARTIES[c]) { if (partie === c && !fermeture) return; afficher(c); } },
      fermerPartie: () => fermer(false),
      retour,
      ouvrirCouronne: (oui) => ouvrirCouronne(Boolean(oui)),
      notifier,
      notice: () => notice,
      pousser, placerBoule,
      afficher, fermer,
    };
  }

  global.Couronne = { monter, BOULE };
  global.GesteVocal = { brancher: brancherVocal, evenement: evenementVocal };
})(window);
