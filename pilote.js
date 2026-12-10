// Connexion facultative au canal local de pilotage.
(function (global) {
  'use strict';
  const ADRESSE = 'http://127.0.0.1:47340/evenements';
  const PARTIES = new Set(['discussion', 'medias', 'agents', 'poste', 'appareils', 'reglages']);
  const ZONES = {
    visage: '#ecran', dock: '#dock', couronne: '#couronne',
    discussion: '.vue-corps[data-partie=discussion]', agents: '.vue-corps[data-partie=agents]',
    poste: '.vue-corps[data-partie=poste]', reglages: '.vue-corps[data-partie=reglages]', pointeur: '#ecran',
    medias: '.vue-corps[data-partie=medias]', appareils: '.vue-corps[data-partie=appareils]',
  };
  const attendre = (ms) => new Promise((ok) => setTimeout(ok, ms));

  async function executer(commande) {
    if (!commande || typeof commande !== 'object') return;
    const ui = global.Williams;
    if (commande.type === 'sequence') {
      for (const action of commande.actions) { await executer(action); await attendre(420); }
      return;
    }
    if (commande.type === 'emotion') ui.emotion(commande.valeur);
    else if (commande.type === 'action') ui.action(commande.valeur);
    else if (commande.type === 'reflechir') ui.reflechir(commande.secondes);
    else if (commande.type === 'phrase') await global.Conversation.piloter(commande.texte, commande.emotion, commande.action);
    else if (commande.type === 'regarder') {
      const element = document.querySelector(ZONES[commande.zone]);
      if (element) ui.regarder(element);
    } else if (commande.type === 'partie') {
      if (commande.action === 'fermer') ui.fermer();
      else if (PARTIES.has(commande.nom)) ui.partie(commande.nom);
    } else if (commande.type === 'agent') {
      const etats = { repos: 'repos', occupe: 'occupe', termine: 'termine' };
      ui.agent(commande.nom, etats[commande.etat]);
    } else if (commande.type === 'notification') ui.notifier(commande.texte);
    else if (commande.type === 'message') global.Conversation.recevoir(commande.texte, commande.agent.toLocaleLowerCase('fr'));
    else if (commande.type === 'sommeil') ui.dormir();
    else if (commande.type === 'reveille') ui.reveiller();
  }

  function demarrer() {
    if (!('EventSource' in global) || new URLSearchParams(location.search).get('pilote') !== '1') {
      global.document.documentElement.dataset.pilotage = 'absent';
      return;
    }
    let flux;
    try { flux = new EventSource(ADRESSE); } catch { return; }
    flux.onmessage = (evenement) => {
      try { void executer(JSON.parse(evenement.data)); }
      catch { global.Williams?.notifier('Commande de pilotage non comprise.'); }
    };
    flux.onerror = () => {
      flux.close();
      global.document.documentElement.dataset.pilotage = 'absent';
    };
    flux.onopen = () => { global.document.documentElement.dataset.pilotage = 'actif'; };
  }
  global.addEventListener('williams:ready', demarrer, { once: true });
})(window);
