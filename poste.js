// Poste (3.0.10) : le pilotage du PC dans l'application, branché sur la passerelle comme Faucon 2.4.1 l'était
// (OngletPc, VuePc, Panneaux), et posé dans le verre de Williams. Cinq vues : Relevé, Traitements, Nettoyage,
// Statistiques, Réglages du PC. Rien n'y est simulé : la démonstration garde la maquette de couronne.js.
// Toute action qui arrête, ferme, supprime ou coupe se confirme sur place (second appui), comme ailleurs dans Williams.
(function (global) {
  'use strict';
  const NB = ' ', F = ' ';
  const GO = 1024 ** 3, MO = 1024 ** 2;
  const ok = (x) => typeof x === 'number' && Number.isFinite(x);
  const num = (o, k) => { const v = o == null ? undefined : o[k]; return typeof v === 'number' && Number.isFinite(v) ? v : NaN; };
  const obj = (o, k) => (o && typeof o[k] === 'object' && o[k] && !Array.isArray(o[k]) ? o[k] : {});
  const liste = (o, k) => (o && Array.isArray(o[k]) ? o[k].filter((x) => x && typeof x === 'object') : []);
  const txt = (o, k) => (o && typeof o[k] === 'string' ? o[k].trim() : '');
  // nombres, tailles et durées à la française, comme PcTexte : virgule, milliers et unités en espace insécable
  function nombre(x, dec = 0) {
    if (!ok(x)) return '';
    const s = Math.abs(x).toFixed(dec), [e, d] = s.split('.');
    return (x < 0 && Number(s) !== 0 ? '−' : '') + e.replace(/\B(?=(\d{3})+(?!\d))/g, NB) + (d ? ',' + d : '');
  }
  const go = (o) => (ok(o) ? nombre(o / GO, 1) + NB + 'Go' : '');
  const goMo = (mo) => (ok(mo) ? nombre(mo / 1024, 1) + NB + 'Go' : '');
  const taille = (o) => (!ok(o) ? '' : o >= GO ? go(o) : o >= MO ? nombre(o / MO) + NB + 'Mo' : nombre(o / 1024) + NB + 'Ko');
  const pct = (v, dec = 0) => (ok(v) ? nombre(v, dec) + NB + '%' : '');
  const deux = (v) => String(v).padStart(2, '0');
  function duree(sec) {
    if (!ok(sec)) return '';
    const m = Math.round(Math.max(0, sec) / 60);
    if (m < 60) return m + NB + 'min';
    const h = Math.floor(m / 60), r = m % 60;
    if (h >= 24) return Math.floor(h / 24) + NB + 'j' + (h % 24 ? NB + (h % 24) + NB + 'h' : '');
    return r ? h + NB + 'h' + NB + deux(r) : h + NB + 'h';
  }
  const JOURS = ['dimanche', 'lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi'];
  const JOURS_COURTS = ['dim.', 'lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.'];
  const MOIS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
  const MOIS_COURTS = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];
  const plausible = (ts) => ok(ts) && Math.abs(ts) < 1e11;
  const heure = (ts) => { if (!plausible(ts)) return ''; const d = new Date(ts * 1000); return deux(d.getHours()) + ':' + deux(d.getMinutes()); };
  const jourLong = (ts) => { if (!plausible(ts)) return ''; const d = new Date(ts * 1000), j = d.getDate(); return `${JOURS[d.getDay()]} ${j === 1 ? '1er' : j} ${MOIS[d.getMonth()]}`; };
  const jourCourt = (ts) => { if (!plausible(ts)) return ''; const d = new Date(ts * 1000); return `${JOURS_COURTS[d.getDay()]} ${d.getDate()}`; };
  const aHeure = (ts) => (plausible(ts) ? ' à ' + heure(ts) : '');
  const maintenantS = () => Date.now() / 1000;
  const aujourdhui = (ts) => jourLong(ts) === jourLong(maintenantS());
  const pluriel = (n, mot) => `${nombre(n)} ${mot}${n > 1 ? 's' : ''}`;
  const joindre = (sep, ...m) => m.filter(Boolean).join(sep);
  const niveauRam = (v) => (v >= 90 ? 'critique' : v >= 85 ? 'attention' : '');
  function depuis(ms) {
    const s = Math.max(0, (Date.now() - ms) / 1000);
    if (s < 60) return 'à l’instant';
    if (s < 3600) return `il y a ${Math.round(s / 60)}${NB}min`;
    if (s < 86400) return `il y a ${Math.floor(s / 3600)}${NB}h`;
    return `il y a ${Math.floor(s / 86400)}${NB}j`;
  }
  const dateIso = (d) => `${d.getFullYear()}-${deux(d.getMonth() + 1)}-${deux(d.getDate())}`;
  const minuit = (iso) => { const [a, m, j] = iso.split('-').map(Number); return new Date(a, m - 1, j).getTime() / 1000; };
  // une clé de groupe ou d'application dans une adresse, comme URLEncoder de la 2.4.1 (le pont n'accepte que ces signes)
  const encoder = (s) => encodeURIComponent(s).replace(/[!'()*]/g, (c) => '%' + c.charCodeAt(0).toString(16).toUpperCase());
  const MOT_NIVEAU = { critique: 'Critique', attention: 'Attention', ok: 'Bien' };
  const LIBELLES_ETAT_FILE = { attente: 'En attente', en_cours: 'En cours', termine: 'Terminé', echec: 'Échec', annule: 'Annulé' };
  const FICHIERS_SYSTEME = { 'pagefile.sys': 'Fichier d’échange', 'hiberfil.sys': 'Fichier d’hibernation', 'swapfile.sys': 'Fichier d’échange des applis' };
  const ETATS_DISQUE = { healthy: 'sain', sain: 'sain', warning: 'avertissement', unhealthy: 'défaillant', unknown: 'état inconnu' };
  const CATEGORIES = [
    ['regen', 'Dossiers de projets régénérables', 'node_modules, .next, target : ils se recréent avec npm install ou cargo build. Cochez ceux des projets inactifs.'],
    ['big', 'Gros fichiers anciens', '500 Mo et plus, pas modifiés depuis 3 mois. Vérifiez avant de supprimer (archives, vidéos, sauvegardes).'],
    ['dupes', 'Doublons', 'Fichiers identiques au contenu près. Faucon PC garde le plus ancien et propose les copies.'],
    ['installers', 'Installateurs déjà téléchargés', 'Fichiers .exe, .msi, .iso de plus d’un mois dans Téléchargements.']];
  const DUREES = [[3600, '1 h'], [6 * 3600, '6 h'], [86400, '24 h'], [7 * 86400, '7 jours'], [30 * 86400, '30 jours']];
  const VUES = [['releve', 'Relevé'], ['traitements', 'Traitements'], ['nettoyage', 'Nettoyage'], ['stats', 'Statistiques'], ['reglages', 'Réglages du PC']];
  const POLLS = { traitements: 3000, nettoyage: 2500, stats: 60000, reglages: 30000 };

  function monter(racine, outils) {
    const { SOURCE, notifier } = outils;
    const e = outils.echapper;
    let vue = 'releve', ouvert = false, minuterie = 0, tic = 0, retarde = 0;
    // ce que l'on garde d'un dessin à l'autre : sections dépliées, détail des groupes, arrêt à forcer
    const deplies = new Set();
    const detailGroupe = new Map();
    let forcer = null, suspension = null, ajoutPermis = false;
    const surcharge = new Map();   // réglage changé d'ici, en attendant le relevé qui le confirme
    const file = { donnees: null, journaux: new Map(), signature: '' };
    const net = { donnees: null, choix: new Map(), ouverts: new Set(['regen', 'big']), signature: '' };
    const st = { jour: dateIso(new Date()), modeJour: true, duree: 2, donnees: null, forme: null, calendrier: null, bilan: null,
      appli: null, comparee: '', histA: null, histB: null, demande: 0, erreur: '', lu: 0, de: 0, a: 0 };

    racine.innerHTML = `<div class="poste">
      <div class="poste-vues" role="group" aria-label="Vues du poste">${VUES.map(([c, n]) =>
        `<button type="button" class="poste-vue" data-vue="${c}" aria-pressed="${c === vue}">${n}</button>`).join('')}</div>
      <section class="bloc poste-tete" data-tete aria-live="polite"></section>
      <div class="poste-contenu" data-contenu></div></div>`;
    const tete = racine.querySelector('[data-tete]'), contenu = racine.querySelector('[data-contenu]');
    // 3.0.11 : la vue choisie est portée par la pastille liquide des autres groupes de choix (liquide.js), qui glisse
    // d'une vue à l'autre, comme les vues de la Discussion
    const barreVues = racine.querySelector('.poste-vues');
    const glisseVues = global.Liquide ? global.Liquide.glisseur(barreVues, { cadre: () => barreVues }) : null;
    global.Liquide?.bords(barreVues);
    const poste = () => SOURCE.poste() || {};
    const direct = (p = poste()) => p.mode === 'direct' && Boolean(p.liaison && p.liaison.repond);
    const lie = (p = poste()) => Boolean(p.liaison && p.liaison.appaire);
    const retourDe = (b) => (b.closest('[data-zone]') || b.closest('.bloc') || racine).querySelector('[data-retour]');
    const dire = (texte) => notifier(texte, { signal: false });
    // Relevé et Réglages se redessinent à chaque relevé (5 s en direct) : leurs retours passent par la notice de
    // Williams, qui survit au dessin ; les autres vues écrivent sous le bouton
    function signaler(zone, t) {
      if (zone && zone.isConnected && vue !== 'releve' && vue !== 'reglages') { zone.textContent = t; return; }
      if (zone) zone.textContent = '';
      if (t) dire(t);
    }
    // confirmation sur place, comme couronne.js, mais qui rend au bouton tout son contenu (interrupteurs compris)
    function confirmer(b, zone, question) {
      if (b.dataset.arme === 'true') { delete b.dataset.arme; b.innerHTML = b.dataset.contenu || b.innerHTML; delete b.dataset.contenu; return true; }
      b.dataset.contenu = b.innerHTML; b.dataset.arme = 'true'; b.textContent = 'Confirmer';
      if (zone) zone.textContent = question + ' Appuyez de nouveau sur Confirmer.';
      setTimeout(() => {
        if (b.dataset.arme !== 'true') return;
        delete b.dataset.arme; b.innerHTML = b.dataset.contenu || ''; delete b.dataset.contenu;
        if (zone && zone.textContent.startsWith(question)) zone.textContent = '';
      }, 4000);
      return false;
    }
    const retour = () => '<p class="retour" role="status" aria-live="polite" data-retour></p>';
    const bouton = (libelle, a, attrs = '', classe = 'bouton') => `<button type="button" class="${classe}" data-a="${a}"${attrs}>${e(libelle)}</button>`;
    const chiffre = (titre, valeur, sous, niv = '') => (valeur ? `<div class="chiffre"${niv ? ` data-niveau="${niv}"` : ''}><span class="chiffre-titre">${e(titre)}</span>` +
      `<span class="chiffre-valeur">${e(valeur)}</span>${sous ? `<span class="sous">${e(sous)}</span>` : ''}</div>` : '');
    const chiffres = (cases) => { const c = cases.filter(Boolean); return c.length ? `<div class="chiffres">${c.join('')}</div>` : ''; };
    const ligneSimple = (titre, valeur, sous = '') => (valeur ? `<li class="ligne-simple"><span>${e(titre)}${sous ? `<span class="sous">${e(sous)}</span>` : ''}</span><span class="valeur">${e(valeur)}</span></li>` : '');
    const barre = (part, niv = '') => `<span class="barre-poste"${niv ? ` data-niveau="${niv}"` : ''} aria-hidden="true"><i style="width:${Math.max(0, Math.min(100, part * 100)).toFixed(1)}%"></i></span>`;
    const point = (niv) => `<span class="point-niveau" data-niveau="${e(niv || '')}" aria-hidden="true"></span>`;
    const details = (cle, titre, corps) => (corps ? `<details class="repli" data-repli="${e(cle)}"${deplies.has(cle) ? ' open' : ''}><summary>${e(titre)}</summary>${corps}</details>` : '');
    const section = (titre, meta, corps, attrs = '') => (corps ? `<section class="bloc"${attrs}><h3>${e(titre)}${meta ? ` <span class="sous">${e(meta)}</span>` : ''}</h3>${corps}</section>` : '');

    // ---------- réponses de la passerelle : le message du PC, sinon ce que dit le code (OngletPc.resultat) ----------
    function messageDe(code, r, siRien) {
      const m = typeof r?.message === 'string' ? r.message.trim().slice(0, 300) : '';
      if (m) return m;
      const err = r?.erreur || r?.error || 'erreur inconnue';
      if (code === 200) return r?.ok === false ? 'Le PC n’a rien fait.' : siRien;
      if (code === 0) return `Le PC ne répond pas${F}: ${err}.`;
      return `Le PC refuse (${code})${F}: ${err}.`;
    }
    async function agir(chemin, corps, siRien, zone) {
      const ecrire = (t) => signaler(zone, t);
      try {
        const { code, r } = await SOURCE.agirPoste(chemin, corps);
        ecrire(messageDe(code, r, siRien));
        return { code, r };
      } catch (erreur) { ecrire(erreur.message); return null; }
    }
    async function lire(chemin) {
      const { code, r, forme } = await SOURCE.lirePoste(chemin);
      if (code !== 200 || r.erreur || r.error) throw new Error(code === 404 ? 'introuvable' : messageDe(code, r, ''));
      return { r, forme };
    }

    // ---------- en-tête : état, heure et âge du relevé, liaison, Rafraîchir (OngletPc.tic) ----------
    function dessinerTete() {
      const p = poste(), pc = p.pc || null, et = obj(pc, 'etat'), l = p.liaison || {};
      const genere = num(p, 'genere') || num(pc, 'releve');
      let quand = '', age = '', vieux = false;
      if (pc && direct(p)) {
        quand = `En direct, relevé à ${heure(genere)}`;
        age = 'Mis à jour toutes les 5 secondes tant que Poste est ouvert.';
      } else if (pc) {
        const ms = genere * 1000;
        quand = p.mode === 'apercu' ? `Dernier relevé gardé sur ce téléphone, de ${heure(genere)}` : `Relevé reçu par WhatsApp, de ${heure(genere)}`;
        age = `${aujourdhui(genere) ? 'Aujourd’hui' : jourLong(genere)}, ${depuis(ms)}.`;
        vieux = Date.now() - ms > 3600000;
      }
      const demande = num(p, 'demande'), ecoule = Date.now() - demande;
      let info = '', infoNiv = '';
      if (demande > 0 && ecoule < 120000) info = `Demande envoyée à ${heure(demande / 1000)}, le PC répond en général en moins d’une minute.`;
      else if (demande > 0) { info = 'Pas de réponse du PC : le répondeur est peut-être arrêté.'; infoNiv = 'attention'; }
      const liaison = l.appaire
        ? (l.repond ? `Liaison directe avec ${l.nom || 'le poste'}${l.detail ? `, ${l.detail}` : ''}.` : `${p.erreurDirect || 'Le poste lié ne répond pas.'} Le dernier relevé connu reste affiché.`)
        : 'Pas de liaison directe : les relevés arrivent par la conversation.';
      const susp = suspension && suspension * 1000 > Date.now()
        ? `<p class="poste-info" data-niveau="attention">Alertes du PC suspendues jusqu’à ${heure(suspension)}. ${bouton('Réactiver maintenant', 'reprendre', '', 'lien-action')}</p>` : '';
      const bloque = !direct(p) && demande > 0 && ecoule < 60000;
      tete.innerHTML = `<div class="poste-etat">${pc ? `${point(txt(et, 'niveau'))}<span class="poste-mot" data-niveau="${e(txt(et, 'niveau'))}">${e(txt(et, 'mot') || 'Relevé du poste')}</span>` : '<span class="poste-mot">Aucun relevé du poste</span>'}</div>
        ${pc ? `<p class="poste-quand">${e(quand)}</p><p class="sous"${vieux ? ' data-niveau="attention"' : ''}>${e(age)}</p>` :
          '<p class="sous">Touchez Rafraîchir : Williams envoie « faucon json » dans la conversation, et le répondeur du poste renvoie son relevé, en général en moins d’une minute. Cet échange technique ne paraît pas dans le fil.</p>'}
        <p class="sous"${l.appaire && !l.repond ? ' data-niveau="attention"' : ''}>${e(liaison)}</p>
        ${info ? `<p class="poste-info"${infoNiv ? ` data-niveau="${infoNiv}"` : ''}>${e(info)}</p>` : ''}${susp}
        <div class="actions-ligne">${bouton('Rafraîchir', 'rafraichir', bloque ? ' disabled' : '', 'bouton principal')}${pc ? bouton('Exporter le relevé', 'exporter') : ''}</div>${retour()}`;
    }
    function meta() {
      const p = poste(), pc = p.pc;
      if (!pc) return 'Aucun relevé';
      if (direct(p)) return 'En direct';
      return `Relevé de ${heure(num(p, 'genere') || num(pc, 'releve'))}`;
    }

    // ---------- Relevé : Maintenant, Ce qui consomme, Onglets d'Edge, Conseils, journée, semaine, Disques, Matériel ----------
    function cadran(charge, pointe, detail) {
      const pt = (v, r) => { const a = Math.PI * (1 - Math.max(0, Math.min(100, v)) / 100); return [100 + r * Math.cos(a), 100 - r * Math.sin(a)]; };
      const arc = (v) => { const [x, y] = pt(v, 80); return `M20 100 A80 80 0 0 1 ${x.toFixed(1)} ${y.toFixed(1)}`; };
      const repere = (v) => { const [x1, y1] = pt(v, 70), [x2, y2] = pt(v, 92); return `<line x1="${x1.toFixed(1)}" y1="${y1.toFixed(1)}" x2="${x2.toFixed(1)}" y2="${y2.toFixed(1)}" class="cadran-repere"/>`; };
      let tri = '';
      if (ok(pointe)) { const [x, y] = pt(pointe, 98); tri = `<circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="4" class="cadran-pointe"/>`; }
      return `<figure class="cadran" data-niveau="${niveauRam(charge)}" role="img" aria-label="${e(`Mémoire occupée : ${pct(charge)}${detail ? ', soit ' + detail : ''}${ok(pointe) ? ', pointe de la journée ' + pct(pointe) : ''}`)}">
        <svg viewBox="0 0 200 112" aria-hidden="true"><path d="M20 100 A80 80 0 0 1 180 100" class="cadran-fond"/>${charge > 0 ? `<path d="${arc(charge)}" class="cadran-valeur"/>` : ''}${repere(85)}${repere(90)}${tri}</svg>
        <figcaption><span class="cadran-chiffre">${e(pct(charge))}</span><span class="sous">${e(detail ? 'mémoire, ' + detail : 'mémoire occupée')}</span></figcaption></figure>`;
    }
    function maintenant(pc, ts) {
      const m = obj(pc, 'memoire');
      const occ = num(m, 'occupee'), tot = num(m, 'totale');
      let charge = num(m, 'charge');
      if (!ok(charge) && ok(occ) && tot > 0) charge = occ / tot * 100;
      const rj = obj(obj(obj(pc, 'stats'), 'jour'), 'resume');
      const pointe = num(rj, 'observed') > 0 ? num(rj, 'ram_peak_pct') : NaN, pointeTs = num(rj, 'ram_peak_ts');
      const dispo = num(m, 'disponible'), cpu = num(pc, 'processeur'), sur = obj(pc, 'processeur_surtout');
      const res = num(m, 'reservee'), lim = num(m, 'limite'), up = num(pc, 'allume_depuis');
      const cases = [
        ok(dispo) ? chiffre('Disponible', go(dispo), tot > 0 ? 'sur ' + go(tot) : '', niveauRam(charge)) : '',
        ok(cpu) ? chiffre('Processeur', pct(cpu), txt(sur, 'nom') && ok(num(sur, 'cpu')) ? `surtout ${txt(sur, 'nom')}, ${pct(num(sur, 'cpu'))}` : cpu < 20 ? 'au repos' : 'sans programme dominant') : '',
        ok(res) && lim > 0 ? chiffre('Mémoire réservée', pct(res / lim * 100), `${go(res)} sur ${go(lim)}`, res / lim * 100 >= 90 ? 'critique' : tot > 0 && res > 1.3 * tot ? 'attention' : '') : '',
        up > 0 ? chiffre('Allumé depuis', duree(up), ok(ts) && ts > up ? `démarré ${jourCourt(ts - up)}${aHeure(ts - up)}` : '') : ''];
      const k = obj(pc, 'compteurs'), np = num(m, 'noyau_pagine'), nnp = num(m, 'noyau_non_pagine'), pages = num(k, 'pages_s');
      const deb = num(pc, 'debordement');
      const motPages = !ok(pages) ? '' : pages < 800 ? 'calme' : pages < 4000 ? 'modéré' : charge >= 85 ? 'élevé, la RAM déborde sur le disque' : 'élevé, lecture de fichiers';
      const compteurs = [
        ligneSimple('Pic de mémoire réservée', num(m, 'reservee_pic') > 0 ? go(num(m, 'reservee_pic')) : ''),
        ligneSimple('Cache', go(num(m, 'cache'))),
        ligneSimple('Noyau', ok(np) && ok(nnp) ? go(np) + ' paginé' : '', ok(nnp) ? go(nnp) + ' non paginé' : ''),
        ligneSimple('Windows (noyau, pilotes, système)', num(m, 'windows') > 0 ? go(num(m, 'windows')) : ''),
        ligneSimple('Processus', nombre(num(m, 'processus')), ok(num(m, 'threads')) ? nombre(num(m, 'threads')) + ' threads' : ''),
        ligneSimple('Échanges avec le disque', ok(pages) ? nombre(pages) + NB + 'pages/s' : '', motPages),
        ligneSimple('Défauts de page durs', ok(num(k, 'defauts_durs_s')) ? nombre(num(k, 'defauts_durs_s')) + NB + 'par seconde' : ''),
        ligneSimple('Disque inactif', pct(num(k, 'disque_inactif'))),
        deb > 0 ? ligneSimple('Débordement de la RAM', pluriel(deb, 'mesure') + ' sur 4', 'la RAM déborde sur le disque') : ''].join('');
      const corps = (ok(charge) ? cadran(charge, pointe, ok(occ) && tot > 0 ? `${go(occ)} sur ${go(tot)}` : '') +
        `<p class="note centre">${ok(pointe) ? e(`Point : pointe de la journée, ${pct(pointe)}${aHeure(pointeTs)}. `) : ''}Repères : alerte à partir de 85${NB}%, saturation à 90${NB}%.</p>` : '') +
        chiffres(cases) + prevision(pc) + details('compteurs', 'Mémoire et compteurs', compteurs ? `<ul class="liste">${compteurs}</ul>` : '');
      return section('Maintenant', '', corps, ' data-section="maintenant"');
    }
    function prevision(pc) {
      const f = obj(pc, 'prevision'), dans = num(f, 'dans_s');
      if (!ok(dans)) return '';
      const mins = Math.max(1, Math.round(dans / 60)), niv = mins <= 5 ? 'critique' : 'attention';
      const pente = num(f, 'pente_mo_min'), fenetre = num(f, 'fenetre_s');
      const quoi = txt(f, 'cible') === 'reservee' ? `la mémoire réservée atteindra 97${NB}% de sa limite` : `la RAM atteindra 95${NB}%`;
      const cause = liste(f, 'coupables')[0], hausse = num(cause, 'hausse');
      const k = liste(pc, 'conseils').findIndex((x) => txt(x, 'titre').startsWith('Saturation prévue'));
      return `<div class="prevision" data-niveau="${niv}" data-zone><p class="poste-mot">${e(MOT_NIVEAU[niv])}, saturation prévue dans environ ${mins}${NB}min</p>
        <p class="sous">${e(`Au rythme actuel (+${nombre(ok(pente) ? pente : 0)}${NB}Mo par minute), ${quoi}.`)}</p>
        ${txt(cause, 'nom') && hausse > 0 ? `<p class="sous">${e(`${txt(cause, 'nom')} a pris ${go(hausse)} en ${Math.round((fenetre > 0 ? fenetre : 300) / 60)}${NB}min.`)}</p>` : ''}
        ${k >= 0 ? actionsPiste(liste(pc, 'conseils')[k], k) : ''}${retour()}</div>`;
    }
    function consomme(pc) {
      const groupes = liste(pc, 'groupes');
      if (!groupes.length) return '';
      const total = num(pc, 'nb_groupes'), n = groupes.length, enDirect = direct();
      const plus = Math.max(1, ...groupes.map((g) => num(g, 'privee') || 0));
      const lignes = groupes.map((g) => {
        const privee = num(g, 'privee'), ram = num(g, 'ram'), cpu = num(g, 'cpu'), pr = num(g, 'processus');
        const nom = txt(g, 'nom') || 'Programme sans nom', cle = txt(g, 'cle');
        const metaG = joindre(' · ', txt(g, 'categorie'), txt(g, 'projet') ? 'projet ' + txt(g, 'projet') : '', pr > 0 ? nombre(pr) + ' processus' : '', ok(cpu) ? 'CPU ' + pct(cpu, cpu < 10 ? 1 : 0) : '');
        let actions = '';
        if (enDirect && cle) {
          const a = ` data-cle="${e(cle)}" data-nom="${e(nom)}"`;
          actions = `<div class="actions-ligne">${bouton(detailGroupe.has(cle) ? 'Masquer le détail' : 'Détail', 'detail', a)}` +
            (g.arretable ? bouton('Arrêter', 'stop', a) + bouton('Relancer', 'restart', a) : '') +
            (forcer && forcer.cle === cle ? bouton('Forcer l’arrêt', 'forcer', a) : '') + '</div>';
        }
        const det = detailGroupe.get(cle);
        return `<li class="groupe" data-zone><div class="groupe-tete"><span class="titre-ligne">${e(nom)}</span><span class="valeur fort">${e(taille(privee))}</span></div>
          <div class="groupe-tete"><span class="sous">${e(metaG)}</span>${ok(ram) ? `<span class="sous">RAM ${e(taille(ram))}</span>` : ''}</div>
          ${barre(ok(privee) ? privee / plus : 0)}${actions}${det ? `<div class="detail-groupe">${det}</div>` : ''}${retour()}</li>`;
      }).join('');
      return section('Ce qui consomme', total > n ? `${n} premiers sur ${nombre(total)} groupes` : pluriel(n, 'groupe'),
        `<p class="note">Classés par mémoire privée, le chiffre en gras : ce que chaque programme garde pour lui seul. RAM : ce qu’il occupe en mémoire vive à cet instant.</p><ul class="liste groupes">${lignes}</ul>`,
        ' data-section="consomme"');
    }
    const site = (o) => { let s = o || ''; if (s === 'null') return ''; s = s.replace(/^https?:\/\//, '').replace(/\/+$/, ''); return s; };
    function ligneOnglet(t, enDirect) {
      const s = site(txt(t, 'origin')), titre = txt(t, 'titre') || s || 'Onglet sans titre', heap = num(t, 'heap_mb'), vu = num(t, 'lastAccessed');
      const metaO = [];
      if (s && s !== titre) metaO.push(e(s));
      if (vu > 0) metaO.push('vu ' + e(depuis(vu > 1e11 ? vu : vu * 1000)));
      if (t.active) metaO.push('<span class="onglet-actif">actif</span>');
      if (t.audible) metaO.push('son');
      if (t.pinned) metaO.push('épinglé');
      const id = num(t, 'id');
      let actions = '';
      if (enDirect && ok(id)) {
        const a = ` data-id="${id}" data-titre="${e(titre)}"`;
        actions = `<div class="actions-ligne">${bouton('Afficher', 'focus', a)}${txt(t, 'status') !== 'unloaded' ? bouton('Mettre en veille', 'discard', a) : ''}${bouton('Fermer', 'close', a)}</div>`;
      }
      return `<li class="groupe" data-zone><div class="groupe-tete"><span class="titre-ligne">${e(titre)}</span>${ok(heap) ? `<span class="valeur">${e(heap >= 1024 ? goMo(heap) : nombre(heap) + NB + 'Mo')}</span>` : ''}</div>
        ${metaO.length ? `<span class="sous">${metaO.join(' · ')}</span>` : ''}${actions}${retour()}</li>`;
    }
    function edge(pc) {
      const ed = pc.edge;
      if (!ed || typeof ed !== 'object') return '';
      const syn = num(ed, 'synchro');
      const metaE = plausible(syn) ? (aujourdhui(syn) ? 'synchronisé à ' + heure(syn) : `synchronisé le ${jourLong(syn)} à ${heure(syn)}`) : '';
      const onglets = liste(ed, 'onglets'), relie = Boolean(ed.relie), memP = num(ed, 'memoire_privee'), memR = num(ed, 'memoire_ram');
      if (!relie && !onglets.length && !ok(memP)) return section('Onglets d’Edge', metaE, '<p class="note">Edge n’est pas relié à Faucon PC.</p>');
      const trier = (a, b) => ((num(b, 'heap_mb') || -1) - (num(a, 'heap_mb') || -1)) || ((num(b, 'lastAccessed') || 0) - (num(a, 'lastAccessed') || 0));
      const charges = onglets.filter((t) => txt(t, 'status') !== 'unloaded').sort(trier), non = onglets.filter((t) => txt(t, 'status') === 'unloaded').sort(trier);
      const nc = ok(num(ed, 'charges')) ? num(ed, 'charges') : charges.length, nn = ok(num(ed, 'non_charges')) ? num(ed, 'non_charges') : non.length;
      const enDirect = direct();
      const cases = [ok(memP) || ok(memR) ? chiffre('Mémoire d’Edge', ok(memP) ? go(memP) : go(memR), joindre(' · ', num(ed, 'processus') > 0 ? nombre(num(ed, 'processus')) + ' processus' : '', ok(memP) && ok(memR) ? 'RAM ' + go(memR) : '')) : '',
        chiffre('Onglets', `${nombre(nc)} chargé${nc > 1 ? 's' : ''}`, nn > 0 ? `${nombre(nn)} non chargé${nn > 1 ? 's' : ''}` : 'aucun non chargé')];
      let corps = chiffres(cases);
      if (!relie && !onglets.length) return section('Onglets d’Edge', metaE, corps + '<p class="note">Edge n’est pas relié à Faucon PC.</p>');
      corps += '<p class="note">La mémoire par onglet est approximative ; les onglets non chargés ne coûtent presque rien.</p>';
      if (enDirect && relie) corps += `<div class="actions-ligne" data-zone>${bouton('Mettre en veille les inactifs', 'inactifs')}${retour()}</div>`;
      if (charges.length) corps += `<ul class="liste groupes">${charges.map((t) => ligneOnglet(t, enDirect)).join('')}</ul>`;
      if (non.length) corps += details('nonCharges', non.length === 1 ? 'Un onglet non chargé' : `Les ${non.length} onglets non chargés`, `<ul class="liste groupes">${non.map((t) => ligneOnglet(t, enDirect)).join('')}</ul>`);
      return section('Onglets d’Edge', metaE, corps, ' data-section="edge"');
    }
    // ce que le téléphone peut faire à distance (VuePc.aDistance) ; le reste se fait sur le PC
    function aDistance(a) {
      const k = txt(a, 'kind');
      if (k === 'details' || k === 'stop' || k === 'restart') return Boolean(txt(a, 'key'));
      if (k === 'empty_temp' || k === 'empty_bin' || k === 'rescan') return true;
      return k === 'run' && txt(a, 'cmd') === 'wsl_shutdown';
    }
    function actionsPiste(k, i) {
      if (!direct()) {
        const l = (Array.isArray(k.actions) ? k.actions : []).filter((x) => typeof x === 'string');
        return l.length ? `<p class="note">Sur le PC : ${e(l.join(', '))}</p>` : '';
      }
      const bs = [], ailleurs = [];
      liste(k, 'actions_direct').forEach((a, j) => {
        const lib = txt(a, 'libelle');
        if (!lib) return;
        if (aDistance(a)) bs.push(bouton(lib, 'piste', ` data-i="${i}" data-j="${j}"`)); else ailleurs.push(lib);
      });
      return (bs.length ? `<div class="actions-ligne">${bs.join('')}</div>` : '') + (ailleurs.length ? `<p class="note">Sur le PC seulement : ${e(ailleurs.join(', '))}</p>` : '');
    }
    function constat(k, i, avecActions) {
      const niv = txt(k, 'niveau'), titre = txt(k, 'titre'), texte = txt(k, 'texte');
      if (!titre && !texte) return '';
      return `<li class="constat" data-zone><p class="poste-mot" data-niveau="${e(niv)}">${point(niv)}${e(titre || MOT_NIVEAU[niv] || 'Conseil')}</p>
        ${texte ? `<p class="sous">${e(texte)}</p>` : ''}${avecActions ? actionsPiste(k, i) : ''}${avecActions ? retour() : ''}</li>`;
    }
    function conseils(pc) {
      if (!Array.isArray(pc.conseils)) return '';
      const prevue = ok(num(obj(pc, 'prevision'), 'dans_s'));
      const l = liste(pc, 'conseils').map((k, i) => (prevue && txt(k, 'titre').startsWith('Saturation prévue') ? '' : constat(k, i, true))).join('');
      return section('Conseils', '', l ? `<ul class="liste constats">${l}</ul>` : '<p class="note">Aucun conseil : Faucon PC ne voit rien à corriger.</p>', ' data-section="conseils"');
    }
    function disques(pc) {
      const dk = obj(pc, 'disques'), enDirect = direct();
      const lecteurs = liste(dk, 'lecteurs').map((d) => {
        const total = num(d, 'total');
        if (!(total > 0)) return '';
        let libre = num(d, 'libre');
        if (!ok(libre) && ok(num(d, 'utilise'))) libre = total - num(d, 'utilise');
        if (!ok(libre)) return '';
        libre = Math.max(0, Math.min(total, libre));
        const occupe = ok(num(d, 'utilise')) ? num(d, 'utilise') : total - libre, partLibre = libre / total * 100;
        const niv = libre < 10 * GO || partLibre < 5 ? 'critique' : libre < 30 * GO || partLibre < 12 ? 'attention' : '';
        return `<li class="groupe"><div class="groupe-tete"><span class="titre-ligne">${e(txt(d, 'lettre') || 'Lecteur')} <span class="sous">${e(txt(d, 'nom'))}</span></span><span class="valeur">${e(taille(libre))} libres</span></div>
          ${barre(occupe / total, niv)}<span class="sous">${e(joindre(' · ', `${taille(occupe)} occupés sur ${taille(total)}`, pct(partLibre) + ' libres', txt(d, 'fs')))}</span>
          ${niv ? `<span class="sous" data-niveau="${niv}">${niv === 'critique' ? 'Presque plein' : 'Peu de place libre'}</span>` : ''}</li>`;
      }).join('');
      const sante = liste(obj(pc, 'sante'), 'disques').map((d) => {
        const cle = txt(d, 'etat').toLowerCase(), etat = ETATS_DISQUE[cle] || txt(d, 'etat');
        const niv = cle === 'healthy' || cle === 'sain' ? 'ok' : cle === 'warning' ? 'attention' : cle === 'unhealthy' ? 'critique' : '';
        const lignes = [ligneSimple('Données écrites', ok(num(d, 'ecrits_to')) ? nombre(num(d, 'ecrits_to'), 1) + NB + 'To' : ''), ligneSimple('Heures d’utilisation', nombre(num(d, 'heures'))),
          ligneSimple('Réserve', pct(num(d, 'reserve'))), num(d, 'erreurs') > 0 ? ligneSimple('Erreurs de support', nombre(num(d, 'erreurs'))) : ''].join('');
        return `<li class="groupe"><span class="titre-ligne">${e(txt(d, 'nom') || 'Disque')}</span><span class="sous">${e(joindre(' · ', txt(d, 'type'), num(d, 'taille') > 0 ? nombre(num(d, 'taille') / 1e9) + NB + 'Go' : ''))}</span>
          <span class="sous"${niv ? ` data-niveau="${niv}"` : ''}>${e(joindre(' · ', etat, ok(num(d, 'usure')) ? 'usure ' + pct(num(d, 'usure')) : '', ok(num(d, 'temperature')) ? nombre(num(d, 'temperature')) + NB + '°C' : ''))}</span>
          ${lignes ? `<ul class="liste">${lignes}</ul>` : ''}${txt(d, 'note') ? `<p class="note">${e(txt(d, 'note'))}</p>` : ''}</li>`;
      }).join('');
      const fs = liste(dk, 'fichiers_systeme').map((x) => { const n = txt(x, 'nom'), lib = FICHIERS_SYSTEME[n.toLowerCase()]; return ligneSimple(lib || n || 'Fichier', taille(num(x, 'taille')), lib ? n : ''); }).join('');
      const cb = obj(dk, 'corbeille'), vol = num(cb, 'taille'), el = num(cb, 'elements');
      const analyse = dk.analyse_en_cours ? 'Analyse du disque en cours.' : plausible(num(dk, 'analyse_date')) ? `Disque analysé le ${jourLong(num(dk, 'analyse_date'))}${aHeure(num(dk, 'analyse_date'))}.` : '';
      const entretien = enDirect ? `<div class="actions-ligne" data-zone>${bouton('Vider la corbeille', 'empty_bin')}${bouton('Vider les fichiers temporaires', 'empty_temp')}${bouton('Analyser le disque à nouveau', 'rescan')}${retour()}</div>` : '';
      const corps = (lecteurs ? `<ul class="liste groupes">${lecteurs}</ul>` : '') +
        (ok(vol) ? `<ul class="liste">${ligneSimple('Corbeille', taille(vol), ok(el) ? pluriel(el, 'élément') : '')}</ul>` : '') +
        (analyse ? `<p class="note">${e(analyse)}</p>` : '') + entretien +
        details('santeDisques', 'Santé des disques', sante ? `<ul class="liste groupes">${sante}</ul>` : '') +
        details('fichiersSysteme', 'Fichiers système', fs ? `<ul class="liste">${fs}</ul>` : '');
      return section('Disques', '', corps, ' data-section="disques"');
    }
    function materiel(pc) {
      const mt = obj(pc, 'materiel'), sa = obj(pc, 'sante');
      const pareilles = new Map();
      for (const b of liste(mt, 'barrettes')) {
        const cap = num(b, 'capacite'), v = num(b, 'vitesse');
        const c = `${cap > 0 ? go(cap) : '?'} ${joindre(' ', txt(b, 'type'), txt(b, 'format'))}${v > 0 ? ' ' + nombre(v) + NB + 'MHz' : ''}`.trim();
        const p = pareilles.get(c) || { n: 0, ref: joindre(' ', txt(b, 'fabricant'), txt(b, 'reference')) }; p.n++; pareilles.set(c, p);
      }
      const vive = [...pareilles].map(([c, p]) => ligneSimple('Barrettes', `${p.n} × ${c}`, p.ref));
      const empl = num(mt, 'emplacements'), occ = liste(mt, 'barrettes').length;
      if (empl > 0) vive.push(ligneSimple('Emplacements', occ > 0 ? `${occ > 1 ? occ + ' occupés' : '1 occupé'} sur ${nombre(empl)}` : nombre(empl)));
      if (num(mt, 'max_go') > 0) vive.push(ligneSimple('Maximum accepté', nombre(num(mt, 'max_go')) + NB + 'Go'));
      for (const x of liste(mt, 'echange')) if (ok(num(x, 'alloue_mo'))) vive.push(ligneSimple('Fichier d’échange', `${txt(x, 'lecteur')} ${goMo(num(x, 'alloue_mo'))} réservés`.trim(), joindre(', ', ok(num(x, 'utilise_mo')) ? nombre(num(x, 'utilise_mo')) + NB + 'Mo utilisés' : '', ok(num(x, 'pic_mo')) ? 'pic ' + nombre(num(x, 'pic_mo')) + NB + 'Mo' : '')));
      let corps = vive.join('') ? `<h4>Mémoire vive</h4><ul class="liste">${vive.join('')}</ul>` : '';
      const b = sa.batterie;
      if (b && typeof b === 'object') {
        let etatB = b.en_charge ? 'en charge' : b.branchee ? 'branchée' : 'sur batterie';
        if (num(b, 'autonomie_min') > 0 && !b.branchee) etatB += `, environ ${duree(num(b, 'autonomie_min') * 60)} d’autonomie`;
        const l = [ligneSimple('Charge', pct(num(b, 'charge')), etatB), ligneSimple('Usure', pct(num(b, 'usure')), num(b, 'capacite_mwh') > 0 && num(b, 'origine_mwh') > 0 ? `${nombre(num(b, 'capacite_mwh') / 1000, 1)} sur ${nombre(num(b, 'origine_mwh') / 1000, 1)}${NB}Wh d’origine` : ''),
          ligneSimple('Cycles de charge', nombre(num(b, 'cycles'))), ligneSimple('Modèle', joindre(' ', txt(b, 'fabricant'), txt(b, 'modele')))].join('');
        if (l) corps += `<h4>Batterie</h4><ul class="liste">${l}</ul>${txt(b, 'note') ? `<p class="note">${e(txt(b, 'note'))}</p>` : ''}`;
      }
      if (ok(num(sa, 'cpu_temperature'))) {
        const ind = txt(sa, 'cpu_note');
        corps += `<h4>Processeur</h4><ul class="liste">${ligneSimple('Température', nombre(num(sa, 'cpu_temperature')) + NB + '°C', ind ? 'valeur indicative' : '')}</ul>` +
          (txt(sa, 'cpu_source') || ind ? `<p class="note">${e(joindre(' ', txt(sa, 'cpu_source') ? `Source : ${txt(sa, 'cpu_source')}.` : '', ind))}</p>` : '');
      }
      for (const g of liste(sa, 'gpu')) {
        const l = g.en_veille ? '' : [ligneSimple('Charge', pct(num(g, 'charge'))), ligneSimple('Mémoire vidéo', ok(num(g, 'memoire_mo')) && num(g, 'memoire_totale_mo') > 0 ? `${goMo(num(g, 'memoire_mo'))} sur ${goMo(num(g, 'memoire_totale_mo'))}` : ''),
          ligneSimple('Température', ok(num(g, 'temperature')) ? nombre(num(g, 'temperature')) + NB + '°C' : ''),
          ligneSimple('Consommation', ok(num(g, 'puissance_w')) ? nombre(num(g, 'puissance_w')) + NB + 'W' + (num(g, 'puissance_max_w') > 0 ? ' sur ' + nombre(num(g, 'puissance_max_w')) + NB + 'W' : '') : ''),
          ligneSimple('Utilisée par', (Array.isArray(g.utilisee_par) ? g.utilisee_par : []).filter((x) => typeof x === 'string').join(', '))].join('');
        corps += `<h4>${e(txt(g, 'nom') || 'Carte graphique')}</h4>${g.en_veille ? '<p class="note">En veille : aucune application ne l’utilise.</p>' : `<ul class="liste">${l}</ul>`}`;
      }
      if (corps && plausible(num(sa, 'mesure'))) corps += `<p class="note">Mesures matérielles prises à ${heure(num(sa, 'mesure'))}.</p>`;
      return section('Matériel', txt(mt, 'modele'), corps, ' data-section="materiel"');
    }
    function indisponibles(pc) {
      const l = (Array.isArray(pc.indisponibles) ? pc.indisponibles : []).filter((x) => typeof x === 'string' && x.trim());
      return l.length ? section('Mesures indisponibles', '', `<p class="note">${e(l.join(', '))}</p>`) : '';
    }
    // ---------- commandes du poste : routes /poste/... de la passerelle 3.0.10 (verrou, veille, son, luminosité,
    // fichiers récents, seuils). Lues à l'ouverture de la vue et sur Actualiser, jamais à chaque relevé : la
    // luminosité et les fichiers coûtent un PowerShell au PC.
    const cmd = { etat: null, fichiers: null, erreur: '', enCours: false };
    async function chargerCommandes(avecFichiers) {
      if (!direct() || cmd.enCours) return;
      cmd.enCours = true;
      try {
        const [a, b] = await Promise.all([lire('/poste/commandes'), avecFichiers ? lire('/poste/fichiers') : null]);
        cmd.etat = a.r; if (b) cmd.fichiers = liste(b.r, 'fichiers'); cmd.erreur = '';
      } catch (x) { cmd.erreur = /Route non autoris/.test(x.message) ? 'ancienne' : x.message; }
      cmd.enCours = false;
      actualiser();
    }
    const curseur = (nom, v, min, max, attr) => `<label class="curseur"><span class="curseur-nom">${e(nom)}</span><input type="range" min="${min}" max="${max}" value="${ok(v) ? v : min}" ${attr}${ok(v) ? '' : ' disabled'}><output>${ok(v) ? e(v + NB + '%') : 'non lu'}</output></label>`;
    const ANCIENNE = 'La passerelle du PC ne connaît pas encore ces commandes : elles marcheront dès qu’elle sera mise à jour.';
    function commandes(p) {
      if (!direct(p)) return section('Commandes', '', '<p class="note">Verrouiller, mettre en veille, régler le son et la luminosité, ouvrir un fichier récent : ici, dès que le poste est lié en direct et répond.</p>');
      const s = cmd.etat || {}, son = num(s, 'volume'), lum = num(s, 'luminosite'), f = cmd.fichiers;
      const corps = cmd.erreur === 'ancienne' ? `<p class="note">${e(ANCIENNE)}</p>` : `<div class="commandes">${bouton('Verrouiller', 'verrouiller', '', 'commande')}${bouton('Mettre en veille', 'mettreEnVeille', '', 'commande')}</div>
        ${curseur(s.muet === true ? 'Volume (son coupé)' : 'Volume', son, 0, 100, 'data-commande="volume"')}
        ${curseur('Luminosité', lum, 10, 100, 'data-commande="luminosite"')}
        ${cmd.etat && !ok(lum) ? '<p class="note">La luminosité de cet écran ne se règle pas d’ici (écran externe, ou pilote sans réglage).</p>' : ''}
        <h4>Fichiers récents</h4>${!f ? `<p class="note">${cmd.enCours ? 'Lecture des fichiers récents...' : 'Pas encore lus.'}</p>` : f.length ? `<ul class="liste">${f.map((x) => {
          const quand = ok(num(x, 'date')) ? num(x, 'date') / 1000 : NaN;
          return `<li class="ligne-simple"><span>${e(txt(x, 'nom'))}<span class="sous">${e(joindre(', ', txt(x, 'dossier'), aujourdhui(quand) ? 'à ' + heure(quand) : jourLong(quand)))}</span></span>${bouton('Ouvrir', 'ouvrirFichier', ` data-id="${e(txt(x, 'id'))}" data-nom="${e(txt(x, 'nom'))}"`)}</li>`;
        }).join('')}</ul>` : '<p class="note">Aucun document récent sur le PC.</p>'}
        ${cmd.erreur ? `<p class="sous" data-niveau="attention">${e(cmd.erreur)}</p>` : ''}
        <div class="actions-ligne">${bouton('Actualiser', 'rechargerCommandes')}</div>`;
      return section('Commandes', '', corps + retour(), ' data-section="commandes" data-zone');
    }
    function dessinerReleve() {
      const p = poste(), pc = p.pc;
      if (!pc) {
        contenu.innerHTML = '<section class="bloc"><p class="resume">Pas encore de relevé à afficher.</p><p class="note">Avec la liaison directe (Appareils, Lier ce poste), le poste est suivi en direct, toutes les 5 secondes, et se pilote d’ici.</p></section>' + commandes(p);
        return;
      }
      const ts = num(p, 'genere') || num(pc, 'releve');
      const stats = obj(pc, 'stats'), jour = obj(stats, 'jour');
      const journeeRecue = num(obj(jour, 'resume'), 'observed') > 0 ? section('La journée', jourLong(ts), journee(jour, num(pc, 'premiere_mesure'), num(obj(pc, 'memoire'), 'totale'))) : '';
      const semaineRecue = semaine(obj(obj(stats, 'j7'), 'resume'), obj(stats, 'bilan'));
      contenu.innerHTML = `<div class="poste-grille"><div class="poste-colonne">${maintenant(pc, ts)}${consomme(pc)}${edge(pc)}${journeeRecue}${semaineRecue}</div>
        <div class="poste-colonne">${conseils(pc)}${disques(pc)}${materiel(pc)}${indisponibles(pc)}${commandes(p)}</div></div>`;
    }

    // ---------- courbes et chiffres des statistiques (VuePc.courbe, journee, casesPeriode, semaine) ----------
    function courbe(per, pics = [], totaleOctets = NaN, { seuils: avecSeuils = true } = {}) {
      const serie = obj(per, 'serie'), at = serie.t || [], ar = serie.ram || [], am = serie.ram_max || [], atot = serie.total || [];
      const pts = [];
      let totale = NaN;
      for (let i = 0; i < at.length; i++) {
        const t = Number(at[i]), v = Number(ar[i]) / 1024, mx = Number(am[i]) / 1024;
        if (Number(atot[i]) > 0) totale = Number(atot[i]) / 1024;
        if (ok(t) && ok(v)) pts.push([t, v, ok(mx) ? mx : NaN]);
      }
      if (!pts.length) return '';
      if (!ok(totale) && totaleOctets > 0) totale = totaleOctets / GO;
      const pas = num(per, 'pas') > 0 ? num(per, 'pas') : 300;
      let deb = num(per, 'debut'), fin = num(per, 'fin');
      const premier = pts[0][0], dernier = pts[pts.length - 1][0];
      if (!ok(deb)) deb = premier - (premier % 86400);
      if (!ok(fin) || !(fin > deb)) fin = deb + 86400;
      let x0 = Math.max(deb, premier - ((premier - deb) % 3600));
      let x1 = Math.min(fin, deb + Math.ceil((dernier + pas - deb) / 3600) * 3600);
      if (x1 - x0 < 3600) x1 = Math.min(fin, x0 + 3600);
      if (!(x1 > x0)) return '';
      const W = 640, H = 200, G = 36, B = 22;
      const ymax = Math.max(ok(totale) ? totale : 0, ...pts.map((p) => Math.max(p[1], ok(p[2]) ? p[2] : 0))) * 1.05 || 1;
      const X = (t) => G + (t - x0) / (x1 - x0) * (W - G - 8), Y = (v) => H - B - v / ymax * (H - B - 8);
      const chemin = (k) => { let d = '', avant = null; for (const p of pts) { if (!ok(p[k])) { avant = null; continue; } const saut = avant !== null && p[0] - avant > pas * 2.5; d += `${d && !saut ? 'L' : 'M'}${X(p[0]).toFixed(1)} ${Y(p[k]).toFixed(1)}`; avant = p[0]; } return d; };
      const aire = (() => { const l = pts.filter((p) => ok(p[1])); return l.length ? `M${X(l[0][0]).toFixed(1)} ${Y(0)}` + l.map((p) => `L${X(p[0]).toFixed(1)} ${Y(p[1]).toFixed(1)}`).join('') + `L${X(l[l.length - 1][0]).toFixed(1)} ${Y(0)}Z` : ''; })();
      const e2 = x1 - x0, pasG = e2 <= 3 * 3600 ? 1800 : e2 <= 8 * 3600 ? 3600 : e2 <= 16 * 3600 ? 7200 : e2 <= 30 * 3600 ? 14400 : 86400;
      const d0 = new Date(x0 * 1000); const base = new Date(d0.getFullYear(), d0.getMonth(), d0.getDate()).getTime() / 1000;
      let grad = '';
      for (let t = base + Math.ceil((x0 - base) / pasG) * pasG, n = 0; t <= x1 + 1 && n < 64; t += pasG, n++) {
        const d = new Date(t * 1000);
        const lib = pasG >= 86400 ? jourCourt(t) : d.getHours() === 0 && d.getMinutes() === 0 && t >= x1 - 1 && t > x0 ? '24' + NB + 'h' : d.getHours() + NB + 'h' + (d.getMinutes() ? NB + deux(d.getMinutes()) : '');
        grad += `<line x1="${X(t).toFixed(1)}" y1="${H - B}" x2="${X(t).toFixed(1)}" y2="${H - B + 4}" class="courbe-axe"/><text x="${X(t).toFixed(1)}" y="${H - 6}" class="courbe-texte" text-anchor="middle">${e(lib)}</text>`;
      }
      const seuils = ok(totale) && avecSeuils ? [85, 90].map((s) => `<line x1="${G}" x2="${W - 8}" y1="${Y(totale * s / 100).toFixed(1)}" y2="${Y(totale * s / 100).toFixed(1)}" class="courbe-seuil" data-seuil="${s}"/>`).join('') +
        `<text x="${G - 4}" y="${(Y(totale) + 4).toFixed(1)}" class="courbe-texte" text-anchor="end">${e(nombre(totale))}</text>` : '';
      const bandes = pics.map((x) => { const de = num(x, 'de'), a = num(x, 'a'); return ok(de) && ok(a) ? `<rect x="${X(deb + de * 3600).toFixed(1)}" y="8" width="${Math.max(1, X(deb + a * 3600) - X(deb + de * 3600)).toFixed(1)}" height="${H - B - 8}" class="courbe-pic"/>` : ''; }).join('');
      const r = obj(per, 'resume'), piT = num(r, 'ram_peak_ts'), piV = num(r, 'ram_peak') / 1024;
      const pointe = ok(piV) && plausible(piT) && piT >= x0 && piT <= x1 ? `<circle cx="${X(piT).toFixed(1)}" cy="${Y(piV).toFixed(1)}" r="4" class="courbe-pointe"/>` : '';
      const maxD = chemin(2);
      const legende = [`<span><i class="cle-courbe"></i>RAM occupée, moyenne ${pas > 3600 ? 'sur ' + nombre(pas / 3600) + NB + 'h' : pas === 3600 ? 'par heure' : 'sur ' + Math.round(pas / 60) + NB + 'min'}</span>`,
        maxD ? '<span><i class="cle-courbe pointes"></i>pointes</span>' : '', bandes ? '<span><i class="cle-courbe pics"></i>heures de pic</span>' : '',
        pointe ? `<span><i class="cle-point"></i>pointe, ${e(goMo(piV * 1024))}${e(aHeure(piT))}</span>` : '', ok(totale) && avecSeuils ? `<span><i class="cle-courbe seuil"></i>85 et 90${NB}% de ${e(nombre(totale, 1))}${NB}Go</span>` : ''].filter(Boolean).join('');
      const desc = `Courbe de la mémoire vive, en Go, de ${e(heure(x0))} à ${e(x1 >= fin ? '24:00' : heure(x1))}${e2 > 86400 ? `, du ${e(jourCourt(x0))} au ${e(jourCourt(x1))}` : ''}`;
      return `<figure class="courbe"><svg viewBox="0 0 ${W} ${H}" role="img" aria-label="${desc}">${bandes}${seuils}<path d="${aire}" class="courbe-aire"/>${maxD ? `<path d="${maxD}" class="courbe-max"/>` : ''}<path d="${chemin(1)}" class="courbe-ligne"/>${pointe}${grad}</svg>
        <figcaption class="legende">${legende}</figcaption></figure>`;
    }
    function journee(j, premiere, totaleOctets) {
      const r = obj(j, 'resume'), observe = num(r, 'observed');
      if (!(observe > 0)) return '';
      const pics = liste(j, 'pics').sort((a, b) => num(a, 'de') - num(b, 'de'));
      const heuresPic = pics.filter((x) => ok(num(x, 'de')) && ok(num(x, 'a'))).map((x) => `${nombre(num(x, 'de'))}${NB}h à ${nombre(num(x, 'a'))}${NB}h`);
      const plusFort = Math.max(0, ...pics.map((x) => num(x, 'ram') || 0));
      const moy = num(r, 'ram_avg_pct'), sat = num(r, 'above90'), ech = num(r, 'paging'), al = num(r, 'alerts'), cpu = num(r, 'cpu_avg');
      const premier = num(r, 'first'), dernier = num(r, 'last'), fin = num(j, 'fin');
      const finVue = ok(dernier) && ok(fin) && dernier + 60 >= fin ? '24:00' : heure(dernier + 60);
      const calme = !heuresPic.length;
      const cases = [ok(moy) ? chiffre('RAM moyenne', pct(moy), ok(num(r, 'ram_peak_pct')) ? `pointe ${pct(num(r, 'ram_peak_pct'))}${aHeure(num(r, 'ram_peak_ts'))}` : '', niveauRam(moy)) : '',
        chiffre('Heures de pic', calme ? 'aucune' : heuresPic.join(', '), calme ? 'journée calme' : plusFort > 0 ? `RAM à ${pct(plusFort)} au plus fort` : '', calme ? '' : niveauRam(plusFort)),
        chiffre('RAM saturée', sat > 0 ? duree(sat) : 'jamais', `à 90${NB}% ou plus${ech > 0 ? `, ${duree(ech)} d’échanges disque` : ''}`, sat >= 900 ? 'critique' : sat > 0 ? 'attention' : ''),
        ok(cpu) ? chiffre('Processeur moyen', pct(cpu), ok(num(r, 'cpu_peak')) ? `pointe ${pct(num(r, 'cpu_peak'))}${aHeure(num(r, 'cpu_peak_ts'))}` : '') : '',
        chiffre('PC allumé', duree(observe), plausible(premier) && finVue ? `de ${heure(premier)} à ${finVue}` : ''),
        chiffre('Alertes', nombre(ok(al) ? al : 0), al > 0 ? 'notifications mémoire ou disque' : 'aucune notification', al > 0 ? 'attention' : '')];
      const deb = num(j, 'debut');
      const depuisMesure = plausible(premiere) && ok(deb) && ok(fin) && deb <= premiere && premiere <= fin ? `<p class="note">Faucon PC mesure depuis le ${e(jourLong(premiere))}${e(aHeure(premiere))}.</p>` : '';
      const constats = liste(j, 'constats').map((k, i) => constat(k, i, false)).join('');
      return chiffres(cases) + courbe(j, pics, totaleOctets) + depuisMesure + (constats ? `<h4>Constats de la journée</h4><ul class="liste constats">${constats}</ul>` : '');
    }
    function casesPeriode(r) {
      const observe = num(r, 'observed'), moy = num(r, 'ram_avg_pct'), pointe = num(r, 'ram_peak_pct'), pts = num(r, 'ram_peak_ts');
      const sat = num(r, 'above90'), res = num(r, 'commit_peak'), resP = num(r, 'commit_peak_pct'), cpu = num(r, 'cpu_avg'), al = num(r, 'alerts');
      const l0 = num(r, 'disk_first'), l1 = num(r, 'disk_last');
      return chiffres([ok(moy) ? chiffre('RAM moyenne', pct(moy), `sur ${duree(observe)} de fonctionnement`, niveauRam(moy)) : '',
        ok(pointe) ? chiffre('Pic de RAM', pct(pointe), plausible(pts) ? jourCourt(pts) + aHeure(pts) : '', niveauRam(pointe)) : '',
        chiffre('RAM saturée', sat > 0 ? duree(sat) : 'jamais', sat > 0 ? `${pct(sat / observe * 100)} du temps` : `à 90${NB}% ou plus`, sat > 0 ? 'attention' : ''),
        res > 0 ? chiffre('Pic de mémoire réservée', goMo(res), ok(resP) ? `${pct(resP)} de la limite` : '', resP >= 90 ? 'critique' : '') : '',
        ok(cpu) ? chiffre('Processeur moyen', pct(cpu), ok(num(r, 'cpu_peak')) ? 'pointe ' + pct(num(r, 'cpu_peak')) : '') : '',
        chiffre('Alertes', nombre(ok(al) ? al : 0), `${pluriel(ok(num(r, 'starts')) ? num(r, 'starts') : 0, 'démarrage')} de Faucon PC`, al > 0 ? 'attention' : ''),
        ok(l0) && ok(l1) ? chiffre('Espace libre sur C:', goMo(l1), `${l1 - l0 >= 0 ? '+' : '−'}${goMo(Math.abs(l1 - l0))} sur la période`) : '']);
    }
    function semaine(r, bilan) {
      const observe = num(r, 'observed');
      const lignes = (Array.isArray(bilan?.lignes) ? bilan.lignes : []).filter((x) => typeof x === 'string');
      if (!(observe > 0) && !lignes.length) return '';
      const d = num(bilan, 'debut'), f = num(bilan, 'fin');
      const compare = num(bilan, 'precedente') > 0 ? 'comparé aux 7 jours d’avant' : 'pas encore de semaine précédente à comparer';
      const corps = (observe > 0 ? casesPeriode(r) : '') + (lignes.length ? `<h4>Bilan de la semaine</h4><p class="note">${e(plausible(d) && plausible(f) ? `Du ${jourLong(d)} au ${jourLong(f)}, ${compare}` : compare.charAt(0).toUpperCase() + compare.slice(1))}</p>
        <ul class="liste">${lignes.map((x) => `<li class="ligne-texte">${e(x)}</li>`).join('')}</ul>` : '');
      return section('La semaine', '7 derniers jours', corps);
    }

    // ---------- Statistiques (Panneaux.Stats) : journée ou période, calendrier, bilan, historique d'une application ----------
    async function chargerStats(relire = true) {
      if (!direct()) return;
      const g = ++st.demande;
      const auj = dateIso(new Date());
      if (st.modeJour) { st.de = minuit(st.jour); const d = new Date(st.de * 1000); d.setDate(d.getDate() + 1); st.a = d.getTime() / 1000; }
      else { st.a = Math.floor(Date.now() / 1000); st.de = st.a - DUREES[st.duree][0]; }
      if (!relire && st.modeJour && st.jour !== auj) return;   // une journée passée ne change plus
      st.erreur = '';
      if (relire) { st.lu = 0; dessinerStats(); }
      try {
        const chemin = st.modeJour ? `/api/stats/day?date=${st.jour}` : `/api/stats/range?from=${Math.floor(st.de)}&to=${Math.floor(st.a)}`;
        const l = await lire(chemin);
        if (g !== st.demande) return;
        st.donnees = l.r; st.forme = l.forme;
        const cles = liste(st.donnees, 'apps').map((x) => txt(x, 'key'));
        if (!st.appli || !cles.includes(st.appli)) { const top = liste(st.donnees, 'top_apps')[0]; st.appli = top && cles.includes(txt(top, 'key')) ? txt(top, 'key') : cles[0] || null; }
        if (!cles.includes(st.comparee)) st.comparee = '';
        st.calendrier = st.bilan = null;
        if (!st.modeJour) {
          try { st.calendrier = (await lire('/api/stats/calendrier?jours=35')).forme; } catch (x) { st.calendrier = null; }
          try { st.bilan = (await lire('/api/stats/bilan')).forme; } catch (x) { st.bilan = null; }
          if (g !== st.demande) return;
        }
        await historiques(g);
      } catch (erreur) {
        if (g === st.demande) { st.erreur = erreur.message; st.lu = Date.now(); dessinerStats(); }
      }
    }
    async function historiques(g) {
      st.histA = st.histB = null;
      const chemin = (cle) => `/api/stats/app?key=${encoder(cle)}&from=${Math.floor(st.de)}&to=${Math.floor(st.a)}`;
      if (st.appli) {
        try { st.histA = (await lire(chemin(st.appli))).r; } catch (x) { st.histA = null; }
        if (st.comparee && st.comparee !== st.appli) { try { st.histB = (await lire(chemin(st.comparee))).r; } catch (x) { st.histB = null; } }
      }
      if (g !== st.demande) return;
      st.lu = Date.now();
      dessinerStats();
    }
    function courbeAppli(d, commun) {
      const s = obj(d, 'summary'), se = obj(d, 'series'), nom = txt(d, 'label') || 'Application', actif = num(s, 'running');
      if (!d.found || !(actif > 0)) return `<h4>${e(nom)}</h4><p class="note">Pas de mesure pour cette application sur cette période.</p>`;
      const t = se.t || [], moy = se.p || [], mx = se.pmax || [];
      const per = { debut: num(d, 'from'), fin: num(d, 'to'), pas: num(d, 'bucket'), serie: { t, ram: moy, ram_max: mx, total: [] },
        resume: ok(commun) ? {} : { ram_peak: num(s, 'peak'), ram_peak_ts: num(s, 'peak_ts') } };
      const x1 = num(d, 'to'), x0 = num(d, 'from');
      return `<h4>${e(nom)}</h4>${courbe(per, [], ok(commun) ? commun * MO : NaN, { seuils: false })}<p class="note">${e(joindre(' · ', ok(num(s, 'avg')) ? 'moyenne quand active ' + goMo(num(s, 'avg')) : '',
        ok(num(s, 'peak')) ? `pic ${goMo(num(s, 'peak'))}${plausible(num(s, 'peak_ts')) ? aHeure(num(s, 'peak_ts')) + (x1 - x0 > 86400 ? ' le ' + jourCourt(num(s, 'peak_ts')) : '') : ''}` : '',
        ok(num(s, 'cpu_avg')) ? 'processeur ' + pct(num(s, 'cpu_avg')) : '', 'active ' + duree(actif)))}</p>`;
    }
    function comparaison(x, y) {
      const sx = obj(x, 'summary'), sy = obj(y, 'summary');
      const l = [['Moyenne quand active', goMo(num(sx, 'avg')), goMo(num(sy, 'avg'))], ['Pic', goMo(num(sx, 'peak')), goMo(num(sy, 'peak'))],
        ['Processeur moyen', pct(num(sx, 'cpu_avg')), pct(num(sy, 'cpu_avg'))], ['Temps actif', duree(num(sx, 'running')), duree(num(sy, 'running'))]];
      return `<h4>Comparaison</h4><table class="tableau"><thead><tr><th scope="col"></th><th scope="col">${e(txt(x, 'label'))}</th><th scope="col">${e(txt(y, 'label'))}</th></tr></thead>
        <tbody>${l.map(([a, b, c]) => `<tr><th scope="row">${e(a)}</th><td>${e(b)}</td><td>${e(c)}</td></tr>`).join('')}</tbody></table>`;
    }
    function calendrier(cal) {
      const jours = liste(cal, 'jours');
      if (!jours.length) return '';
      const auj = dateIso(new Date()), d0 = new Date(minuit(txt(jours[0], 'date')) * 1000);
      const cases = Array.from({ length: (d0.getDay() + 6) % 7 }, () => '<span></span>');
      jours.forEach((j, i) => {
        const date = txt(j, 'date'), d = new Date(minuit(date) * 1000), ram = num(j, 'ram'), sat = num(j, 'saturee'), al = num(j, 'alertes');
        const vu = num(j, 'mesure') > 0, niv = !vu ? 'vide' : ram >= 90 ? 'critique' : ram >= 85 ? 'attention' : 'ok';
        const lib = `${jourLong(d.getTime() / 1000)}${date === auj ? ', aujourd’hui' : ''}${vu ? ` : RAM moyenne ${pct(ram)}${sat > 0 ? ', saturée ' + duree(sat) : ''}${al > 0 ? `, ${nombre(al)} alerte${al > 1 ? 's' : ''}` : ''}` : ' : pas de mesure'}`;
        cases.push(`<button type="button" class="jour-cal" data-a="jourCal" data-date="${e(date)}" data-niveau="${niv}"${date === auj ? ' aria-current="date"' : ''} aria-label="${e(lib)}" title="${e(lib)}">${d.getDate()}${i === 0 || d.getDate() === 1 ? `<small>${MOIS_COURTS[d.getMonth()]}</small>` : ''}</button>`);
      });
      return section('Les 5 dernières semaines', '', `<p class="note">Couleur selon la RAM moyenne du jour (ocre à 85${NB}%, rouge à 90${NB}%) ; touchez un jour pour l’ouvrir.</p>
        <div class="calendrier-poste"><span>lun.</span><span>mar.</span><span>mer.</span><span>jeu.</span><span>ven.</span><span>sam.</span><span>dim.</span>${cases.join('')}</div>`);
    }
    function heureParHeure(j) {
      const h = liste(j, 'heures');
      if (!h.length) return '';
      return section('Heure par heure', '', `<p class="note">RAM moyenne de chaque heure ; la barre passe à l’ocre à 85${NB}% et au rouge à 90${NB}%.</p><ul class="liste heures">${h.map((x) => {
        const ram = num(x, 'ram'), sat = num(x, 'saturee'), noms = liste(x, 'applis').map((a) => txt(a, 'nom')).filter(Boolean);
        return `<li class="heure-ligne"><span class="titre-ligne">${num(x, 'h')}${NB}h</span><span>${ok(ram) ? barre(ram / 100, niveauRam(ram)) : ''}<span class="sous">${e(joindre(' · ', ok(ram) ? 'RAM ' + pct(ram) : '', ok(num(x, 'pointe')) ? 'pointe ' + pct(num(x, 'pointe')) : '', ok(num(x, 'cpu')) ? 'processeur ' + pct(num(x, 'cpu')) : '', sat > 0 ? 'saturée ' + duree(sat) : ''))}</span>${noms.length ? `<span class="sous discret">${e(noms.join(', '))}</span>` : ''}</span></li>`;
      }).join('')}</ul>`);
    }
    function dessinerStats() {
      if (!direct()) { contenu.innerHTML = sansDirect('Les statistiques'); return; }
      const auj = dateIso(new Date());
      const titreJour = st.jour === auj ? 'Aujourd’hui' : jourLong(minuit(st.jour));
      let corps = `<section class="bloc"><div class="actions-ligne poste-choix">${bouton('Journée', 'modeJour', ` aria-pressed="${st.modeJour}"`)}${bouton('Période', 'modePeriode', ` aria-pressed="${!st.modeJour}"`)}
        <span class="espace"></span>${bouton('Exporter en CSV', 'csv')}</div>
        ${st.modeJour ? `<div class="actions-ligne poste-nav">${bouton('‹ Veille', 'veille', ' aria-label="Jour précédent"')}<span class="titre-ligne">${e(titreJour)}</span>${bouton('Lendemain ›', 'lendemain', ` aria-label="Jour suivant"${st.jour >= auj ? ' disabled' : ''}`)}</div>`
          : `<div class="actions-ligne poste-choix">${DUREES.map(([, n], i) => bouton(n, 'duree', ` data-i="${i}" aria-pressed="${i === st.duree}" aria-label="Période de ${n}"`)).join('')}</div>`}
        <p class="sous">${e(!st.lu ? 'Lecture des statistiques...' : st.erreur ? st.erreur : st.modeJour ? (st.jour === auj ? `Relevé à ${heure(st.lu / 1000)}` : 'Journée terminée') : `Du ${jourCourt(st.de)}${aHeure(st.de)} au ${jourCourt(st.a)}${aHeure(st.a)}`)}</p>${retour()}</section>`;
      if (st.lu && !st.erreur && st.forme) {
        const vide = `<section class="bloc"><p class="resume">Pas encore de mesures ${st.modeJour ? 'pour cette journée' : 'sur cette période'}</p><p class="note">${plausible(num(st.donnees, 'first_ts')) ? e(`Faucon PC enregistre une mesure par minute depuis le ${jourLong(num(st.donnees, 'first_ts'))} à ${heure(num(st.donnees, 'first_ts'))}. Les statistiques se remplissent tant que le PC est allumé.`) : 'Faucon PC vient de commencer à enregistrer : les premières courbes apparaissent après quelques minutes.'}</p></section>`;
        if (st.modeJour) {
          const j = journee(st.forme, num(st.donnees, 'first_ts'), NaN);
          corps += j ? section('La journée', titreJour, j) + heureParHeure(st.forme) : vide;
        } else {
          const r = obj(st.forme, 'resume');
          const per = num(r, 'observed') > 0 ? section('Période', `${DUREES[st.duree][1]} jusqu’à maintenant`, casesPeriode(r) + courbe(st.forme)) : vide;
          corps += per + (st.calendrier ? calendrier(st.calendrier) : '') + (st.bilan ? semaine(obj(st.bilan, 'resume'), obj(st.bilan, 'bilan')) : '');
        }
        const apps = liste(st.donnees, 'apps');
        if (apps.length && st.appli) {
          const nomA = (x) => (txt(x, 'project') ? `${txt(x, 'label')} · ${txt(x, 'project')}` : txt(x, 'label'));
          const options = (choisi, vide2) => (vide2 ? `<option value=""${!choisi ? ' selected' : ''}>Pas de comparaison</option>` : '') + apps.map((x) => `<option value="${e(txt(x, 'key'))}"${txt(x, 'key') === choisi ? ' selected' : ''}>${e(nomA(x))}</option>`).join('');
          const deuxA = st.histA && st.histB;
          const commun = deuxA ? Math.max(num(obj(st.histA, 'summary'), 'peak') || 0, num(obj(st.histB, 'summary'), 'peak') || 0) : NaN;
          corps += section('Historique d’une application', '', `<p class="note">Sur la même ${st.modeJour ? 'journée' : 'période'} ; choisissez une deuxième application pour comparer.</p>
            <label class="champ-poste"><span>Application suivie</span><select data-choix="appli">${options(st.appli, false)}</select></label>
            <label class="champ-poste"><span>Application comparée</span><select data-choix="comparee">${options(st.comparee, true)}</select></label>
            ${st.histA ? courbeAppli(st.histA, commun) : ''}${deuxA ? courbeAppli(st.histB, commun) + comparaison(st.histA, st.histB) : ''}`);
        }
      }
      contenu.innerHTML = corps;
    }

    // ---------- Traitements (Panneaux.Traitements) : la file du PC ----------
    async function chargerFile() {
      if (!direct()) return;
      try {
        const [{ r }, et] = await Promise.all([lire('/api/file'), lire('/etat').catch(() => null)]);
        file.donnees = r;
        if (et) { ajoutPermis = Boolean(et.r.ajouter_traitement); suspension = num(et.r, 'alertes_suspendues_jusqua') || null; }
      } catch (erreur) { file.donnees = { erreur: erreur.message }; }
      const sig = JSON.stringify([file.donnees, ajoutPermis, [...file.journaux]]);
      if (sig !== file.signature && vue === 'traitements' && !racine.querySelector('[data-arme=true]') && !contenu.contains(document.activeElement)) { file.signature = sig; dessinerFile(); }
    }
    function job(j) {
      const id = txt(j, 'id'), s = txt(j, 'status'), n = txt(j, 'name'), nom = !n || n === 'Traitement sans nom' ? `Traitement sans nom (${id})` : n;
      const cree = num(j, 'created'), debut = num(j, 'started'), fin = num(j, 'ended');
      const quand = (ts) => `${jourCourt(ts)}${aHeure(ts)}`;
      let m = '';
      if (s === 'en_cours') m = `démarré le ${quand(debut)} · depuis ${duree(maintenantS() - debut)}`;
      else if (s === 'attente') { const mode = txt(j, 'mode') || 'asap'; m = `ajouté le ${quand(cree)} · ${mode === 'nuit' ? 'attend la nuit' : mode === 'force' ? 'va démarrer dès que la file est libre' : 'attend que la mémoire le permette'}`; }
      else if (fin > 0) m = `${(LIBELLES_ETAT_FILE[s] || s).toLowerCase()} le ${quand(fin)}${debut > 0 ? ' · durée ' + duree(fin - debut) : ''}`;
      if (txt(j, 'detail')) m += (m ? ' · ' : '') + txt(j, 'detail');
      const a = ` data-id="${e(id)}" data-nom="${e(nom)}"`;
      const bs = [];
      if (s === 'attente') bs.push(bouton('Lancer maintenant', 'fileAction', a + ' data-action="lancer_maintenant"'), bouton('Monter', 'fileAction', a + ' data-action="monter"'), bouton('Descendre', 'fileAction', a + ' data-action="descendre"'), bouton('Annuler', 'fileAction', a + ' data-action="annuler"'));
      else if (s === 'en_cours') bs.push(bouton('Arrêter', 'fileAction', a + ' data-action="arreter"'));
      else if (s === 'annule') bs.push(bouton('Remettre en file', 'fileAction', a + ' data-action="relancer"'));
      else if (s === 'termine' || s === 'echec') bs.push(bouton('Relancer', 'fileAction', a + ' data-action="relancer"'));
      if (s !== 'attente') bs.push(bouton(file.journaux.has(id) ? 'Masquer le journal' : 'Journal', 'journal', a));
      const niv = s === 'echec' ? 'critique' : s === 'en_cours' ? 'en-cours' : s === 'termine' ? 'ok' : '';
      const jl = file.journaux.get(id);
      return `<li class="groupe" data-zone><div class="groupe-tete"><span class="titre-ligne">${e(nom)}</span><span class="poste-mot" data-niveau="${niv}">${point(niv)}${e(LIBELLES_ETAT_FILE[s] || s)}</span></div>
        ${m ? `<span class="sous">${e(m)}</span>` : ''}<div class="actions-ligne">${bs.join('')}</div>${jl !== undefined ? `<pre class="journal-poste">${e(jl || '(journal vide pour l’instant)')}</pre>` : ''}${retour()}</li>`;
    }
    function dessinerFile() {
      if (!direct()) { contenu.innerHTML = sansDirect('La file des traitements'); return; }
      const d = file.donnees;
      if (!d) { contenu.innerHTML = '<section class="bloc"><p class="sous">Lecture de la file...</p></section>'; return; }
      if (d.erreur) { contenu.innerHTML = `<section class="bloc"><p class="sous" data-niveau="attention">${e(d.erreur)}</p></section>`; return; }
      const s = obj(d, 'settings'), seuil = ok(num(s, 'ram_max_pct')) ? num(s, 'ram_max_pct') : 75;
      const tous = liste(d, 'jobs');
      const jobs = [...tous.filter((j) => j.status === 'en_cours'), ...tous.filter((j) => j.status === 'attente'), ...tous.filter((j) => j.status !== 'en_cours' && j.status !== 'attente').reverse()];
      const heures = (choisi) => Array.from({ length: 24 }, (_, h) => `<option value="${h}"${h === choisi ? ' selected' : ''}>${h}${NB}h</option>`).join('');
      const nuitDe = ((ok(num(s, 'night_from')) ? num(s, 'night_from') : 22) % 24 + 24) % 24, nuitA = ((ok(num(s, 'night_to')) ? num(s, 'night_to') : 7) % 24 + 24) % 24;
      contenu.innerHTML = `<section class="bloc"><h3>File des traitements</h3><p class="sous">${e(`Mémoire ${nombre(num(d, 'ram_pct') || 0)}${NB}% · ${d.can_start_now ? 'la mémoire permet de lancer un traitement' : `trop chargée pour démarrer (seuil ${seuil}${NB}%)`}${d.night_now ? ' · c’est la nuit' : ''}`)}</p>
        ${jobs.length ? `<ul class="liste groupes">${jobs.map(job).join('')}</ul>` : '<p class="note">La file est vide.</p>'}</section>
        ${ajoutPermis ? `<section class="bloc" data-zone><h3>Ajouter un traitement</h3>
          <label class="champ-poste"><span>Commande à lancer sur le PC</span><input type="text" data-champ="commande" autocomplete="off" spellcheck="false"></label>
          <label class="champ-poste"><span>Dossier de travail (facultatif)</span><input type="text" data-champ="dossier" autocomplete="off" spellcheck="false"></label>
          <label class="champ-poste"><span>Nom (facultatif)</span><input type="text" data-champ="nom" autocomplete="off"></label>
          <label class="champ-poste"><span>Quand</span><select data-champ="mode"><option value="asap">Dès que la mémoire le permet</option><option value="nuit">La nuit</option></select></label>
          <div class="actions-ligne">${bouton('Ajouter à la file', 'ajouter', '', 'bouton principal')}</div>${retour()}</section>` : ''}
        <section class="bloc" data-zone><h3>Réglages de la file</h3>
          <label class="curseur"><span class="curseur-nom">Démarrer un traitement si la mémoire est sous</span><input type="range" min="30" max="95" value="${Math.max(30, Math.min(95, seuil))}" data-champ="ram"><output>${Math.max(30, Math.min(95, seuil))}${NB}%</output></label>
          <div class="actions-ligne poste-nuit"><span>Nuit de</span><select data-champ="nuitDe" aria-label="Début de la nuit">${heures(nuitDe)}</select><span>à</span><select data-champ="nuitA" aria-label="Fin de la nuit">${heures(nuitA)}</select></div>
          <div class="actions-ligne">${bouton('Enregistrer les réglages', 'reglagesFile')}</div>${retour()}</section>`;
    }

    // ---------- Nettoyage (Panneaux.Nettoyage) : analyse, catégories cochées, corbeille du PC ----------
    async function chargerNettoyage() {
      if (!direct()) return;
      try { net.donnees = (await lire('/api/nettoyage')).r; } catch (erreur) { net.donnees = { erreur: erreur.message }; }
      const sig = JSON.stringify([net.donnees?.result?.time, net.donnees?.progress, net.donnees?.erreur]);
      if (sig !== net.signature && vue === 'nettoyage' && !racine.querySelector('[data-arme=true]')) { net.signature = sig; dessinerNettoyage(); }
    }
    function elements(cat) {
      const r = net.donnees?.result;
      if (!r) return [];
      if (cat !== 'dupes') return liste(r, cat);
      const l = [];
      for (const d of liste(r, 'dupes')) for (const c of (Array.isArray(d.copies) ? d.copies : [])) if (typeof c === 'string') l.push({ path: c, size: num(d, 'size'), keep: txt(d, 'keep') });
      return l;
    }
    const age = (j) => (j < 1 ? 'aujourd’hui' : j < 60 ? j + NB + 'j' : j < 730 ? Math.round(j / 30) + NB + 'mois' : nombre(j / 365, 1) + NB + 'ans');
    function totalChoisi() { let t = 0; for (const v of net.choix.values()) t += v || 0; return t; }
    function dessinerNettoyage() {
      if (!direct()) { contenu.innerHTML = sansDirect('Le nettoyage'); return; }
      const d = net.donnees;
      if (!d) { contenu.innerHTML = '<section class="bloc"><p class="sous">Lecture de la dernière analyse...</p></section>'; return; }
      if (d.erreur) { contenu.innerHTML = `<section class="bloc"><p class="sous" data-niveau="attention">${e(d.erreur)}</p></section>`; return; }
      const p = obj(d, 'progress'), cours = Boolean(p.running), r = d.result && typeof d.result === 'object' ? d.result : null;
      // une coche ne survit pas à un élément disparu de l'analyse
      const presents = new Set(CATEGORIES.flatMap(([c]) => elements(c).map((x) => x.path)));
      for (const k of [...net.choix.keys()]) if (!presents.has(k)) net.choix.delete(k);
      let corps = `<section class="bloc" data-zone><h3>Nettoyage</h3><p class="sous">${e(cours ? `Analyse en cours... ${nombre(num(p, 'files') || 0)} fichiers` : r ? `Analysé le ${jourCourt(num(r, 'time'))}${aHeure(num(r, 'time'))}` : 'Pas encore analysé')}</p>
        <div class="actions-ligne">${bouton(r ? 'Analyser à nouveau' : 'Analyser maintenant', 'analyser', cours ? ' disabled' : '', 'bouton principal')}</div>${retour()}</section>`;
      if (!r && !cours) corps += '<section class="bloc"><p class="note">Lancez la première analyse : elle parcourt Documents, Bureau, Téléchargements, Vidéos, Images et Musique en arrière-plan (2 à 5 minutes), sans ralentir le PC.</p></section>';
      if (r) {
        corps += CATEGORIES.map(([cle, titre, aide]) => {
          const l = elements(cle), total = l.reduce((t, x) => t + (num(x, 'size') || 0), 0);
          const items = l.map((x) => {
            const chemin = txt(x, 'path'), i = Math.max(chemin.lastIndexOf('\\'), chemin.lastIndexOf('/')), nom = i >= 0 ? chemin.slice(i + 1) : chemin, dossier = i > 0 ? chemin.slice(0, i) : '';
            let titreX = nom, metaX = '';
            if (cle === 'regen') { titreX = `${txt(x, 'project')} › ${nom}`; const inconnu = !ok(num(x, 'idle_days')), j = num(x, 'idle_days'); metaX = joindre(' · ', inconnu ? '' : j <= 7 ? 'utilisé il y a ' + age(j) : 'inactif depuis ' + age(j), 'se régénère avec ' + txt(x, 'regen')); }
            else if (cle === 'dupes') metaX = `${dossier} · copie de ${txt(x, 'keep')}`;
            else metaX = `${dossier} · modifié il y a ${age(num(x, 'age_days') || 0)}`;
            return `<li class="nettoyage-ligne"><label><input type="checkbox" data-chemin="${e(chemin)}" data-taille="${num(x, 'size') || 0}"${net.choix.has(chemin) ? ' checked' : ''}><span class="texte"><span class="titre-ligne">${e(titreX)}</span><span class="sous">${e(metaX)}</span></span><span class="valeur">${e(taille(num(x, 'size')))}</span></label></li>`;
          }).join('');
          return `<details class="repli bloc" data-categorie="${cle}"${net.ouverts.has(cle) ? ' open' : ''}><summary>${e(titre)} <span class="sous">${l.length} · ${e(taille(total))}</span></summary>
            <p class="note">${e(aide)}</p>${l.length ? `<div class="actions-ligne">${bouton('Tout cocher', 'toutCocher', ` data-cat="${cle}"`)}</div><ul class="liste">${items}</ul>` : '<p class="note">Rien à signaler.</p>'}</details>`;
        }).join('');
        const n = net.choix.size;
        corps += `<section class="bloc nettoyage-choix" data-zone><p class="titre-ligne" data-selection>${n} élément${n > 1 ? 's' : ''} sélectionné${n > 1 ? 's' : ''} · ${e(taille(totalChoisi()))}</p>
          <div class="actions-ligne">${bouton('Envoyer à la corbeille', 'supprimer', n ? '' : ' disabled', 'bouton principal')}${bouton('Tout décocher', 'decocher', n ? '' : ' disabled')}</div>${retour()}</section>`;
      }
      contenu.innerHTML = corps;
    }

    // ---------- Réglages du PC (Panneaux.Reglages) et liaison ----------
    const COUPURES = {
      alerts: 'Désactiver les alertes du PC ? Faucon PC ne notifiera plus le PC quand la mémoire ou le disque deviennent critiques, et ce téléphone ne préviendra plus d’une saturation.',
      autostart: 'Ne plus lancer Faucon PC au démarrage de Windows ? Après un redémarrage, ce téléphone ne verra plus le PC tant que Faucon PC n’aura pas été ouvert.',
      watchdog: 'Désactiver la relance automatique ? Si Faucon PC s’arrête, il ne repartira plus tout seul.' };
    const LIBELLES_REGLAGES = { alerts: ['Notifications d’alerte sur le PC', 'Alertes activées.', 'Alertes désactivées.'],
      autostart: ['Lancer Faucon PC au démarrage de Windows', 'Faucon PC se lancera à chaque démarrage de Windows.', 'Faucon PC ne se lancera plus au démarrage.'],
      open_at_boot: ['Ouvrir la fenêtre au démarrage', 'La fenêtre s’ouvrira au démarrage.', 'Au démarrage, Faucon PC veillera en arrière-plan sans ouvrir de fenêtre.'],
      watchdog: ['Relance automatique', 'Faucon PC sera relancé automatiquement s’il s’arrête (sauf si on le quitte).', 'Relance automatique désactivée.'] };
    const interrupteur = (libelle, a, actif, attrs = '') => `<button type="button" class="interrupteur" role="switch" aria-checked="${actif}" data-a="${a}"${attrs}><span class="interrupteur-texte">${e(libelle)}</span><span class="interrupteur-piste" aria-hidden="true"><i></i></span></button>`;
    async function chargerEtatPc() {
      if (!direct()) return;
      try { const { r } = await lire('/etat'); suspension = num(r, 'alertes_suspendues_jusqua') || null; ajoutPermis = Boolean(r.ajouter_traitement); }
      catch (x) { /* l'état reste celui connu */ }
      if (vue === 'reglages' && !racine.querySelector('[data-arme=true]')) dessinerReglages();
      dessinerTete();
    }
    // seuils propres à la passerelle (enregistrés sur le PC) : ce téléphone prévient quand une mesure les dépasse deux relevés de suite
    function seuilsTelephone() {
      if (cmd.erreur === 'ancienne') return `<p class="note">${e(ANCIENNE)}</p>`;
      const s = obj(cmd.etat, 'seuils');
      if (!cmd.etat) return `<p class="note">${cmd.erreur ? e(cmd.erreur) : 'Lecture des seuils du téléphone...'}</p>`;
      return `<h4>Seuils d’alerte de Williams</h4>${[['processeur', 'Processeur'], ['memoire', 'Mémoire'], ['stockage', 'Disque le plus plein']].map(([c, n]) => curseur(n, num(s, c), 50, 99, `data-seuil="${c}"`)).join('')}
        <p class="note">Enregistrés sur le PC. Ce téléphone prévient quand une mesure du PC reste au-dessus de son seuil deux relevés de suite (un relevé toutes les 2${NB}min), tant que la connexion permanente est allumée et que les alertes du PC sont actives.</p>${retour()}`;
    }
    function dessinerReglages() {
      const p = poste(), l = p.liaison || {}, enDirect = direct(p);
      let reg = p.reglages && typeof p.reglages === 'object' ? { ...p.reglages } : null;
      for (const [c, v] of surcharge) { if (Date.now() - v.ts > 15000 || (reg && reg[c] === v.oui)) surcharge.delete(c); else if (reg) reg[c] = v.oui; }
      let permanent = Boolean(l.permanent);
      const pc = enDirect && reg ? `<section class="bloc" data-zone><h3>Alertes</h3>${interrupteur(LIBELLES_REGLAGES.alerts[0], 'reglage', Boolean(reg.alerts), ' data-cle="alerts"')}
          <p class="sous">${suspension && suspension * 1000 > Date.now() ? e(`Alertes suspendues jusqu’à ${heure(suspension)}.`) : ''}</p>
          <div class="actions-ligne">${suspension && suspension * 1000 > Date.now() ? bouton('Réactiver maintenant', 'reprendre') : bouton('Suspendre les alertes 1 h', 'suspendre')}</div>
          <p class="note">Ce téléphone prévient aussi d’une saturation prévue, tant que les alertes du PC sont actives et que la connexion permanente est allumée.</p>${retour()}</section>
        <section class="bloc" data-zone><h3>Démarrage</h3>${['autostart', 'open_at_boot', 'watchdog'].map((c) => interrupteur(LIBELLES_REGLAGES[c][0], 'reglage', Boolean(reg[c]), ` data-cle="${c}"`)).join('')}${retour()}</section>
        <section class="bloc" data-zone><h3>Seuils</h3><p class="note">Faucon PC alerte quand la mémoire réservée atteint 90${NB}% de sa limite, ou quand il reste moins de 6${NB}% de RAM libre sous forte pression, trois relevés de suite ; quand il prévoit une saturation dans le quart d’heure ; et quand il reste moins de 10${NB}Go libres sur C:. Ces seuils sont fixés par Faucon PC : il ne permet pas de les changer.</p>
          ${seuilsTelephone()}
          <p class="note">Le seuil de mémoire qui retient les traitements de la file, lui, se règle dans Traitements.</p><div class="actions-ligne">${bouton('Ouvrir les réglages de la file', 'versFile')}</div></section>`
        : `<section class="bloc"><h3>Réglages du PC</h3><p class="note">${enDirect ? 'Lecture des réglages...' : 'Les réglages de Faucon PC (alertes, démarrage, relance) se changent d’ici quand le poste est lié en direct.'}</p></section>`;
      const etape = l.etape ? `<p class="sous"${/refuse|Pas de réponse|pas pu/.test(l.etape) ? ' data-niveau="attention"' : ''}>${e(l.etape)}</p>` : '';
      contenu.innerHTML = `<div class="poste-grille"><div class="poste-colonne">${pc}</div><div class="poste-colonne">
        <section class="bloc" data-zone><h3>Liaison directe</h3><p class="resume">${e(l.appaire ? (l.repond ? `Liée à ${l.nom || 'ce poste'}, le poste répond${l.detail ? ' (' + l.detail + ')' : ''}.` : `Liée à ${l.nom || 'ce poste'}, qui ne répond pas pour le moment.`) : 'Aucun poste lié par Tailscale.')}</p>${etape}
          <p class="note">La demande de liaison passe par la conversation : Williams envoie « faucon lien », le poste répond avec un code, et la liaison se fait d’elle-même.</p>
          <div class="actions-ligne">${l.appaire ? bouton('Oublier ce poste', 'oublierPoste') : bouton('Lier ce poste', 'lierPoste', l.attente ? ' disabled' : '', 'bouton principal')}</div>${retour()}</section>
        <section class="bloc" data-zone><h3>Ce téléphone</h3>${interrupteur('Rester connecté pour les notifications', 'permanent', permanent)}
          <p class="note">Garde la liaison ouverte en arrière-plan : les messages et les alertes du poste arrivent même application fermée.</p>${retour()}</section></div></div>`;
    }
    const sansDirect = (quoi) => `<section class="bloc" data-zone><p class="resume">${e(quoi)} se pilotent par la liaison directe avec le poste.</p><p class="note">${lie() ? 'Le poste lié ne répond pas pour le moment : la vue revient dès qu’il répond.' : 'Liez le poste (Williams envoie « faucon lien » dans la conversation), et cette vue se remplit.'}</p>
      ${lie() ? '' : `<div class="actions-ligne">${bouton('Lier ce poste', 'lierPoste', poste().liaison?.attente ? ' disabled' : '', 'bouton principal')}</div>`}${retour()}</section>`;

    // ---------- dessin, vues et minuteries ----------
    function dessiner() {
      dessinerTete();
      if (vue === 'releve') dessinerReleve();
      else if (vue === 'traitements') dessinerFile();
      else if (vue === 'nettoyage') dessinerNettoyage();
      else if (vue === 'stats') dessinerStats();
      else dessinerReglages();
    }
    // nouveau relevé : l'en-tête suit toujours ; le corps attend qu'aucune confirmation ne soit armée
    function actualiser() {
      if (!ouvert) return;
      dessinerTete();
      if (vue !== 'releve' && vue !== 'reglages') return;
      if (racine.querySelector('[data-arme=true]') || (contenu.contains(document.activeElement) && document.activeElement.tagName === 'INPUT' && document.activeElement.type !== 'checkbox')) {
        clearTimeout(retarde); retarde = setTimeout(actualiser, 4300); return;
      }
      if (vue === 'releve') dessinerReleve(); else dessinerReglages();
    }
    function sonder() {
      if (!ouvert || document.hidden) return;
      if (vue === 'traitements') chargerFile();
      else if (vue === 'nettoyage') chargerNettoyage();
      else if (vue === 'stats' && !(contenu.contains(document.activeElement) && document.activeElement.tagName === 'SELECT')) chargerStats(false);
      else if (vue === 'reglages') chargerEtatPc();
    }
    function choisirVue(c) {
      vue = c;
      for (const b of racine.querySelectorAll('.poste-vue')) b.setAttribute('aria-pressed', String(b.dataset.vue === c));
      if (glisseVues) glisseVues.placer();
      barreVues.querySelector(`[data-vue="${c}"]`)?.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'smooth' });   // au centre : jamais sous le fondu du bord
      clearInterval(minuterie); minuterie = 0;
      dessiner();
      if (c === 'traitements') { file.signature = ''; chargerFile(); }
      if (c === 'nettoyage') { net.signature = ''; chargerNettoyage(); }
      if (c === 'stats') chargerStats(true);
      if (c === 'reglages') { chargerEtatPc(); chargerCommandes(false); }
      if (c === 'releve') chargerCommandes(true);
      if (POLLS[c]) minuterie = setInterval(sonder, POLLS[c]);
    }

    // ---------- gestes ----------
    const groupeDe = (cle) => liste(poste().pc, 'groupes').find((g) => txt(g, 'cle') === cle);
    async function actionGroupe(kind, cle, nom, b, force = false) {
      const zone = retourDe(b);
      const corps = { kind, key: cle };
      if (force) corps.force = true;
      const res = await agir('/api/action', corps, 'Fait.', zone);
      if (res && res.code === 200 && res.r.needs_force) {
        forcer = { cle, kind, nom };
        dessinerReleve();
        dire(`${messageDe(200, { message: res.r.message }, `${nom} ne se ferme pas seul.`)} Forcer l’arrêt le ferme sans lui laisser le temps d’enregistrer.`);
      } else if (force || (forcer && forcer.cle === cle)) forcer = null;
    }
    async function piste(b) {
      const k = liste(poste().pc, 'conseils')[Number(b.dataset.i)], a = liste(k, 'actions_direct')[Number(b.dataset.j)];
      if (!a) return;
      const zone = retourDe(b), kind = txt(a, 'kind');
      if (kind === 'details' || kind === 'stop' || kind === 'restart') {
        const g = groupeDe(txt(a, 'key'));
        if (!g) { signaler(zone, 'Cette application ne tourne plus.'); return; }
        if (kind !== 'details' && !g.arretable) { signaler(zone, `Faucon PC n’arrête pas ${txt(g, 'nom')} depuis le téléphone.`); return; }
        if (kind === 'details') { await detail(txt(g, 'cle'), txt(g, 'nom'), zone); return; }
        if (!confirmer(b, zone, `${kind === 'stop' ? 'Arrêter' : 'Relancer'} ${txt(g, 'nom') || 'ce programme'} ? Ce qui n’est pas enregistré peut être perdu.`)) return;
        await actionGroupe(kind, txt(g, 'cle'), txt(g, 'nom'), b);
      } else if (kind === 'empty_temp') {
        if (!confirmer(b, zone, 'Vider les fichiers temporaires du PC ? Faucon PC supprime ceux de plus de 24 h, et laisse ceux qu’une application utilise encore.')) return;
        await agir('/api/action', { kind: 'empty_temp' }, 'Fait.', zone);
      } else if (kind === 'empty_bin') await viderCorbeille(b, zone);
      else if (kind === 'run' && txt(a, 'cmd') === 'wsl_shutdown') {
        if (!confirmer(b, zone, 'Éteindre WSL sur le PC ? Toutes les distributions Linux et Docker s’arrêtent ; elles redémarreront à la prochaine utilisation.')) return;
        await agir('/api/action', { kind: 'run', cmd: 'wsl_shutdown' }, 'Fait.', zone);
      } else if (kind === 'rescan') await agir('/api/action', { kind: 'rescan' }, 'Analyse du disque relancée.', zone);
    }
    async function viderCorbeille(b, zone) {
      const cb = obj(obj(poste().pc, 'disques'), 'corbeille'), n = num(cb, 'elements') || 0, t = num(cb, 'taille');
      if (!confirmer(b, zone, `Vider la corbeille du PC ? ${n > 0 ? `${pluriel(n, 'élément')}${ok(t) ? ` (${taille(t)})` : ''} seront supprimés définitivement.` : 'Tout son contenu sera supprimé définitivement.'} Impossible d’annuler.`)) return;
      await agir('/api/action', { kind: 'empty_bin' }, 'Corbeille vidée.', zone);
    }
    async function detail(cle, nom, zone) {
      if (detailGroupe.has(cle)) { detailGroupe.delete(cle); dessinerReleve(); return; }
      if (zone) zone.textContent = 'Lecture du détail...';
      try {
        const { r } = await lire(`/api/group?key=${encoder(cle)}`);
        const procs = liste(r, 'processes');
        const l = procs.slice(0, 40).map((p) => ligneSimple(`${txt(p, 'name')}, processus ${nombre(num(p, 'pid'))}`, go(num(p, 'private')), num(p, 'cpu') >= 1 ? `${nombre(num(p, 'cpu'), 1)}${NB}% du processeur` : '')).join('');
        detailGroupe.set(cle, procs.length ? `<ul class="liste">${l}</ul>${procs.length > 40 ? `<p class="note">${procs.length - 40} autres processus</p>` : ''}` : '<p class="note">Aucun processus.</p>');
        dessinerReleve();
      } catch (erreur) { signaler(zone, erreur.message === 'introuvable' ? `${nom} ne tourne plus.` : `Détail indisponible : ${erreur.message}`); }
    }
    racine.addEventListener('click', async (ev) => {
      const v = ev.target.closest('.poste-vue');
      if (v) { choisirVue(v.dataset.vue); return; }
      const b = ev.target.closest('[data-a]');
      if (!b || b.disabled) return;
      const a = b.dataset.a, zone = retourDe(b);
      try {
        if (a === 'rafraichir') {
          if (direct()) { SOURCE.actualiserPoste(); signaler(zone, 'Relevé demandé au poste.'); }
          else { SOURCE.demanderReleve(); dessinerTete(); }
        } else if (a === 'exporter') { SOURCE.exporter(); signaler(zone, 'Choisissez où enregistrer le relevé JSON.'); }
        else if (a === 'reprendre') {
          const r = await agir('/alertes/reprendre', {}, 'Alertes du PC réactivées.', null);
          if (r && r.code === 200) { suspension = null; dessiner(); }
        } else if (a === 'detail') await detail(b.dataset.cle, b.dataset.nom, zone);
        else if (a === 'stop' || a === 'restart') {
          const g = groupeDe(b.dataset.cle);
          const qui = `${b.dataset.nom}${g && num(g, 'processus') > 1 ? ` (${nombre(num(g, 'processus'))} processus, ${go(num(g, 'privee'))})` : ''}`;
          if (!confirmer(b, zone, a === 'stop' ? `Arrêter ${qui} ? Le programme se ferme sur le PC ; ce qui n’est pas enregistré peut être perdu.` : `Relancer ${qui} ? Faucon PC l’arrête puis le relance avec la même commande ; ce qui n’est pas enregistré peut être perdu.`)) return;
          await actionGroupe(a, b.dataset.cle, b.dataset.nom, b);
        } else if (a === 'forcer') {
          if (!confirmer(b, zone, `Forcer l’arrêt de ${b.dataset.nom} ? Il se ferme sans enregistrer.`)) return;
          await actionGroupe(forcer?.kind || 'stop', b.dataset.cle, b.dataset.nom, b, true);
        } else if (a === 'focus' || a === 'discard' || a === 'close') {
          const titre = b.dataset.titre;
          if (a === 'discard' && !confirmer(b, zone, `Mettre en veille « ${titre} » ? Il se décharge de la mémoire du PC et se recharge quand on l’affiche.`)) return;
          if (a === 'close' && !confirmer(b, zone, `Fermer « ${titre} » dans Edge, sur le PC ?`)) return;
          await agir('/api/chrome/commande', { action: a, tabId: Number(b.dataset.id) }, 'Demande transmise à Edge.', zone);
        } else if (a === 'inactifs') {
          const ed = obj(poste().pc, 'edge'), l = liste(ed, 'onglets'), limite = Date.now() - 30 * 60000;
          const vises = l.filter((t) => !t.active && !t.pinned && !t.audible && !t.discarded && txt(t, 'status') !== 'unloaded' && ok(num(t, 'lastAccessed')) && num(t, 'lastAccessed') <= limite).length;
          const partiel = num(ed, 'nb_onglets') > l.length ? ` parmi les ${l.length} lus` : '';
          if (!confirmer(b, zone, `Mettre en veille les onglets inactifs ? Edge décharge ceux ni affichés, ni épinglés, ni sonores, que personne n’a ouverts depuis 30 minutes (environ ${vises} onglet${vises > 1 ? 's' : ''} visé${vises > 1 ? 's' : ''}${partiel} en ce moment).`)) return;
          await agir('/api/chrome/commande', { action: 'discard_inactive', minutes: 30 }, 'Demande transmise à Edge.', zone);
        } else if (a === 'piste') await piste(b);
        else if (a === 'empty_bin') await viderCorbeille(b, zone);
        else if (a === 'empty_temp') {
          if (!confirmer(b, zone, 'Vider les fichiers temporaires du PC ? Faucon PC supprime ceux de plus de 24 h, et laisse ceux qu’une application utilise encore.')) return;
          await agir('/api/action', { kind: 'empty_temp' }, 'Fait.', zone);
        } else if (a === 'rescan') await agir('/api/action', { kind: 'rescan' }, 'Analyse du disque relancée.', zone);
        // Statistiques
        else if (a === 'modeJour' || a === 'modePeriode') { const j = a === 'modeJour'; if (st.modeJour !== j) { st.modeJour = j; chargerStats(true); } }
        else if (a === 'veille' || a === 'lendemain') {
          const d = new Date(minuit(st.jour) * 1000); d.setDate(d.getDate() + (a === 'veille' ? -1 : 1));
          if (dateIso(d) <= dateIso(new Date())) { st.jour = dateIso(d); chargerStats(true); }
        } else if (a === 'duree') { st.duree = Number(b.dataset.i); chargerStats(true); }
        else if (a === 'jourCal') { st.modeJour = true; st.jour = b.dataset.date; chargerStats(true); }
        else if (a === 'csv') { SOURCE.exporterStats(); signaler(zone, 'Choisissez où enregistrer le fichier CSV.'); }
        // Traitements
        else if (a === 'fileAction') {
          const action = b.dataset.action, nom = b.dataset.nom;
          if (action === 'annuler' && !confirmer(b, zone, `Annuler « ${nom} » ? Il sort de la file d’attente sans avoir été lancé.`)) return;
          if (action === 'arreter' && !confirmer(b, zone, `Arrêter « ${nom} » ? Il s’interrompt tout de suite sur le PC ; ce qu’il n’a pas encore enregistré sera perdu.`)) return;
          await agir('/api/file/action', { id: b.dataset.id, action }, 'C’est fait.', zone);
          file.signature = ''; chargerFile();
        } else if (a === 'journal') {
          const id = b.dataset.id;
          if (file.journaux.has(id)) { file.journaux.delete(id); dessinerFile(); return; }
          file.journaux.set(id, 'Lecture du journal...'); dessinerFile();
          try { const { r } = await lire(`/api/file/journal?id=${id}`); file.journaux.set(id, typeof r.log === 'string' ? r.log.slice(-20000) : ''); }
          catch (x) { file.journaux.set(id, 'Journal indisponible.'); }
          if (vue === 'traitements') dessinerFile();
        } else if (a === 'ajouter') {
          const champ = (n) => contenu.querySelector(`[data-champ=${n}]`)?.value.trim() || '';
          const cmd = champ('commande'), dos = champ('dossier'), nom = champ('nom'), mode = champ('mode') === 'nuit' ? 'nuit' : 'asap';
          if (!cmd) { signaler(zone, 'Indiquez la commande à lancer.'); return; }
          if (!confirmer(b, zone, `Ajouter « ${nom || cmd} » à la file du PC ? Faucon PC lancera : ${cmd} ; dossier : ${dos || 'le dossier personnel'} ; quand : ${mode === 'nuit' ? 'la nuit' : 'dès que la mémoire le permet'}.`)) return;
          const corps = { command: cmd, mode };
          if (dos) corps.cwd = dos;
          if (nom) corps.name = nom;
          const r = await agir('/api/file/ajouter', corps, 'Ajouté à la file.', zone);
          if (r && r.code === 200 && r.r.ok) { contenu.querySelector('[data-champ=commande]').value = ''; contenu.querySelector('[data-champ=nom]').value = ''; }
          file.signature = ''; chargerFile();
        } else if (a === 'reglagesFile') {
          const v = (n) => Number(contenu.querySelector(`[data-champ=${n}]`).value);
          await agir('/api/file/reglages', { ram_max_pct: v('ram'), night_from: v('nuitDe'), night_to: v('nuitA') }, 'Réglages de la file enregistrés.', zone);
        }
        // Nettoyage
        else if (a === 'analyser') { await agir('/api/nettoyage/analyser', {}, 'Analyse lancée en arrière-plan.', zone); chargerNettoyage(); }
        else if (a === 'toutCocher') {
          let saute = false;
          for (const x of elements(b.dataset.cat)) {
            if (b.dataset.cat === 'regen' && ok(num(x, 'idle_days')) && num(x, 'idle_days') <= 7) { saute = true; continue; }
            net.choix.set(txt(x, 'path'), num(x, 'size') || 0);
          }
          dessinerNettoyage();
          if (saute) dire('Les projets utilisés cette semaine n’ont pas été cochés.');
        } else if (a === 'decocher') { net.choix.clear(); dessinerNettoyage(); }
        else if (a === 'supprimer') {
          const n = net.choix.size;
          if (!n) return;
          if (!confirmer(b, zone, `Envoyer ${n} élément${n > 1 ? 's' : ''} à la corbeille du PC ? ${taille(totalChoisi())} au total ; ils restent récupérables dans la corbeille tant qu’elle n’est pas vidée.`)) return;
          const r = await agir('/api/nettoyage/supprimer', { paths: [...net.choix.keys()].slice(0, 2000) }, 'Envoyé à la corbeille.', zone);
          if (r && r.code === 200 && r.r.ok) net.choix.clear();
          net.signature = ''; chargerNettoyage();
        }
        // Réglages du PC
        else if (a === 'reglage') {
          const cle = b.dataset.cle, oui = b.getAttribute('aria-checked') !== 'true';
          if (!oui && COUPURES[cle] && !confirmer(b, zone, COUPURES[cle])) return;
          const r = await agir('/api/settings', { [cle]: oui }, LIBELLES_REGLAGES[cle][oui ? 1 : 2], zone);
          if (r && r.code === 200 && r.r.ok) { surcharge.set(cle, { oui, ts: Date.now() }); dessinerReglages(); }
        } else if (a === 'suspendre') {
          if (!confirmer(b, zone, 'Suspendre les alertes du PC pendant 1 h ? Faucon PC ne notifiera plus d’une mémoire ou d’un disque critique, et ce téléphone ne préviendra plus d’une saturation. Elles reviennent seules au bout de l’heure.')) return;
          const r = await agir('/alertes/suspendre', {}, '', zone);
          if (r && r.code === 200 && ok(num(r.r, 'jusqua'))) { suspension = num(r.r, 'jusqua'); signaler(zone, `Alertes du PC suspendues jusqu’à ${heure(suspension)}.`); dessinerTete(); dessinerReglages(); }
        } else if (a === 'versFile') choisirVue('traitements');
        else if (a === 'permanent') {
          const oui = b.getAttribute('aria-checked') !== 'true';
          const r = SOURCE.connexionPermanente(oui);
          SOURCE.relirePoste();  // le prochain dessin des Réglages part de l'état relu, pas du relevé d'avant
          b.setAttribute('aria-checked', String(Boolean(r)));
          signaler(zone, r ? 'La liaison reste ouverte en arrière-plan.' : 'La liaison se ferme quand l’application passe en arrière-plan.');
        } else if (a === 'lierPoste') { SOURCE.lierPoste(); dessiner(); }
        // Commandes du poste : verrouiller et mettre en veille se confirment, le reste agit au premier appui
        else if (a === 'verrouiller') {
          if (!confirmer(b, zone, 'Verrouiller la session du PC ? Il faudra le mot de passe, sur place, pour la rouvrir ; le suivi d’ici continue.')) return;
          await agir('/poste/verrouiller', { confirme: true }, 'Session du PC verrouillée.', zone);
        } else if (a === 'mettreEnVeille') {
          if (!confirmer(b, zone, 'Mettre le PC en veille ? Il ne répondra plus d’ici avant d’être réveillé sur place.')) return;
          await agir('/poste/veille', { confirme: true }, 'Le PC se met en veille.', zone);
        } else if (a === 'ouvrirFichier') await agir('/poste/ouvrir', { id: b.dataset.id }, `« ${b.dataset.nom} » s’ouvre sur le PC.`, zone);
        else if (a === 'rechargerCommandes') { signaler(zone, 'Lecture du poste...'); await chargerCommandes(true); }
        else if (a === 'oublierPoste') {
          if (!confirmer(b, zone, 'Oublier ce poste ? Ce téléphone perd sa liaison directe, et Williams envoie « faucon oublier » : le poste oublie alors tous les appareils liés, ce téléphone compris.')) return;
          SOURCE.oublierPoste(); signaler(zone, 'Le poste est oublié sur ce téléphone ; « faucon oublier » est parti vers le poste.');
        }
      } catch (erreur) { signaler(zone, erreur.message); }
    });
    // un curseur lâché : volume, luminosité ou seuil, envoyé au poste ; le curseur rend la main au relevé
    async function reglerCurseur(t) {
      const v = Number(t.value), zone = retourDe(t), cle = t.dataset.commande;
      t.blur();
      const r = cle ? await agir(`/poste/${cle}`, { valeur: v }, '', zone) : await agir('/poste/seuils', { [t.dataset.seuil]: v }, '', zone);
      if (r && r.code === 200 && r.r && r.r.ok !== false && cmd.etat) {
        if (cle) { cmd.etat[cle] = v; if (cle === 'volume') cmd.etat.muet = v === 0; } else if (r.r.seuils) cmd.etat.seuils = r.r.seuils;
      }
      actualiser();
    }
    racine.addEventListener('toggle', (ev) => {
      const d = ev.target;
      if (d.dataset?.repli) { if (d.open) deplies.add(d.dataset.repli); else deplies.delete(d.dataset.repli); }
      if (d.dataset?.categorie) { if (d.open) net.ouverts.add(d.dataset.categorie); else net.ouverts.delete(d.dataset.categorie); }
    }, true);
    racine.addEventListener('change', (ev) => {
      const t = ev.target;
      if (t.dataset.chemin !== undefined) {
        if (t.checked) net.choix.set(t.dataset.chemin, Number(t.dataset.taille) || 0); else net.choix.delete(t.dataset.chemin);
        const n = net.choix.size, s = racine.querySelector('[data-selection]');
        if (s) s.textContent = `${n} élément${n > 1 ? 's' : ''} sélectionné${n > 1 ? 's' : ''} · ${taille(totalChoisi())}`;
        for (const b of racine.querySelectorAll('[data-a=supprimer], [data-a=decocher]')) b.disabled = !n;
      } else if (t.dataset.commande || t.dataset.seuil) {
        reglerCurseur(t);
      } else if (t.dataset.choix) {
        if (t.dataset.choix === 'appli') st.appli = t.value; else st.comparee = t.value;
        const g = ++st.demande; historiques(g);
      }
    });
    racine.addEventListener('input', (ev) => {
      const t = ev.target;
      if (t.dataset.champ === 'ram') t.nextElementSibling.textContent = t.value + NB + '%';
      if (t.dataset.commande || t.dataset.seuil) t.nextElementSibling.textContent = t.value + NB + '%';
    });

    return {
      ouvrir() {
        ouvert = true;
        clearInterval(tic); tic = setInterval(() => { if (ouvert && !document.hidden) { SOURCE.relirePoste(); dessinerTete(); } }, 15000);
        choisirVue(vue);
        if (vue !== 'reglages') chargerEtatPc();
      },
      fermer() { ouvert = false; clearInterval(minuterie); clearInterval(tic); minuterie = tic = 0; },
      actualiser,
      meta,
      vue: () => vue,
      choisirVue,
    };
  }

  // la ligne calme de l'Accueil : le poste en quelques mots, à partir du dernier relevé connu
  function resume(p) {
    const pc = p && p.pc;
    if (!pc) return '';
    const genere = num(p, 'genere') || num(pc, 'releve'), m = obj(pc, 'memoire');
    let charge = num(m, 'charge');
    if (!ok(charge) && num(m, 'totale') > 0) charge = num(m, 'occupee') / num(m, 'totale') * 100;
    const mot = txt(obj(pc, 'etat'), 'mot');
    const quand = p.mode === 'direct' && p.liaison && p.liaison.repond ? 'PC en direct' : `PC relevé à ${heure(genere)}${aujourdhui(genere) ? '' : ' ' + jourCourt(genere)}`;
    return joindre(', ', quand, ok(charge) ? `mémoire ${pct(charge)}` : '', mot && txt(obj(pc, 'etat'), 'niveau') !== 'ok' ? mot.toLocaleLowerCase('fr') : '');
  }

  global.PosteWilliams = Object.freeze({ monter, resume, _essai: { nombre, duree, go, pct, encoder } });
})(window);
