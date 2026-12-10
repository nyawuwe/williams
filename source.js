// Accès unique aux données de Williams (démonstration, aucune requête réseau).
(function (global) {
  'use strict';

  const AGENTS = [
    { id: 'recherche', nom: 'Recherche', etat: 'repos', activite: 'A comparé trois sources', sujet: 'Repères utiles', nonLus: 2 },
    { id: 'redaction', nom: 'Rédaction', etat: 'termine', activite: 'A relu un courrier', sujet: 'Texte à relire', nonLus: 0 },
    { id: 'code', nom: 'Code', etat: 'occupe', activite: 'Vérifie une correction', sujet: 'Correction locale', nonLus: 1 },
    { id: 'agenda', nom: 'Agenda', etat: 'repos', activite: 'A préparé la semaine', sujet: 'Rendez-vous', nonLus: 0 },
  ];
  const MSG = [
    ['redaction', 'williams', 'Bonjour. Je suis là, prenez votre temps.', 'Aujourd’hui', 'texte'],
    ['recherche', 'agent', 'J’ai trouvé deux pistes à comparer.', 'Aujourd’hui', 'texte'],
    ['vous', 'vous', 'Peux-tu garder ces repères pour la suite ?', 'Aujourd’hui', 'texte'],
    ['code', 'agent', 'La vérification locale est terminée.', 'Hier', 'texte'],
    ['agenda', 'agent', 'Le prochain rendez-vous est prévu demain matin.', 'Hier', 'texte'],
    ['recherche', 'agent', 'Voici le document de synthèse.', 'Hier', 'document'],
    ['vous', 'vous', 'Merci, je le relirai plus tard.', 'Hier', 'texte'],
    ['redaction', 'agent', 'La version courte est prête.', 'Lundi', 'texte'],
    ['code', 'agent', 'Le test de démonstration passe.', 'Lundi', 'texte'],
    ['recherche', 'agent', 'J’ai ajouté une image de référence.', 'Lundi', 'image'],
    ['redaction', 'agent', 'Voici un mémo vocal de démonstration.', 'Lundi', 'audio'],
    ['agenda', 'agent', 'Deux créneaux sont encore libres.', 'Lundi', 'texte'],
    ['vous', 'vous', 'Garde le dernier créneau.', 'Lundi', 'texte'],
  ].map(([agent, auteur, texte, jour, type], i) => ({
    id: `m-${i + 1}`, agent, auteur, texte, jour, type, heure: `${String(9 + i % 8).padStart(2, '0')}:${String((i * 7) % 60).padStart(2, '0')}`,
    sujet: AGENTS.find((a) => a.id === agent)?.sujet || 'Échange général',
    reactions: i === 7 ? ['👍'] : i === 9 ? ['🙏'] : [], citation: null, epingle: i === 5, accuse: i === 3, statut: auteur === 'vous' ? (i === 6 ? 'À vérifier' : 'envoyé') : 'reçu',
    piece: type === 'document' ? { nom: 'synthese-exemple.txt', type: 'Document texte', taille: '4 Ko' } :
      type === 'image' ? { nom: 'image-exemple.png', type: 'Image', taille: '620 Ko' } :
      type === 'audio' ? { nom: 'mémo-vocal-exemple.ogg', type: 'Audio', taille: '180 Ko' } : null,
  }));
  for (let i = 0; i < 36; i++) {
    const agent = AGENTS[i % AGENTS.length];
    MSG.push({
      id: `old-${i + 1}`, agent: agent.id, auteur: 'agent',
      texte: `Note de démonstration ${i + 1} : ${agent.activite.toLocaleLowerCase('fr')}.`,
      jour: i < 12 ? 'Mardi' : 'Semaine précédente', heure: `${String(8 + i % 9).padStart(2, '0')}:${String((i * 11) % 60).padStart(2, '0')}`,
      sujet: agent.sujet, type: 'texte', reactions: [], citation: null, epingle: false, accuse: i % 11 === 0, statut: 'reçu', piece: null,
    });
  }
  // pièces de démonstration de plus, pour une galerie qui ressemble à une galerie
  [
    ['recherche', 'Croquis de la page d’accueil.', 'Mardi', 'image', { nom: 'croquis-accueil.png', type: 'Image', taille: '1,2 Mo' }],
    ['code', 'Enregistrement de l’écran pendant le test.', 'Mardi', 'video', { nom: 'test-ecran.mp4', type: 'Vidéo', taille: '8,4 Mo' }],
    ['redaction', 'Le compte rendu au format PDF.', 'Mardi', 'document', { nom: 'compte-rendu.pdf', type: 'PDF', taille: '312 Ko' }],
    ['code', 'Aperçu de la page générée.', 'Semaine précédente', 'document', { nom: 'apercu-page.html', type: 'HTML', taille: '18 Ko' }],
    ['agenda', 'Photo du tableau de la réunion.', 'Semaine précédente', 'image', { nom: 'tableau-reunion.jpg', type: 'Image', taille: '2,1 Mo' }],
    ['redaction', 'Lecture du texte final.', 'Semaine précédente', 'audio', { nom: 'lecture-texte.ogg', type: 'Audio', taille: '640 Ko' }],
  ].forEach(([agent, texte, jour, type, piece], i) => MSG.push({
    id: `piece-${i + 1}`, agent, auteur: 'agent', texte, jour, type, heure: `${String(10 + i).padStart(2, '0')}:${String(5 + i * 9).padStart(2, '0')}`,
    sujet: AGENTS.find((a) => a.id === agent)?.sujet || 'Échange général', reactions: [], citation: null, epingle: false, accuse: false, statut: 'reçu', piece,
  }));
  const poste = {
    systeme: { batterie: 82, reseau: 'Connecté', memoire: 59, processeur: 24, stockage: 63, uptime: '3 h 18 min' },
    applications: [
      { nom: 'Navigateur', etat: 'Active', details: '6 onglets', genre: 'application' },
      { nom: 'Traitement de texte', etat: 'Arrière-plan', details: '2 documents', genre: 'application' },
      { nom: 'Lecteur de musique', etat: 'En pause', details: 'Lecture suspendue', genre: 'application' },
      { nom: 'Mise à jour système', etat: 'Au repos', details: 'Faible activité', genre: 'processus' },
    ],
    onglets: ['Page de départ', 'Guide de lecture', 'Notes de travail', 'Calendrier', 'Documentation', 'Page de recherche'],
    fichiers: [
      { nom: 'Compte rendu de réunion', type: 'Document texte', date: '10:12' },
      { nom: 'Budget prévisionnel', type: 'Tableur', date: 'Hier' },
      { nom: 'Photo de groupe', type: 'Image', date: 'Lundi' },
    ],
    commandes: { volume: 40, luminosite: 100 },
    seuils: { processeur: 85, memoire: 85, stockage: 90 },
    alertes: { actives: true, suspension: false },
    file: [
      { id: 't-1', titre: 'Préparer un résumé', etat: 'En attente', heure: '09:42' },
      { id: 't-2', titre: 'Classer les notes', etat: 'Terminé', heure: '09:18' },
    ],
    calendrier: ['09:00 · Lecture', '13:30 · Point de suivi', 'Demain · Revue de semaine'],
    appareils: [{ id: 'appareil-demo', nom: 'Appareil de démonstration', date: 'Aujourd’hui', actuel: true },
      { id: 'telephone-demo', nom: 'Téléphone de démonstration', date: 'Hier', vu: 'vu il y a 2 h', actuel: false },
      { id: 'tablette-demo', nom: 'Tablette de démonstration', date: 'Lundi', vu: 'vue hier', actuel: false }],
    corbeille: 2, temporaires: 3,
  };
  const historique = {
    jour: [12, 18, 15, 23, 31, 24, 19, 28, 22, 16, 20, 25],
    semaine: [41, 58, 52, 69, 61, 48, 37],
    applications: ['Navigateur', 'Traitement de texte', 'Lecteur de musique'],
  };
  let prochainId = MSG.length + 1;
  const clone = (x) => JSON.parse(JSON.stringify(x));
  const simulation = {
    mode: 'simulee',
    agents: () => clone(AGENTS),
    messages({ offset = 0, limite = 30, agent = 'tout', sujet = 'tout' } = {}) {
      return clone(MSG.filter((m) => (agent === 'tout' || m.agent === agent) && (sujet === 'tout' || m.sujet === sujet)).slice(offset, offset + limite));
    },
    tousLesMessages: () => clone(MSG),
    recherche(terme) {
      const q = terme.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('fr');
      return clone(MSG.filter((m) => (m.texte + ' ' + (m.piece?.nom || '')).normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('fr').includes(q)));
    },
    sujets: (id) => [...new Set(MSG.filter((m) => m.agent === id).map((m) => m.sujet))],
    media: () => clone(MSG.filter((m) => m.piece)),
    poste: () => clone(poste),
    historique: () => clone(historique),
    marquerLus(id) {
      for (const a of AGENTS) if (id === 'tout' || a.id === id) a.nonLus = 0;
    },
    changement(type, donnees = {}) {
      if (type === 'message' || type === 'piece' || type === 'reception' || type === 'reponse') {
        const entrant = type === 'reception';
        const m = { id: `m-${++prochainId}`, agent: 'redaction', auteur: type === 'reponse' ? 'williams' : 'vous', texte: donnees.texte || 'Message simulé', jour: 'Aujourd’hui', heure: new Date().toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' }), sujet: 'Échange général', type: 'texte', reactions: [], citation: clone(donnees.citation || null), epingle: false, accuse: false, statut: 'envoyé', piece: null };
        if (entrant) {
          m.agent = donnees.agent || 'recherche'; m.auteur = 'agent'; m.statut = 'reçu';
          m.sujet = AGENTS.find((a) => a.id === m.agent)?.sujet || 'Échange général';
          const agent = AGENTS.find((a) => a.id === m.agent); if (agent) agent.nonLus += 1;
        }
        if (type === 'piece') { m.piece = clone(donnees.piece); m.type = donnees.piece?.type?.startsWith('image/') ? 'image' : donnees.piece?.type?.startsWith('video/') ? 'video' : 'document'; }
        MSG.unshift(m);
        return clone(m);
      }
      if (type === 'reaction') {
        const m = MSG.find((x) => x.id === donnees.id);
        if (m) m.reactions = m.reactions.includes(donnees.valeur) ? m.reactions.filter((r) => r !== donnees.valeur) : [donnees.valeur];
      }
      if (type === 'epingle') {
        const m = MSG.find((x) => x.id === donnees.id); if (m) m.epingle = !m.epingle;
      }
      if (type === 'statut') {
        const m = MSG.find((x) => x.id === donnees.id); if (m) m.statut = donnees.valeur;
      }
      if (type === 'retirer') {
        const i = MSG.findIndex((x) => x.id === donnees.id); if (i >= 0) MSG.splice(i, 1);
      }
      if (type === 'agent') {
        const a = AGENTS.find((x) => x.id === donnees.id || x.nom === donnees.nom);
        if (a) { a.etat = donnees.etat || 'occupe'; a.activite = donnees.activite || 'À l’instant, activité simulée'; }
      }
      if (type === 'poste') {
        if (donnees.cle in poste.commandes) poste.commandes[donnees.cle] = Number(donnees.valeur);
        if (donnees.cle === 'alertes') poste.alertes.actives = Boolean(donnees.valeur);
        if (donnees.cle === 'suspension') poste.alertes.suspension = Boolean(donnees.valeur);
        if (donnees.cle === 'corbeille') poste.corbeille = 0;
        if (donnees.cle === 'temporaires') poste.temporaires = 0;
        if (donnees.cle === 'application') {
          const a = poste.applications[donnees.cible];
          if (a) a.etat = donnees.valeur === 'stop' ? 'Arrêt simulé' : 'Relance simulée';
        }
        if (donnees.cle === 'onglet') poste.onglets.splice(donnees.cible, 1);
        if (donnees.cle === 'seuil' && donnees.nom in poste.seuils) poste.seuils[donnees.nom] = Number(donnees.valeur);
        if (donnees.cle === 'file' && donnees.id) {
          const item = poste.file.find((x) => x.id === donnees.id);
          if (item) item.etat = donnees.valeur || 'En cours';
        }
      }
      if (type === 'appareil') {
        if (donnees.action === 'ajouter') poste.appareils.push({ id: `app-${Date.now()}`, nom: 'Appareil simulé', date: 'À l’instant', actuel: false });
        if (donnees.action === 'oublier') poste.appareils = poste.appareils.filter((x) => x.id !== donnees.id);
      }
      return null;
    },
  };

  global.SourceWilliams = Object.freeze({ active: simulation, simulee: simulation });
})(window);
