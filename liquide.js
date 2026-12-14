// Williams : l'effet liquide, partagé par toute l'interface (barre de navigation, groupes de choix, boutons, panneaux).
// Repris d'un autre projet (styles-*.css : .ll-glisse__fond, .ll-glisse__copie, ll-glisse-rebond) : une pastille qui
// GLISSE d'un choix à l'autre en 420 ms sur une courbe à rebond (elle dépasse sa cible puis revient), une copie
// blanche des boutons qui glisse en sens inverse dans la pastille, et une matière qui se tasse puis gonfle.
(function (global) {
  'use strict';
  const reduit = matchMedia('(prefers-reduced-motion: reduce)');
  const COURBE = 'cubic-bezier(.34,1.56,.64,1)';
  const LINEAIRE = !!global.CSS?.supports?.('transition-timing-function', 'linear(0, 1)');
  // la courbe échantillonnée : sa part au-delà de 1 (le dépassement) peut ainsi être réduite d'un facteur k, pour ne
  // jamais cogner le bord du conteneur (ni de l'écran) au bout d'une longue course
  const b = (p1, p2, t) => 3 * p1 * (1 - t) ** 2 * t + 3 * p2 * (1 - t) * t * t + t ** 3;
  const ECHANTILLONS = (() => {
    return Array.from({ length: 41 }, (_, i) => {
      let lo = 0, hi = 1, t = 0.5;
      for (let j = 0; j < 30; j++) { t = (lo + hi) / 2; if (b(0.34, 0.64, t) < i / 40) lo = t; else hi = t; }
      return b(1.56, 1, t);
    });
  })();
  const SOMMET = Math.max(...ECHANTILLONS) - 1;   // dépassement maximal, en part de la course (environ 0,098)
  const courbeBornee = (k) => (k >= 1 || !LINEAIRE ? COURBE : `linear(${ECHANTILLONS.map((y) => (y > 1 ? 1 + (y - 1) * k : y).toFixed(4)).join(', ')})`);
  // les mêmes courbes en fonctions (u de 0 à 1 vers l'avancement) : un morphing en FLIP les échantillonne en images clés
  const liquide = (k) => (u) => { const i = Math.min(39, Math.floor(u * 40)), y = ECHANTILLONS[i] + (ECHANTILLONS[i + 1] - ECHANTILLONS[i]) * (u * 40 - i);
    return y > 1 ? 1 + (y - 1) * Math.min(1, k) : y; };
  const bezier = (x1, y1, x2, y2) => (u) => { let lo = 0, hi = 1, t = u;
    for (let j = 0; j < 24; j++) { t = (lo + hi) / 2; if (b(x1, x2, t) < u) lo = t; else hi = t; }
    return b(y1, y2, t); };
  // part du dépassement permise pour une course `course` qui dispose de `libre` px au-delà de sa cible
  const borne = (course, libre) => (Math.abs(course) < 1 ? 1 : Math.min(1, Math.max(0, (libre - 2) / (SOMMET * Math.abs(course)))));
  const px = (v) => v.toFixed(1) + 'px';
  // boîte de REPOS d'un bouton : sa boîte rendue, moins la translation qu'il porte (l'entrée échelonnée de la barre le
  // décale de 10 à 14 px). Mesurée pendant cette entrée, la copie blanche gardait sinon le décalage pour de bon.
  const boite = (b) => {
    const r = b.getBoundingClientRect(), t = new DOMMatrix(getComputedStyle(b).transform);
    return { left: r.left - t.e, top: r.top - t.f, right: r.right - t.e, bottom: r.bottom - t.f, width: r.width, height: r.height };
  };

  // ---------- pastille glissante d'un groupe de choix exclusifs ----------
  // La pastille passe AU-DESSUS des boutons (pointer-events: none) et porte leur copie blanche : chaque libellé est
  // blanc exactement là où elle passe, foncé ailleurs. Le bouton actif n'a donc plus de fond à lui (index.html).
  // Elle GLISSE seulement quand le choix change (cle) ; une simple géométrie (taille d'écran, compteur, groupe qui
  // apparaît) la pose d'un coup. Seul transform s'anime : la boîte garde la taille du bouton visé.
  function glisseur(groupe, { prefixe = 'liquide', boutons = () => [...groupe.children].filter((b) => b.tagName === 'BUTTON'),
    actif = (liste) => liste.find((b) => b.getAttribute('aria-pressed') === 'true' || b.getAttribute('aria-selected') === 'true'),
    cle = null, visible = () => true, forme = (b) => getComputedStyle(b).borderRadius, cadre = () => groupe } = {}) {
    const indicateur = document.createElement('div'); indicateur.className = prefixe + '-indicateur'; indicateur.setAttribute('aria-hidden', 'true');
    const matiere = document.createElement('span'); matiere.className = prefixe + '-matiere';
    const copie = document.createElement('div'); copie.className = prefixe + '-copie'; copie.inert = true;
    matiere.appendChild(copie); indicateur.appendChild(matiere); groupe.prepend(indicateur);
    if (prefixe === 'liquide') groupe.classList.add('liquide-groupe');
    let sources = [], copies = [], pose = false, cibleVue = '', cleVue = null;
    // une copie par bouton, refaite seulement quand le bouton change (libellé, compteur) ; sans data-*, aria-*, id ni
    // rôle, elle échappe aux sélecteurs et aux écouteurs des vrais boutons
    function recopier(liste) {
      liste.forEach((b, i) => {
        if (sources[i] === b && copies[i]?.dataset.sig === b.innerHTML) return;
        const c = b.cloneNode(true);
        for (const a of [...c.attributes]) if (/^(data-|aria-|id$|role$|name$|tabindex$)/.test(a.name)) c.removeAttribute(a.name);
        c.dataset.sig = b.innerHTML;
        if (copies[i]) copies[i].replaceWith(c); else copie.appendChild(c);
        copies[i] = c; sources[i] = b;
      });
      copies.splice(liste.length).forEach((c) => c.remove()); sources.length = liste.length;
    }
    function placer() {
      const liste = boutons(), a = actif(liste);
      if (!a || !visible() || !a.getClientRects().length) { indicateur.style.opacity = '0'; pose = false; return; }
      recopier(liste);
      // repère du contenu du groupe : un groupe qui défile de côté (vues du Poste au téléphone) emporte sa pastille.
      // Mesures ramenées à l'échelle du groupe : pendant le morphing (3.0.11, transform du panneau) les boîtes rendues
      // sont réduites, et la pastille posée à ce moment gardait pour de bon la taille et la place de l'animation.
      const rr = groupe.getBoundingClientRect(), sx = groupe.offsetWidth ? rr.width / groupe.offsetWidth : 1, sy = groupe.offsetHeight ? rr.height / groupe.offsetHeight : 1;
      const loc = (r) => ({ left: (r.left - rr.left) / sx - groupe.clientLeft + groupe.scrollLeft, top: (r.top - rr.top) / sy - groupe.clientTop + groupe.scrollTop, width: r.width / sx, height: r.height / sy });
      const br = boite(a), la = loc(br), x = la.left, y = la.top;
      indicateur.style.width = px(la.width); indicateur.style.height = px(la.height); indicateur.style.opacity = '1';
      if (forme) matiere.style.borderRadius = forme(a);
      // la copie suit la géométrie des vrais boutons même quand la cible ne bouge pas (le groupe peut s'élargir dessous)
      liste.forEach((b, i) => { const r = loc(boite(b)); Object.assign(copies[i].style, { left: px(r.left), top: px(r.top), width: px(r.width), height: px(r.height) }); });
      const c = cle ? cle() : liste.indexOf(a), cible = `translate(${x.toFixed(1)}px, ${y.toFixed(1)}px)`;
      if (pose && c === cleVue && cible === cibleVue) return;
      const glisse = pose && c !== cleVue && !reduit.matches;
      cibleVue = cible; cleVue = c;
      // position et échelle visibles à cet instant, animation en cours comprise : un second toucher repart d'où elles sont
      const depart = new DOMMatrix(getComputedStyle(indicateur).transform), echelle = getComputedStyle(matiere).transform;
      [indicateur, matiere, copie].forEach((el) => el.getAnimations().forEach((an) => an.cancel()));
      const envers = `translate(${(-x).toFixed(1)}px, ${(-y).toFixed(1)}px)`;
      indicateur.style.transform = cible; copie.style.transform = envers;
      pose = true;
      if (!glisse) return;
      // dépassement borné, axe par axe, par la place libre au-delà de la cible dans le sens du mouvement : jusqu'au bord
      // du CADRE (l'élément visible qui contient le groupe : la barre de verre, le bloc d'un panneau) ou jusqu'au premier
      // voisin sur ce chemin (titre au-dessus, champ de recherche à côté, tuiles en dessous), moins le gonflement de la
      // matière (1,05 au plus fort). Borné au bord du groupe lui-même, il tombait à zéro dès que le bouton visé touchait
      // ce bord (grille de deux colonnes, premier et dernier type de média) : la pastille arrivait en 150 ms, sans rebond.
      const c0 = cadre(), cr = c0.getBoundingClientRect(), cl = cr.left + c0.clientLeft, ct = cr.top + c0.clientTop;
      const voisins = [];
      for (let n = groupe; n !== c0 && n.parentElement; n = n.parentElement)
        for (const v of n.parentElement.children) { const r = v.getBoundingClientRect(); if (v !== n && (r.width || r.height)) voisins.push(r); }
      const enFace = (r, axe) => (axe === 'x' ? r.top < br.bottom && r.bottom > br.top : r.left < br.right && r.right > br.left);
      const fin = (axe, sens) => voisins.filter((r) => enFace(r, axe) && (axe === 'x' ? (sens > 0 ? r.left >= br.right - 0.5 : r.right <= br.left + 0.5)
        : (sens > 0 ? r.top >= br.bottom - 0.5 : r.bottom <= br.top + 0.5))).reduce((m, r) => (axe === 'x' ? (sens > 0 ? Math.min(m, r.left) : Math.max(m, r.right))
        : (sens > 0 ? Math.min(m, r.top) : Math.max(m, r.bottom))), axe === 'x' ? (sens > 0 ? cl + c0.clientWidth : cl) : (sens > 0 ? ct + c0.clientHeight : ct));
      const gx = Math.max(2, br.width * 0.026 + 0.5), gy = Math.max(2, br.height * 0.026 + 0.5);
      const dx = x - depart.e, dy = y - depart.f;
      const k = Math.min(borne(dx, (dx > 0 ? fin('x', 1) - br.right : br.left - fin('x', -1)) + 2 - gx),
        borne(dy, (dy > 0 ? fin('y', 1) - br.bottom : br.top - fin('y', -1)) + 2 - gy));
      const temps = { duration: 420, easing: courbeBornee(k) };
      indicateur.animate([{ transform: `translate(${depart.e}px, ${depart.f}px)` }, { transform: cible }], temps);
      copie.animate([{ transform: `translate(${-depart.e}px, ${-depart.f}px)` }, { transform: envers }], temps);
      // la courbe de la matière s'applique à CHAQUE palier, comme dans une animation CSS ; posée une seule fois sur
      // toute la durée, elle ramassait tassement et gonflement dans les 100 premières millisecondes
      matiere.animate([{ transform: echelle === 'none' ? 'scale(1)' : echelle, easing: COURBE }, { transform: 'scale(.94)', offset: 0.40, easing: COURBE },
        { transform: 'scale(1.04)', offset: 0.75, easing: COURBE }, { transform: 'scale(1)' }], { duration: 420 });
    }
    recopier(boutons());   // dès le montage : l'entrée échelonnée de la barre règle aussi les copies
    // le groupe apparaît (panneau ouvert, vue changée) ou change de taille : la pastille s'y repose, sans glisser
    new ResizeObserver(() => placer()).observe(groupe);
    return { placer, copies: () => copies, indicateur, matiere, copie };
  }

  // ---------- appui : chaque bouton se tasse sous le doigt et rebondit au relâcher ----------
  // Sur la propriété `scale`, distincte de transform : elle se compose avec les transforms déjà posés (entrée de la
  // barre, panneaux) sans les écraser. Amplitude en pixels, pas en part : un grand bouton se tasse de 6 px au plus.
  // Les boutons d'un groupe à pastille et les onglets de la barre en sont exclus : leur pastille rebondit déjà. Les
  // micros aussi : tenus, ils grossissent (transform: scale(1.1)) pendant l'enregistrement, et l'appui l'écrasait.
  const PRESSABLE = 'button, [role="button"], a[href], summary';
  const EXCLUS = '#boule, #rail *, .liquide-groupe > *, .dock-micro, .conv-micro, [inert] *, :disabled, [aria-disabled="true"]';
  const presses = new Map();   // un appui par doigt : avec deux doigts, le premier bouton restait tassé
  let relache = null;          // dernier bouton relâché, pour le retrouver s'il est redessiné par son propre clic
  const amplitude = (el) => { const r = el.getBoundingClientRect(); return Math.min(0.06, 6 / Math.max(r.width, r.height, 1)); };
  function enfoncer(el) {
    const a = amplitude(el);
    el.__liquide?.cancel();
    el.__liquide = el.animate([{ scale: getComputedStyle(el).scale === 'none' ? '1' : getComputedStyle(el).scale }, { scale: String(1 - a) }],
      { duration: 140, easing: 'cubic-bezier(.22,1,.36,1)', fill: 'forwards' });
  }
  function rebondir(el) {
    const a = amplitude(el), de = getComputedStyle(el).scale;
    el.__liquide?.cancel();
    el.__liquide = el.animate([{ scale: de === 'none' ? String(1 - a) : de, easing: COURBE }, { scale: String(1 + a * 2 / 3), offset: 0.5, easing: COURBE }, { scale: '1' }],
      { duration: 380 });
  }
  // défilement commencé sur un bouton (pointercancel) : il revient à 1 sans rebondir, rien n'a été touché
  function relever(el) {
    const de = getComputedStyle(el).scale;
    el.__liquide?.cancel();
    el.__liquide = el.animate([{ scale: de === 'none' ? '1' : de }, { scale: '1' }], { duration: 180, easing: 'cubic-bezier(.22,1,.36,1)' });
  }
  // signature d'un bouton par ses attributs data-* : une tuile redessinée par son clic (innerHTML) se retrouve ainsi
  const signature = (el) => {
    const d = [...el.attributes].filter((a) => a.name.startsWith('data-'));
    return d.length ? el.tagName.toLowerCase() + d.map((a) => `[${a.name}="${CSS.escape(a.value)}"]`).join('') : null;
  };
  const cibleAppui = (t) => { const el = t?.closest?.(PRESSABLE); return el && !el.matches(EXCLUS) ? el : null; };
  document.addEventListener('pointerdown', (e) => {
    if (reduit.matches || e.button > 0) return;
    const el = cibleAppui(e.target); if (!el) return;
    presses.set(e.pointerId, el); enfoncer(el);
  }, { passive: true, capture: true });
  document.addEventListener('pointerup', (e) => {
    const el = presses.get(e.pointerId); if (!el) return;
    presses.delete(e.pointerId); rebondir(el); relache = { el, sig: signature(el) };
  }, { passive: true, capture: true });
  document.addEventListener('pointercancel', (e) => { const el = presses.get(e.pointerId); if (el) { presses.delete(e.pointerId); relever(el); } }, { passive: true, capture: true });
  // au clavier (Entrée, Espace), le clic arrive sans pointeur : le bouton rebondit d'un coup
  document.addEventListener('click', (e) => { if (e.detail === 0 && !reduit.matches) { const el = cibleAppui(e.target); if (el) rebondir(el); } }, { capture: true });
  // après le clic : si son propre écouteur a redessiné le bouton, sa remplaçante rebondit à sa place
  document.addEventListener('click', () => {
    const r = relache; relache = null;
    if (!r || r.el.isConnected || !r.sig) return;
    setTimeout(() => { const n = document.querySelector(r.sig); if (n && !n.matches(EXCLUS)) rebondir(n); }, 0);
  });

  // 3.0.11 : une rangée qui défile de côté efface le bord derrière lequel il reste des choix (classe .bords, index.html)
  function bords(el) {
    const maj = () => {
      el.style.setProperty('--g', el.scrollLeft > 1 ? '28px' : '0px');
      el.style.setProperty('--d', el.scrollLeft + el.clientWidth < el.scrollWidth - 1 ? '28px' : '0px');
    };
    el.classList.add('bords'); el.addEventListener('scroll', maj, { passive: true }); new ResizeObserver(maj).observe(el);
  }

  global.Liquide = { COURBE, SOMMET, courbeBornee, borne, liquide, bezier, glisseur, rebondir, bords };
})(window);
