/*
 * Film : rejoue la séquence de la vidéo source (12,45 s, 60 images/s) à partir des pistes mesurées
 * (donnees.js) et dessine l'éditeur sombre simplifié des plans 2 à 4.
 */
(function (global) {
  'use strict';
  const D = global.DONNEES;
  const FPS = D.film.fps, N = D.film.n, DUREE = N / FPS;
  const VUE = { A: [0, 0, 1600, 1080], B: [0, 0, 1600, 1600 / 1.242], C: [0, 0, 1600, 1600 / 1.173], D: [0, 0, 1600, 1600 / 1.366] };
  const DEBUT = { A: 0, B: 197, C: 417, D: 598 };          // index de la première image du plan
  const FIN = { A: 196, B: 416, C: 597, D: 746 };
  const ECHELLE = { A: 1, B: 0.8, C: 0.8, D: 0.85 };
  const REGLAGES = {
    rim: [0.65, 1.4],
    halo: [0.42, 6.5],
    fondu: [1076, 1.06],
  };

  // ---------- pistes ----------
  function image(i) { return D.film.frames[Math.max(0, Math.min(N - 1, i))]; }
  function etatBrut(t) {
    const f = Math.max(0, Math.min(N - 1, t * FPS));
    const i0 = Math.floor(f), i1 = Math.min(N - 1, i0 + 1), a = f - i0;
    const A = image(i0), B = image(i1);
    const pl = A[0];
    const mix = (k) => (B[0] === pl ? A[k] + (B[k] - A[k]) * a : A[k]);
    const v = []; for (let k = 1; k < A.length; k++) v.push(mix(k));
    return { plan: pl, s: v[0], tx: v[1], ty: v[2], pose: v.slice(3, 8), yeux: v.slice(8, 11), coins: v.slice(11, 19), f };
  }

  // ---------- éditeur ----------
  function regionDuPlan(pl, P) {
    if (pl === 'A') return VUE.A.slice();
    const v = VUE[pl];
    let x0 = 1e9, y0 = 1e9, x1 = -1e9, y1 = -1e9;
    for (const i of [DEBUT[pl], Math.round((DEBUT[pl] + FIN[pl]) / 2), FIN[pl]]) {
      const c = image(i).slice(12, 20);
      const coins = [[c[0], c[1]], [c[2], c[3]], [c[4], c[5]], [c[6], c[7]]];
      const H = P.homographie([[v[0], v[1]], [v[2], v[1]], [v[2], v[3]], [v[0], v[3]]], coins);
      const Hi = P.inverse3(H);
      for (const [x, y] of [[-40, -40], [1640, -40], [1640, 1120], [-40, 1120]]) {
        const q = P.appliquer(Hi, x, y);
        x0 = Math.min(x0, q[0]); y0 = Math.min(y0, q[1]); x1 = Math.max(x1, q[0]); y1 = Math.max(y1, q[1]);
      }
    }
    return [Math.floor(x0), Math.floor(y0), Math.ceil(x1), Math.ceil(y1)];
  }

  const POLICE = '"Segoe UI", "Helvetica Neue", Arial, sans-serif';
  function rect(c, x, y, w, h, coul) { c.fillStyle = coul; c.fillRect(x, y, w, h); }
  function texte(c, s, x, y, taille, coul, gras) { c.fillStyle = coul; c.font = `${gras ? 600 : 400} ${taille}px ${POLICE}`; c.textBaseline = 'middle'; c.fillText(s, x, y); }
  function rond(c, x, y, r, coul) { c.fillStyle = coul; c.beginPath(); c.arc(x, y, r, 0, 2 * Math.PI); c.fill(); }
  function barre(c, x, y, w, h, coul) { c.fillStyle = coul; c.beginPath(); c.roundRect(x, y, w, h, h / 2); c.fill(); }
  function losange(c, x, y, r, coul) { c.fillStyle = coul; c.beginPath(); c.moveTo(x - r, y - r * 0.55); c.lineTo(x + r, y - r * 0.55); c.lineTo(x + r, y + r * 0.1); c.lineTo(x, y + r); c.lineTo(x - r, y + r * 0.1); c.closePath(); c.fill(); }

  function dessinerB(c, R, v, t) {
    rect(c, R[0], R[1], R[2] - R[0], -95 - R[1], '#262626');
    c.strokeStyle = '#8d8d8d'; c.lineWidth = 3;
    // barre d'outils : pinceau, éclair, code, aide, lecture (chacun suivi d'un chevron)
    c.lineCap = 'round';
    c.beginPath(); c.moveTo(-196, -134); c.lineTo(-168, -162); c.stroke(); c.beginPath(); c.arc(-198, -132, 6, 0, 2 * Math.PI); c.stroke();
    c.beginPath(); c.arc(-40, -150, 17, 0, 2 * Math.PI); c.stroke();
    c.beginPath(); c.moveTo(-36, -162); c.lineTo(-46, -148); c.lineTo(-36, -150); c.lineTo(-44, -137); c.stroke();
    texte(c, '</>', 72, -152, 30, '#8d8d8d');
    c.beginPath(); c.arc(220, -150, 17, 0, 2 * Math.PI); c.stroke(); texte(c, '?', 213, -150, 24, '#8d8d8d', true);
    for (const x of [-180, -40, 90, 220]) texte(c, '⌄', x + 34, -152, 22, '#777');
    c.lineCap = 'butt';
    c.beginPath(); c.moveTo(290, -168); c.lineTo(318, -150); c.lineTo(290, -132); c.closePath(); c.stroke();
    rect(c, R[0], -95, R[2] - R[0], 85, '#1d1d1d');
    rect(c, -290, -95, 210, 85, '#242424'); rect(c, -268, -60, 16, 16, '#5a5a5a'); texte(c, 'Space 1', -236, -50, 28, '#d6d6d6', true);
    // panneau de gauche : bande claire jusqu'à x = -330, puis fond sombre (niveaux 35 et 22 relevés sur l'original à 251)
    rect(c, R[0], -10, -330 - R[0], 1310, '#232323'); rect(c, -330, -10, 270, 1310, '#161616');
    for (let k = 0; k < 14; k++) barre(c, -560, 40 + k * 72, 200 - (k % 3) * 50, 14, '#2c2c2c');
    rect(c, -470, 1095, 152, 80, '#2e71a6'); rect(c, -470, 660, 14, 40, '#1f8f86');
    // panneau de droite : propriétés écrites (floues à l'image), fond au niveau 35
    rect(c, 2110, -10, R[2] - 2110, 1310, '#232323');
    const props = ['Shape', 'Width  320', 'Height  320', 'Fill', 'Stroke', 'Text', 'Font  Inter', 'Size  24', 'Opacity  100', 'Blend', 'Shadow', 'Radius  0', 'Layout', 'Effects', 'Export', 'Code'];
    props.forEach((p, k) => texte(c, p, 2140, 40 + k * 66, 22, k % 5 === 0 ? '#c8c8c8' : '#8e8e8e', k % 5 === 0));
    rect(c, R[0], 1300, R[2] - R[0], R[3] - 1300, '#191919');
    rect(c, R[0], 1300, R[2] - R[0], 70, '#1e1e1e');
    // bouton bleu, groupe d'icônes et onglet de la timeline : positions ramenées de l'original (image 251)
    rect(c, -322, 1282, 76, 76, '#2e71a6'); c.strokeStyle = '#e8f1fa'; c.lineWidth = 3; c.strokeRect(-296, 1308, 24, 24);
    texte(c, '▣ 1 ⧉', -222, 1334, 30, '#bdbdbd', true); texte(c, '⋯', -95, 1340, 28, '#5e5e5e');
    texte(c, '⊟  ⊞', -29, 1332, 28, '#6e6e6e');
    texte(c, '□ Timeline 1', 140, 1336, 30, '#9a9a9a'); texte(c, '×', 350, 1336, 26, '#6a6a6a');
    c.strokeStyle = '#8a8a8a'; c.lineWidth = 3;
    for (const x of [260, 322, 384, 446, 500]) c.strokeRect(x, 1394, 22, 22);
    c.strokeStyle = '#5a5a5a'; for (const x of [-80, -20, 40]) c.strokeRect(x, 1396, 20, 20);
    rect(c, 550, 1384, 1300, 3, '#2a2a2a'); rect(c, 560, 1382, 660, 6, '#252525');
    rect(c, 555, 1378, 8, 14, '#3a8ad6'); rect(c, 1214, 1378, 8, 14, '#3a8ad6');
    texte(c, '0s', 580, 1420, 22, '#7a7a7a'); texte(c, '2s', 940, 1420, 22, '#7a7a7a'); texte(c, '4s', 1290, 1420, 22, '#7a7a7a'); texte(c, '6s', 1640, 1420, 22, '#7a7a7a');
    for (let x = 600; x < 2400; x += 87.5) rect(c, x, 1440, 2, x % 175 < 1 ? 14 : 8, '#4a4a4a');
    const lignes = [
      [1490, [570, 600, 630, 720, 760, 800, 830, 920, 960, 1000, 1040, 1140, 1330, 1350, 1380, 1470, 1670, 1700, 1790]],
      [1570, [1000, 1040, 1080, 1140, 1320, 1470, 1790]],
      [1650, [1040, 1140, 1320, 1470, 1790]],
      [1730, [1140, 1470, 1790]],
    ];
    for (const [y, xs] of lignes) { barre(c, -380, y - 7, 300, 14, '#2a2a2a'); for (const x of xs) losange(c, x, y, 11, '#bdbdbd'); }
    const xl = D.teteLecture[0] * t + D.teteLecture[1];
    rect(c, xl - 1.5, 1386, 3, R[3] - 1386, '#2d8cf0'); c.fillStyle = '#2d8cf0';
    c.beginPath(); c.moveTo(xl - 10, 1380); c.lineTo(xl + 10, 1380); c.lineTo(xl, 1396); c.closePath(); c.fill();
  }

  function dessinerC(c, R, v, t, f) {
    rect(c, R[0], R[1], R[2] - R[0], -60 - R[1], '#202020');
    rond(c, -280, -100, 9, '#ff5f57'); rond(c, -250, -100, 9, '#febc2e'); rond(c, -220, -100, 9, '#28c840');
    c.fillStyle = '#2a2a2a'; c.beginPath(); c.roundRect(-160, -124, 360, 48, 8); c.fill(); barre(c, -120, -106, 150, 12, '#4a4a4a');
    texte(c, '⧉', -200, -100, 22, '#777');
    c.fillStyle = '#1b1b1b'; c.strokeStyle = '#262626'; c.lineWidth = 2;
    c.beginPath(); c.roundRect(1660, 180, 540, 530, 6); c.fill(); c.stroke();   // centre relevé à x = 1930
    for (const [x, y] of [[1930, 196], [1676, 445], [1930, 445], [1930, 694]]) rond(c, x, y, 3, '#333333');   // repères du pavé, sans croix
    barre(c, 1895, 730, 70, 12, '#3a3a3a');
    // point de commande : position mesurée sur l'original
    const cles = Object.keys(D.manette).map(Number).sort((a, b) => a - b);
    const i = f + 1; let p = D.manette[cles[0]];
    for (let k = 0; k < cles.length - 1; k++) if (i >= cles[k] && i <= cles[k + 1]) {
      const a = (i - cles[k]) / (cles[k + 1] - cles[k]), A = D.manette[cles[k]], B = D.manette[cles[k + 1]];
      p = [A[0] + (B[0] - A[0]) * a, A[1] + (B[1] - A[1]) * a];
    }
    if (i > cles[cles.length - 1]) p = D.manette[cles[cles.length - 1]];
    // ligne de guidage rouge pendant le glissement horizontal (images 487 à 499)
    if (t >= 8.09 && t <= 8.31) {
      c.strokeStyle = 'rgba(205,55,85,0.45)'; c.lineWidth = 4; c.beginPath(); c.moveTo(1662, p[1]); c.lineTo(2198, p[1]); c.stroke();
      rond(c, 1672, p[1], 5, '#c8374f'); rond(c, 1930, p[1], 5, '#c8374f');
    }
    // point : rayon et bleu mesurés sur l'original (aire x1,25)
    const g = c.createRadialGradient(p[0] - 4, p[1] - 4, 1, p[0], p[1], 25);
    g.addColorStop(0, '#ffffff'); g.addColorStop(0.35, '#d3e6f4'); g.addColorStop(0.7, 'rgba(95,150,185,0.7)'); g.addColorStop(1, 'rgba(50,80,105,0)');
    c.fillStyle = g; c.beginPath(); c.arc(p[0], p[1], 25, 0, 2 * Math.PI); c.fill();
    // pointeur posé sur le point, en bas à droite : flèche noire cerclée de blanc
    const k = 0.6, px = p[0] + 4, py = p[1] + 5;
    c.fillStyle = '#111'; c.strokeStyle = '#f2f2f2'; c.lineWidth = 2.5; c.lineJoin = 'round';
    c.beginPath(); c.moveTo(px, py); c.lineTo(px, py + 34 * k); c.lineTo(px + 9 * k, py + 26 * k); c.lineTo(px + 16 * k, py + 40 * k); c.lineTo(px + 21 * k, py + 37 * k); c.lineTo(px + 14 * k, py + 24 * k); c.lineTo(px + 25 * k, py + 24 * k); c.closePath(); c.fill(); c.stroke();
  }

  function dessinerD(c, R, v, t, e) {
    // bandeau du haut : trois niveaux relevés sur l'original à 641 (31, 43 puis 26)
    rect(c, R[0], R[1], R[2] - R[0], -130 - R[1], '#1f1f1f');
    rect(c, R[0], -130, R[2] - R[0], 70, '#2b2b2b');
    for (let k = 0; k < 7; k++) rect(c, -300 + k * 75, -112, 26, 26, '#3a3a3a');
    rect(c, R[0], -60, R[2] - R[0], 55, '#1a1a1a');
    c.strokeStyle = '#2fb38e'; c.lineWidth = 3; c.beginPath(); c.arc(1277, -84, 12, 0, 2 * Math.PI); c.stroke();
    texte(c, '317.5%', 1380, -40, 24, '#9a9a9a'); texte(c, '–  □  ⤢', 1480, -40, 24, '#7a7a7a');
    rect(c, R[0], -5, -15 - R[0], R[3] + 5, '#1e1e1e');
    for (let k = 0; k < 14; k++) barre(c, -420, 30 + k * 70, 220 - (k % 3) * 50, 13, '#2c2c2c');
    rect(c, -210, 410, 190, 48, '#2f6f9f'); texte(c, '◆ tete', -195, 435, 22, '#8fe0c4');   // ligne sélectionnée : 40 px à l'écran
    rect(c, R[0], 1175, 1610 - R[0], R[3] - 1175, '#1e1e1e');
    texte(c, '▣ Console', 30, 1210, 24, '#9a9a9a'); texte(c, '⊗ Problems', 190, 1210, 24, '#9a9a9a'); texte(c, '⑂ Changes', 360, 1210, 24, '#9a9a9a');
    rect(c, 1610, -5, R[2] - 1610, R[3] + 5, '#2a2a2a');
    // valeurs, champ actif, survol et pointeur relevés image par image sur l'original
    const lEye = t >= 11.3 ? 55 : Math.round(e.yeux[0] * 100);
    const rEye = t >= 11.3 ? (t < 11.545 ? 63 : t < 11.56 ? 65 : t < 11.575 ? 71 : 78) : Math.round(e.yeux[1] * 100);
    const val = ['255', '32', '1500', '0', String(lEye), String(rEye), '0', '75', '50'];
    const nom = ['size', 'segments', 'perspective', 'shading', 'lEyeBlink', 'rEyeBlink', 'smileEyes', 'glow', 'glowWidth'];
    const actif = t < 10.30 ? 4 : (t >= 10.80 && t < 11.90 ? 5 : -1);
    const survol = t >= 10.48 && t < 10.80 ? 5 : (t >= 12.12 && t < 12.20 ? 5 : (t >= 12.30 ? 4 : -1));
    const fleches = (t >= 12.12 && t < 12.20) || t >= 12.30;
    for (let k = 0; k < 9; k++) {
      const y = 20 + 124 * k;
      // marges relevées sur l'original à 701 : libellé à 17 px du bord du champ, valeurs plus petites et moins blanches
      texte(c, nom[k], 1632, y, 20, '#858585');
      if (k === actif || k === survol) { c.fillStyle = '#1b1b1b'; c.fillRect(1620, y + 29, R[2] - 1620, 50); }
      if (k === actif) { c.strokeStyle = '#3d6fa6'; c.lineWidth = 3; c.strokeRect(1620, y + 29, R[2] - 1620, 50); }
      texte(c, val[k], 1630, y + 54, 22, '#d2d2d2', true);
      if (k === survol && fleches) {
        c.font = `600 22px ${POLICE}`; const x = 1630 + c.measureText(val[k]).width + 26;
        c.beginPath();   // chevrons évidés : trait clair large, trait sombre fin par-dessus
        c.moveTo(x - 6, y + 48); c.lineTo(x, y + 42); c.lineTo(x + 6, y + 48); c.moveTo(x - 6, y + 60); c.lineTo(x, y + 66); c.lineTo(x + 6, y + 60);
        c.strokeStyle = '#bdbdbd'; c.lineWidth = 5; c.stroke(); c.strokeStyle = '#1b1b1b'; c.lineWidth = 1.6; c.stroke();
      }
      rect(c, 1620, y + 100, R[2] - 1620, 2, '#323232');
    }
    // pointeur : barre de texte jusqu'à 11,3 s, flèche ensuite ; masqué quand les flèches de réglage le remplacent
    const cles = [[9.95, 1694, 558], [10.05, 1694, 558], [10.25, 1685, 461], [10.383, 1680, 487], [10.517, 1666, 691], [10.65, 1663, 702], [10.75, 1661, 692],
      [10.817, 1665, 565], [10.917, 1662, 548], [11.05, 1672, 644], [11.25, 1665, 608], [11.417, 1666, 604], [11.55, 1660, 597], [11.817, 1660, 574],
      [11.967, 1664, 584], [12.217, 1682, 672], [12.267, 1685, 611], [12.367, 1679, 572], [12.5, 1679, 572]];
    if (fleches || (t > 12.0 && t < 12.12)) return;
    let px = cles[0][1], py = cles[0][2];
    for (let k = 0; k < cles.length - 1; k++) if (t >= cles[k][0] && t <= cles[k + 1][0]) {
      const a = (t - cles[k][0]) / (cles[k + 1][0] - cles[k][0]); px = cles[k][1] + (cles[k + 1][1] - cles[k][1]) * a; py = cles[k][2] + (cles[k + 1][2] - cles[k][2]) * a;
    }
    c.fillStyle = '#111'; c.strokeStyle = '#f2f2f2'; c.lineWidth = 2;
    if (t < 11.33) {
      c.lineWidth = 3; c.strokeStyle = '#e8e8e8'; c.beginPath();
      c.moveTo(px - 7, py - 16); c.lineTo(px + 7, py - 16); c.moveTo(px, py - 16); c.lineTo(px, py + 16); c.moveTo(px - 7, py + 16); c.lineTo(px + 7, py + 16); c.stroke();
    } else {
      const k = 0.72; px -= 3; py -= 15;   // relevés pris au milieu de la flèche : on ramène la pointe (flèche noire cerclée de blanc)
      c.lineWidth = 2.5; c.lineJoin = 'round'; c.beginPath(); c.moveTo(px, py); c.lineTo(px, py + 34 * k); c.lineTo(px + 9 * k, py + 26 * k); c.lineTo(px + 16 * k, py + 40 * k); c.lineTo(px + 21 * k, py + 37 * k); c.lineTo(px + 14 * k, py + 24 * k); c.lineTo(px + 25 * k, py + 24 * k); c.closePath(); c.fill(); c.stroke();
    }
  }

  // apparition : opacité relevée sur le cou de l'original (déficit moyen rapporté à sa valeur finale)
  const OPACITE = [[0, 0.09], [0.05, 0.25], [0.083, 0.29], [0.117, 0.5], [0.15, 0.54], [0.167, 0.6], [0.2, 0.71], [0.233, 0.76], [0.267, 0.83], [0.3, 0.86], [0.333, 0.92], [0.367, 0.93], [0.433, 0.97], [0.5, 0.98], [0.6, 1]];
  function interp(T, t) {
    if (t <= T[0][0]) return T[0][1];
    for (let k = 0; k < T.length - 1; k++) if (t <= T[k + 1][0]) return T[k][1] + (T[k + 1][1] - T[k][1]) * (t - T[k][0]) / (T[k + 1][0] - T[k][0]);
    return T[T.length - 1][1];
  }

  // ---------- état complet à l'instant t ----------
  function creerFilm(P) {
    const regions = {}; for (const pl of ['A', 'B', 'C', 'D']) regions[pl] = regionDuPlan(pl, P);
    let canvasUI = null, ctxUI = null, planUI = null;
    function ui(pl, t, e) {
      if (pl === 'A') return null;
      const R = regions[pl], s = ECHELLE[pl];
      const w = Math.round((R[2] - R[0]) * s), h = Math.round((R[3] - R[1]) * s);
      if (!canvasUI || canvasUI.width !== w || canvasUI.height !== h) { canvasUI = document.createElement('canvas'); canvasUI.width = w; canvasUI.height = h; ctxUI = canvasUI.getContext('2d'); }
      const c = ctxUI; c.setTransform(1, 0, 0, 1, 0, 0); c.clearRect(0, 0, w, h);
      c.setTransform(s, 0, 0, s, -R[0] * s, -R[1] * s);
      rect(c, R[0], R[1], R[2] - R[0], R[3] - R[1], '#161616');
      const v = VUE[pl]; c.clearRect(v[0], v[1], v[2] - v[0], v[3] - v[1]);
      if (pl === 'B') dessinerB(c, R, v, t);
      if (pl === 'C') dessinerC(c, R, v, t, Math.round(e.f));
      if (pl === 'D') dessinerD(c, R, v, t, e);
      planUI = pl;
      return canvasUI;
    }
    function flou(pl, t) {
      if (pl === 'A') {
        const base = t < 0.45 ? 36 * Math.pow(1 - t / 0.45, 2.2) : 0;
        return [base, 0, 800, 540, 40];
      }
      // profondeur de champ ajustée sur les largeurs de bord de l'original : r = K |w - wNet| / w
      if (pl === 'B') return [0.5, 70.6, -610, -1500, 40];
      if (pl === 'C') return [0.3, 69.4, 938, 188, 40];
      const a = Math.min(1, Math.max(0, (t - 11.33) / 0.29));       // bascule du point net, de la tête vers le bas
      const ad = a * a * (3 - 2 * a);
      return [0, 71.8 + ad * 19.9, 772 - ad * 417, 723 + ad * 2509, 40];
    }
    function etat(t) {
      const e = etatBrut(t), pl = e.plan;
      const c = e.coins;
      const opacite = pl === 'A' ? interp(OPACITE, t) : 1;
      return {
        plan: pl,
        region: regions[pl], echelle: ECHELLE[pl], vue: VUE[pl],
        contenu: [e.s, e.tx, e.ty], pose: e.pose, yeux: e.yeux,
        halo: REGLAGES.halo, rim: REGLAGES.rim, fondu: REGLAGES.fondu,
        opacite, repere: pl === 'D' ? [800.5, 354, 8, 1] : [0, 0, 0, 0],
        ui: ui(pl, t, e), uiNeuve: true,
        coins: pl === 'A' ? null : [[c[0], c[1]], [c[2], c[3]], [c[4], c[5]], [c[6], c[7]]],
        flou: flou(pl, t), fond: pl === 'A' ? [1, 1, 1] : [0.086, 0.086, 0.086],
      };
    }
    return { etat, DUREE, FPS, N, REGLAGES };
  }
  global.Film = { creerFilm, DUREE, FPS, N, REGLAGES };
})(window);
