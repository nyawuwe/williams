/*
 * Personnage : buste en dégradé doux, yeux blancs lumineux.
 * Rendu WebGL2 en deux passes :
 *   1. « plan » : le personnage (et l'interface d'éditeur éventuelle) dans le repère du plan ;
 *   2. « scène » : projection du plan à l'écran (homographie) avec flou de profondeur de champ.
 * Repère « modèle » : pixels de l'image de référence 1600 x 1080, y vers le bas.
 */
(function (global) {
  'use strict';

  // Géométrie relevée sur l'image de référence (tête de face, regard droit).
  const TETE = { cx: 799.5, ye: 305.0, rx: 159.0, rHaut: 171.0, rBas: 283.0, qBas: 1.75, menton: 0.5, mentonExp: 2.5 };
  const PIVOT = [799.5, 560.0, -95.0];
  const YEUX = { dx: 66.8, y: 377.7, a0: 23.6, b0: 30.4, a1: 31.5, inclinaison: 0.29 };

  const SOMMET = `#version 300 es
in vec2 aPos; out vec2 vUv;
void main(){ vUv = aPos*0.5+0.5; gl_Position = vec4(aPos,0.,1.); }`;

  const PLAN = `#version 300 es
precision highp float;
in vec2 vUv; out vec4 sortie;
uniform vec4 uRegion;      // zone du plan couverte par la cible (x0,y0,x1,y1)
uniform vec2 uTaille;      // taille de la cible en pixels
uniform vec4 uVue;         // rectangle blanc de l'aperçu, dans le plan
uniform vec3 uContenu;     // plan = s * modèle + (Tx,Ty)
uniform sampler2D uUI; uniform float uAvecUI;
uniform sampler2D uTexCorps; uniform sampler2D uTexTete;
uniform vec4 uZoneTete; uniform vec4 uZoneCorps;
uniform vec2 uPoly[64]; uniform int uPolyN; uniform vec4 uBoite;   // boîte englobante du polygone (x0, y0, x1, y1)
uniform mat3 uRot;         // tête : repère local -> monde
uniform vec3 uPivot; uniform vec2 uDecal; uniform float uLacet;
uniform vec3 uYeux;        // lEyeBlink (oeil de droite à l'écran), rEyeBlink (gauche), smileEyes
uniform vec2 uHalo;        // intensité, largeur (px modèle)
uniform float uOpacite;
uniform vec4 uRepere;      // repère de sélection (x, y modèle, demi-taille, visible)
uniform vec2 uFondu;       // bas du buste : dernière ligne relevée, pente du fondu (déficit RVB par px)
uniform vec2 uRim;         // liseré clair : force, exposant
uniform vec4 uCentres;     // centres des yeux à l'écran (gauche x,y, droit x,y), px modèle
uniform mat2 uJG; uniform mat2 uJD; // écran -> repère de l'oeil (largeur raccourcie par le lacet, hauteur jamais)
uniform vec4 uLogo;        // logo posé sur le front, repère local de la tête : centre x, y, rayon, visible
uniform vec4 uForme;       // yeux : échelle en largeur, échelle en hauteur, paupière haute (part de l'oeil couverte), pente (> 0 : coin extérieur plus bas)
uniform vec3 uEtoile;      // logo « pensif » : phase de la vague (tours), amplitude, rotation (rad)
uniform vec3 uPalA; uniform vec3 uPalB; uniform vec3 uPalC;   // sentiment : teinte principale, seconde, touche
uniform vec4 uFlux;         // temps (s), vitesse du flux de couleur, luminosité, part de la palette (0 : couleurs d'origine, 1 : sentiment)
uniform vec4 uPiquants;     // longueur (px modèle), densité (0 à 1), crâne (0 : tout le contour, 1 : haut du crâne), crête (0 à 1)
uniform vec4 uAspect;       // duvet de points (0 à 1), flammes (0 à 1), collier (0 à 1), pâleur (0 à 1)
uniform vec4 uBrins;        // largeur à la base (part de l'espacement), espacement (px modèle), pointes claires (0 à 1), raideur (0 à 1)
uniform vec4 uBoule;        // forme compacte : échelle du cou et des épaules (1 à 0), tête vers boule (0 à 1), ancre (y modèle), rayon de la boule
uniform float uPolyS[64]; uniform float uPolyP;   // abscisse curviligne de chaque sommet du polygone, périmètre

const float CX=${TETE.cx.toFixed(2)}, YE=${TETE.ye.toFixed(2)}, RX=${TETE.rx.toFixed(2)};
const float RHAUT=${TETE.rHaut.toFixed(2)}, RBAS=${TETE.rBas.toFixed(2)}, QBAS=${TETE.qBas.toFixed(3)}, KZ=${TETE.menton.toFixed(3)}, NZ=${TETE.mentonExp.toFixed(2)};
const float EDX=${YEUX.dx.toFixed(2)}, EY=${YEUX.y.toFixed(2)};
const float A0=${YEUX.a0.toFixed(2)}, B0=${YEUX.b0.toFixed(2)}, A1=${YEUX.a1.toFixed(2)}, INCL=${YEUX.inclinaison.toFixed(3)};

// distance signée au polygone du corps ; t : abscisse curviligne du point du contour le plus proche (duvet)
float sdPoly(vec2 p, out float t){
  float d = 1e12; float s = 1.0; t = 0.0;
  for(int i=0; i<64; i++){
    if(i>=uPolyN) break;
    int jj = (i==0) ? uPolyN-1 : i-1;
    vec2 vi = uPoly[i], vj = uPoly[jj];
    vec2 e = vj-vi, w = p-vi;
    float h = clamp(dot(w,e)/dot(e,e),0.0,1.0);
    vec2 b = w - e*h;
    float db = dot(b,b);
    if(db < d){ d = db; t = (i==0 ? uPolyP : uPolyS[i]) - h*length(e); }
    bvec3 c = bvec3(p.y>=vi.y, p.y<vj.y, e.x*w.y>e.y*w.x);
    if(all(c) || all(not(c))) s = -s;
  }
  return s*sqrt(d);
}

float hash1(float n){ return fract(sin(n*127.1 + 3.7)*43758.5453); }

// couleur du sentiment : trois teintes en grandes nappes qui coulent lentement (repère modèle)
vec3 matiere(vec2 m){
  vec2 q = m/360.0;
  float t = uFlux.x*uFlux.y*0.35;
  q += 0.45*vec2(sin(q.y*2.2 + t*0.6), sin(q.x*1.9 - t*0.5));   // bandes courbes, jamais des droites
  float n1 = 0.5 + 0.5*sin(q.x*2.3 + 1.3*sin(q.y*1.6 + t) + t*0.7);
  float n2 = 0.5 + 0.5*sin(q.y*2.9 - t*0.55 + 1.1*sin(q.x*2.1 - t*0.8));
  float v = smoothstep(420.0, 1000.0, m.y);                 // le bas du buste penche vers la seconde teinte
  float kAB = smoothstep(0.4, 1.05, 0.6*n1 + 0.45*v);
  vec3 c = mix(uPalA, uPalB, kAB);
  c = mix(c, uPalC, 0.6*smoothstep(0.45, 1.0, n2));
  // deux teintes mêlées passent par le gris : la rencontre garde sa couleur
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c = mix(c, l + (c - l)*1.5, 4.0*kAB*(1.0 - kAB));
  return clamp(c*uFlux.z, 0.0, 1.0);
}

// peau : la couleur d'origine (Calme) et celle du sentiment, mêlées par uFlux.w. La palette garde le fondu de
// l'origine : les épaules blanchissent vers le bas comme sur la texture, le buste ne s'allonge donc pas.
vec3 peau(vec2 m, vec3 origine){
  if(uFlux.w < 0.002) return origine;
  vec3 c = mix(matiere(m), vec3(1.0), 0.42*uAspect.w);                 // Surpris : pâle, presque translucide
  // Colère (vidéo, Angry) : le haut du crâne tire sur l'orange et le jaune, le bas du visage reste rouge
  c = mix(c, vec3(1.0, 0.70, 0.16), 0.85*uAspect.y*(1.0 - smoothstep(170.0, 330.0, m.y)));
  c = mix(c, vec3(1.0), 0.86*smoothstep(740.0, 1110.0, m.y));
  return mix(origine, c, uFlux.w);
}

// duvet de points (vidéo) : de petites bosses posées sur le volume, en grille hexagonale de P px de surface.
// g : coordonnées de surface (px modèle) ; pied : un pixel d'écran mesuré dans ces coordonnées ; taille : rayon relatif ;
// k : force. Chaque bosse est éclairée en haut à gauche et ombrée en bas à droite ; trop petite pour l'écran, elle
// s'efface au lieu de moirer.
vec3 bosses(vec3 c, vec2 g, float P, float pied, float taille, float k){
  vec2 r = vec2(1.0, 1.7320508)*P, h = 0.5*r;
  vec2 a = mod(g, r) - h, b = mod(g - h, r) - h;
  vec2 q = dot(a, a) < dot(b, b) ? a : b;
  float rb = 0.36*P*taille, d = length(q);
  float cov = clamp((rb - d)/pied + 0.5, 0.0, 1.0)*smoothstep(1.4, 3.0, rb/pied);
  vec2 n2 = q/rb; vec3 n = vec3(n2, sqrt(max(0.0, 1.0 - dot(n2, n2))));
  float l = dot(n, vec3(-0.46, -0.56, 0.69));
  vec3 bosse = c*(0.80 + 0.40*l) + vec3(0.55)*pow(max(l, 0.0), 2.5);
  return mix(c, clamp(bosse, 0.0, 1.0), cov*k);
}
// sur la tête : la grille suit la longitude et la latitude de l'oeuf. De face les bosses sont rondes ; vers le contour,
// le raccourci les rend plus petites et plus serrées. Plus marquées sur le bas du visage, comme dans la vidéo.
vec3 bossesTete(vec3 c, vec3 p, float ndv, float pxm){
  if(uAspect.x < 0.01) return c;
  vec3 q = p - vec3(CX, YE, 0.0);
  float ry = q.y < 0.0 ? RHAUT : RBAS;
  vec3 e = normalize(vec3(q.x/RX, q.y/ry, max(q.z, 0.0)/RX));
  vec2 g = vec2(atan(e.x, max(e.z, 1e-3))*RX, asin(clamp(e.y, -1.0, 1.0))*ry);
  float vis = mix(0.25, 1.0, smoothstep(-0.1, 0.6, e.y));
  return bosses(c, g, 10.5, pxm/max(ndv, 0.15), 1.0, uAspect.x*vis);
}
// sur le corps : le cou est un cylindre (la grille s'y resserre vers les bords) ; les épaules s'arrondissent sur
// 50 px, où les bosses rapetissent. d : distance au contour (négative dedans).
vec3 bossesCorps(vec3 c, vec2 mb, float d, float pb){
  if(uAspect.x < 0.01) return c;
  float ax = abs(mb.x - CX), demi = max(ax - d, 1.0);
  float s = clamp(ax/demi, 0.0, 0.999);
  float wN = 1.0 - smoothstep(660.0, 730.0, mb.y);
  float gx = mix(mb.x - CX, sign(mb.x - CX)*demi*asin(s), wN);
  float e = clamp(-d/50.0, 0.0, 1.0);
  float ndv = mix(sqrt(1.0 - (1.0 - e)*(1.0 - e)), sqrt(1.0 - s*s), wN);
  return bosses(c, vec2(gx, mb.y), 10.5, pb/max(ndv, 0.15), mix(0.55, 1.0, ndv), uAspect.x);
}

// piquants : un brin tous les sp px le long du contour. t : abscisse curviligne, d : distance hors du contour (px modèle),
// L : longueur des plus longs, periode : nombre de brins d'un contour fermé. Rend la couverture et la position le long
// du brin (0 à la racine, 1 à la pointe) du brin le plus couvrant.
vec2 duvet(float t, float d, float L, float sp, float densite, float pxm, float graine, float periode){
  if(L < 0.5 || d < -1.5 || d > L*1.2) return vec2(0.0);
  vec2 a = vec2(0.0);
  float i0 = floor(t/sp + 0.5);
  float w0 = max(sp*uBrins.x, 1.3*pxm);                    // largeur à la base : jamais moins d'un pixel et demi d'écran
  float souple = 1.0 - uBrins.w;
  for(int k=-1; k<=1; k++){
    float i = i0 + float(k);
    float ii = mod(i, periode);
    float h1 = hash1(ii + graine), h2 = hash1(ii*1.73 + graine + 7.1), h3 = hash1(ii*2.31 + graine + 3.7);
    if(h2 > 0.45 + 0.55*densite) continue;                 // densité : une part des brins manque
    // longueurs inégales, plus encore sur une crête (vidéo, Startled)
    float Li = L*(mix(0.55, 0.30, uPiquants.w) + mix(0.45, 0.70, uPiquants.w)*h1);
    if(d > Li) continue;
    float dd = max(d, 0.0), u = dd/Li;
    // brin un peu penché qui ondule à peine ; un piquant raide reste droit
    float o = t - i*sp - (h3 - 0.5)*0.32*dd*souple - 0.04*dd*souple*sin(uFlux.x*1.6 + ii*0.9);
    // profil creusé : un brin effilé, pas un triangle ; plus fin qu'un pixel, il pâlit au lieu de s'épaissir
    float hw = 0.5*w0*pow(1.0 - u, 1.3);
    float c = clamp((max(hw, 0.5*pxm) - abs(o))/pxm + 0.5, 0.0, 1.0)*min(1.0, 2.0*hw/pxm)*(1.0 - 0.35*u*souple);
    if(c > a.x) a = vec2(c, u);
  }
  return a;
}
float bruit1(float x){ float i = floor(x), f = fract(x); return mix(hash1(i), hash1(i + 1.0), f*f*(3.0 - 2.0*f)); }
// trait effilé d'un brin : o écart à son axe, dd hauteur (négative : racine sous la surface, sur 'racine' px), Li longueur,
// w0 largeur à la base. Profil creusé (mèche, pas triangle). Plus fin qu'un pixel, il reste fin et pâlit d'autant.
vec2 trait(float o, float dd, float Li, float w0, float pxm, float racine, float profil){
  if(dd >= Li || dd < -racine) return vec2(0.0);
  float u = max(dd, 0.0)/Li;
  float hw = 0.5*w0*pow(1.0 - u, profil);
  float c = clamp((max(hw, 0.5*pxm) - abs(o))/pxm + 0.5, 0.0, 1.0)*min(1.0, 2.0*hw/pxm);
  return vec2(c*smoothstep(-racine, 0.0, dd), u);
}
// aiguilles fines tout autour d'un contour (Colère) : t abscisse, d distance hors du contour, nl longueur, P périmètre
vec2 aiguilles(float t, float d, float nl, float pxm, float P, float graine){
  vec2 a = vec2(0.0);
  if(nl < 1.0) return a;
  float n = floor(P/4.2), sp = P/n, j0 = floor(t/sp + 0.5);
  for(int k = -1; k <= 1; k++){
    float j = j0 + float(k), jj = mod(j, n);
    float g1 = hash1(jj + graine + 23.0), g2 = hash1(jj*1.91 + graine), g3 = hash1(jj*0.73 + graine + 9.0);
    if(g2 > 0.78) continue;
    float Li = nl*(0.4 + 0.6*g1*g1)*(1.0 + 0.06*sin(uFlux.x*5.0 + jj));
    vec2 c = trait(t - j*sp - (g3 - 0.5)*0.5*max(d, 0.0), d, Li, 2.8, pxm, 4.0, 1.35);
    if(c.x > a.x) a = c;
  }
  return a;
}
// Colère, d'après la vidéo : sur le haut du crâne, des mèches fines et serrées, de longueurs inégales, groupées en
// flammes dont les brins penchent vers le sommet ; tout autour, un duvet d'aiguilles, plus long sur la mâchoire.
// Tout vacille doucement (le temps est figé quand le mouvement est réduit). haut : 1 au sommet, -1 au menton.
vec2 flammes(float t, float d, float L, float haut, float pxm, float P){
  vec2 a = vec2(0.0);
  float tps = uFlux.x;
  float wT = smoothstep(0.40, 0.78, haut);
  if(wT > 0.0){
    // les flammes montent (vidéo, Angry) : chaque mèche penche de la normale vers la verticale. phi : angle du pied
    // autour du centre de la tête (t = (phi + pi) x 170) ; la recherche part du pied probable du brin
    float n = floor(P/4.0), sp = P/n, phi = t/170.0 - 3.1415927;
    float i0 = floor((t + cos(phi)/max(-sin(phi), 0.35)*max(d, 0.0))/sp + 0.5);
    for(int k = -7; k <= 7; k++){
      float i = i0 + float(k), ii = mod(i, n), ti = i*sp, phiI = ti/170.0 - 3.1415927;
      float x = ti/16.0 + 0.22*sin(tps*1.6 + ti*0.023);
      // l'enveloppe des flammes (deux échelles : des flammes inégales) et sa pente
      float env = 0.72*bruit1(x + 40.0) + 0.28*bruit1(2.7*x + 13.0);
      float pente = (0.72*bruit1(x + 40.04) + 0.28*bruit1(2.7*x + 13.108) - env)/0.04/16.0*70.0;   // par 70 px de haut
      float h1 = hash1(ii + 11.0), h2 = hash1(ii*1.37 + 5.0);
      float Li = 1.6*L*wT*(0.18 + 0.82*pow(env, 1.4))*(0.7 + 0.3*h1)*(1.0 + 0.10*sin(tps*7.0 + ii*1.9));
      if(Li < 1.0) continue;
      float dd = max(d, 0.0);
      float lean = clamp(pente*0.25, -0.30, 0.30) + (h2 - 0.5)*0.10              // vers le sommet de sa flamme
                 - cos(phiI)/max(-sin(phiI), 0.35);                          // et vers le haut
      float o = t - ti - lean*dd - 0.025*dd*sin(dd*0.08 + tps*4.0 + ii*1.3);
      vec2 c = trait(o, d, Li, max(1.5*sp, 1.3*pxm), pxm, 9.0, 1.1);
      if(c.x > a.x) a = c;
    }
  }
  // aiguilles : plus longues sur la mâchoire, absentes sous le menton (elles tomberaient sur le cou)
  vec2 b = aiguilles(t, d, L*(0.30 + 0.40*smoothstep(0.1, -0.6, haut))*(1.0 - 0.7*wT)*(1.0 - smoothstep(-0.72, -0.9, haut)), pxm, P, 1.0);
  return b.x > a.x ? b : a;
}
// couleur d'un brin : la peau à la racine, une pointe claire (blanche, ou jaune de flamme en colère)
vec3 brin(vec3 racine, float u){
  vec3 pointe = mix(vec3(1.0), vec3(1.0, 0.84, 0.30), uAspect.y);
  return mix(racine, pointe, clamp(u*(0.2 + 0.8*uBrins.z), 0.0, 1.0));
}
// longueur des piquants le long du contour de la tête ; haut : 1 au sommet du crâne, 0 sur les côtés, -1 au menton
float longueurTete(float haut){
  float l = mix(1.0, smoothstep(0.08, 0.32, haut)*(0.55 + 0.45*haut), uPiquants.z);   // crâne seul
  l = mix(l, smoothstep(0.76, 0.95, haut), uPiquants.w);                                  // crête : le sommet seul
  l = mix(l, 0.30 + 0.70*smoothstep(-0.45, 0.9, haut), uAspect.y);                       // flammes : tout autour, hautes sur le crâne
  return uPiquants.x*l;
}

float oeuf(vec3 p, out vec3 g){
  vec3 q = p - vec3(CX, YE, 0.0);
  float haut = q.y < 0.0 ? 1.0 : 0.0;
  float ry = mix(RBAS, RHAUT, haut);
  float qq = mix(QBAS, 2.0, haut);
  float u = max(abs(q.y)/ry, 1e-5);
  float pu = pow(u, qq);
  // bas du visage avancé vers la caméra (menton) : invisible de face, mesuré sur les poses inclinées
  float ub = max(q.y, 0.0)/RBAS;
  float zc = KZ*RX*pow(ub, NZ), dzc = NZ*KZ*RX*pow(ub, NZ - 1.0)/RBAS;
  float qz = q.z - zc;
  float F = (q.x*q.x + qz*qz)/(RX*RX) + pu - 1.0;
  g = vec3(2.0*q.x/(RX*RX), qq*pu/u*sign(q.y)/ry - 2.0*qz*dzc/(RX*RX), 2.0*qz/(RX*RX));
  return F;
}

// forme compacte : la tête devient une boule de rayon uBoule.w centrée en SC (mélange des deux fonctions implicites)
const vec3 SC = vec3(799.5, 360.0, 0.0);
float forme(vec3 p, out vec3 g){
  float F = oeuf(p, g);
  float t = uBoule.y;
  if(t <= 0.0) return F;
  vec3 q = p - SC; float R = uBoule.w;
  g = mix(g, 2.0*q/(R*R), t);
  return mix(F, dot(q, q)/(R*R) - 1.0, t);
}

float sdEllipse(vec2 p, vec2 ab){
  float k0 = length(p/ab); float k1 = length(p/(ab*ab));
  return k0*(k0-1.0)/max(k1,1e-5);
}
float sdStade(vec2 p, vec2 ab){
  float r = min(ab.x, ab.y);
  vec2 q = abs(p) - ab + r;
  return length(max(q,0.0)) + min(max(q.x,q.y),0.0) - r;
}
// distance signée à un oeil (px modèle) ; cote = -1 oeil gauche à l'écran, +1 oeil droit
// oeil : x = distance signée à la forme, y = position par rapport aux paupières (> 0 : caché)
vec2 oeil(vec2 q, float b, float cote, float sourire){
  float k = smoothstep(0.0, 0.35, b);
  q.y -= 10.0*sourire;                         // le sourire abaisse l'oeil entier (mesuré : ~10 px à pleine valeur)
  float ang = -cote*INCL*(1.0-k);
  float c = cos(ang), s = sin(ang);
  vec2 q0 = q;                                 // repère de l'écran : la paupière ne suit pas l'inclinaison de l'oeil
  q = vec2(c*q.x - s*q.y, s*q.x + c*q.y);
  float a = mix(A0, A1, 1.0 - (1.0-b)*(1.0-b))*uForme.x;
  float h = max(B0*(1.0-b)*uForme.y, 2.6);     // paupière close : trait de ~4 px (mesuré sur 211 et 656)
  float d = mix(sdEllipse(q, vec2(a,h)), sdStade(q, vec2(a,h)), k);
  float xo = q0.x*cote;                        // > 0 vers l'extérieur du visage
  float lid = -1e4;
  // sourire des yeux : la paupière basse remonte en arc, plus haut au milieu ; les coins restent ouverts (croissant)
  // sourire des yeux (vidéo, Warm et Delighted) : un dôme épais dont le bas remonte un peu au milieu, en croissant
  if(sourire > 0.0){ float xa = clamp(q0.x/a, -1.0, 1.0); lid = q0.y - h*(1.0 - sourire*(0.92 + 0.6*(1.0 - xa*xa))); }
  // paupière haute (triste, en colère, pensif) : ligne inclinée qui masque le haut de l'oeil et son halo
  if(uForme.z > 0.0) lid = max(lid, -h + 2.0*h*uForme.z + uForme.w*xo - q0.y);
  return vec2(d, lid);
}

// la paupière du sourire recouvre l'oeil ET son halo : pas de lueur sous le trait (observé sur l'original)
float lueur(vec2 o, float w){
  float coeur = clamp(0.5 - o.x/w, 0.0, 1.0);
  float halo = uHalo.x*exp(-max(o.x,0.0)/max(uHalo.y,0.1));
  return max(coeur, halo)*(1.0 - clamp(0.5 + o.y/w, 0.0, 1.0));
}

// yeux posés à plat sur l'écran (2,5D) : la tête tourne, l'oeil suit sans s'écraser en hauteur
vec3 yeux(vec2 m, vec3 c, float pxm){
  float w = max(pxm, 0.8);
  float l = max(lueur(oeil(uJG*(m - uCentres.xy), uYeux.y, -1.0, uYeux.z), w),
                lueur(oeil(uJD*(m - uCentres.zw), uYeux.x,  1.0, uYeux.z), w));
  return mix(c, vec3(1.0), l);
}

// rayon effilé partant du centre vers +y : rayon r1 à la base, r2 à la pointe, longueur h
float sdRayon(vec2 p, float r1, float r2, float h){
  p.x = abs(p.x);
  float b = (r1 - r2)/h, a = sqrt(1.0 - b*b), k = dot(p, vec2(-b, a));
  if(k < 0.0) return length(p) - r1;
  if(k > a*h) return length(p - vec2(0.0, h)) - r2;
  return dot(p, vec2(a, b)) - r1;
}
// étoile à douze rayons inégaux, rayon extérieur 1
float sdEtoile(vec2 p){
  const float ANG[12] = float[12](0.0, 0.07, -0.05, 0.03, -0.09, 0.05, 0.0, -0.03, 0.07, -0.07, 0.03, -0.02);
  const float LON[12] = float[12](1.0, 0.80, 0.94, 0.72, 0.90, 0.78, 1.0, 0.75, 0.92, 0.84, 0.97, 0.70);
  float d = 1e4;
  for(int k = 0; k < 12; k++){
    // la rotation fait glisser les branches dans le contour du logo : à chaque douzième de tour, le logo exact
    float f = float(k) + uEtoile.z/0.5235988, t = fract(f);
    int i = int(mod(floor(f), 12.0)), j = (i + 1) % 12;
    // vague : chaque branche s'étire puis se rétracte à son tour (bosse adoucie qui fait le tour de l'étoile)
    float v = pow(0.5 + 0.5*cos(6.2831853*(uEtoile.x - float(k)/12.0)), 3.0);
    float lon = mix(LON[i], LON[j], t)*(1.0 + uEtoile.y*(0.45*v - 0.15));
    float a = f*0.5235988 + mix(ANG[i], ANG[j], t), c = cos(a), s = sin(a);
    vec2 q = vec2(c*p.x + s*p.y, -s*p.x + c*p.y);
    d = min(d, sdRayon(q, 0.165, 0.10, lon - 0.10));
  }
  return d;
}

vec3 couleurTete(vec3 p, vec3 nMonde, float pxm){
  vec2 uv = (p.xy - uZoneTete.xy)/(uZoneTete.zw - uZoneTete.xy);
  vec3 c = peau(p.xy, texture(uTexTete, uv).rgb);
  float ndv = clamp(nMonde.z, 0.0, 1.0);
  c = bossesTete(c, p, ndv, pxm);
  c = mix(c, vec3(1.0), uRim.x*pow(1.0-ndv, uRim.y));
  if(uLogo.w > 0.5){
    // décalque sur la surface : il tourne avec la tête ; bord adouci selon le raccourci de la surface
    float d = sdEtoile((p.xy - uLogo.xy)/uLogo.z)*uLogo.z;
    float w = max(pxm, 0.8)/max(ndv, 0.25);
    float l = max(clamp(0.5 - d/w, 0.0, 1.0), 0.5*uHalo.x*exp(-max(d, 0.0)/max(uHalo.y, 0.1)));
    c = mix(c, vec3(1.0), l);
  }
  return c;
}

// lancer de rayon orthographique sur la tête (repère local) ; dHors, pHors : distance et point le plus proche
// quand le rayon manque la tête (les piquants en naissent)
bool tete(vec2 m, float pxm, out vec3 coul, out float alpha, out float dHors, out vec3 pHors){
  mat3 inv = transpose(uRot);
  vec3 ro = inv*(vec3(m - uDecal, 900.0) - uPivot) + uPivot;
  vec3 rd = inv*vec3(0.0,0.0,-1.0);
  vec3 cen = vec3(CX, 335.0, 0.0); float R = 300.0;
  vec3 oc = ro - cen; float b = dot(oc, rd); float h = b*b - (dot(oc,oc) - R*R);
  alpha = 0.0; coul = vec3(1.0); dHors = 1e4; pHors = ro;
  if(h < 0.0) return false;
  h = sqrt(h);
  float t = -b - h, tFin = -b + h;
  float dMin = 1e9; vec3 pMin = ro; vec3 g;
  for(int i=0;i<96;i++){
    vec3 p = ro + rd*t;
    float F = forme(p, g);
    float d = F/max(length(g),1e-5);
    if(d < dMin){ dMin = d; pMin = p; }
    if(d < 0.02){
      vec3 n = normalize(g);
      coul = couleurTete(p, uRot*n, pxm); alpha = 1.0; dHors = -1.0; pHors = p; return true;
    }
    t += max(d*(dMin < 60.0 ? 0.6 : 0.9), 0.15);   // pas plus courts près du contour : la distance y sert aux piquants
    if(t > tFin) break;
  }
  dHors = dMin; pHors = pMin;
  float w = max(pxm, 1.2);
  if(dMin < 2.0*w){
    forme(pMin, g);
    vec3 n = normalize(g);
    coul = couleurTete(pMin, uRot*n, pxm);
    alpha = clamp(0.5 - dMin/w, 0.0, 1.0);
    return true;
  }
  return false;
}

// collier d'Abattu (vidéo, Deflated) : des perles mates vert pâle pendues juste sous la mâchoire, la tête passe devant
// celles du milieu. Celles des côtés passent derrière celles du milieu ; un bord adouci sépare deux perles qui se
// touchent. Rend couleur et couverture.
vec4 collier(vec2 m, float pxm){
  vec4 r = vec4(0.0);
  if(uAspect.z < 0.01) return r;
  const int ORDRE[7] = int[7](0, 6, 1, 5, 2, 4, 3);
  // au-delà de 1, les perles grossissent et s'écartent d'autant (vidéo : environ 13 % de la largeur de la tête) ;
  // celles des bouts passent alors derrière le cou
  float e = max(uAspect.z, 1.0);
  for(int k=0; k<7; k++){
    float dx = 28.0*e*(float(ORDRE[k]) - 3.0);
    if(abs(dx) > 120.0) continue;
    vec2 c = vec2(CX + dx, 615.0 + 14.0*e*(1.0 - dx*dx/(8100.0*e*e)));   // en arc sous le menton baissé, plus bas au milieu
    float R = 12.5*uAspect.z;
    vec2 q = (m - c)/max(R, 1e-3);
    float rr = dot(q, q);
    float a = clamp((1.0 - sqrt(rr))*R/pxm + 0.5, 0.0, 1.0);
    if(a <= 0.0) continue;
    vec3 n = vec3(q, sqrt(max(0.0, 1.0 - rr)));
    float l = 0.80 + 0.24*dot(n, normalize(vec3(-0.35, -0.55, 0.76)));
    vec3 cp = vec3(0.76, 0.82, 0.70)*l;                          // mat : aucun reflet
    cp *= 1.0 - 0.16*smoothstep(0.7, 1.0, sqrt(rr));            // bord à peine ombré
    r = vec4(mix(r.rgb, cp, a), max(r.a, a*min(uAspect.z, 1.0)));
  }
  return r;
}

// buste : corps, collier, piquants, tête et yeux. Forme compacte : le cou et les épaules se résorbent vers l'ancre,
// sous le menton, pendant que la tête s'arrondit en boule ; tout reste d'un seul tenant.
vec3 buste(vec2 m0, float pxm){
  vec3 col = vec3(1.0);
  // le haut du cou suit le lacet de la tête (mesuré : 0,18 px par px au-dessus de y = 700, par radian)
  vec2 m = m0 - vec2(uLacet*0.18*max(0.0, 700.0 - m0.y), 0.0);
  float L = uPiquants.x, densite = uPiquants.y, sp = max(uBrins.y, 2.0);
  vec3 cT; float aT, dT; vec3 pT;
  bool surTete = tete(m0, pxm, cT, aT, dT, pT);
  float kb = uBoule.x;
  if(kb > 0.004){
    vec2 A = vec2(CX, uBoule.z);
    vec2 mb = A + (m - A)/kb;                     // repère du corps entier
    float pb = pxm/kb, w = max(pxm, 1.2)/kb;
    // piquants du corps : tout le contour seulement (ni crâne, ni crête) ; courts sur le cou en colère
    float Lc = L*(1.0 - uPiquants.z)*(1.0 - uPiquants.w)*mix(0.75, 0.32, uAspect.y);
    float marge = w + Lc, tPoly = 0.0;
    float d = (mb.x < uBoite.x - marge || mb.x > uBoite.z + marge || mb.y < uBoite.y - marge || mb.y > uBoite.w + marge) ? 1e4 : sdPoly(mb, tPoly);
    // au-dessus de uFondu.x la texture porte déjà le fondu observé ; en dessous, il continue à pente constante
    vec2 mt = vec2(mb.x, min(mb.y, uFondu.x - 2.0));
    vec3 cC = peau(mt, texture(uTexCorps, (mt - uZoneCorps.xy)/(uZoneCorps.zw - uZoneCorps.xy)).rgb);
    float fondu = 1.0;
    if(mb.y > uFondu.x){
      float D = max((3.0 - cC.r - cC.g - cC.b)*255.0, 1.0);
      fondu = clamp(1.0 - (mb.y - uFondu.x)*uFondu.y/D, 0.0, 1.0);
    }
    fondu *= smoothstep(0.02, 0.16, kb);           // un corps réduit à quelques pixels s'efface plutôt que de pendre sous la boule
    if(Lc > 0.5){
      float Nc = floor(uPolyP/sp);
      // flammes (Colère) : sur le cou seulement, les épaules restent lisses comme dans la vidéo
      float Lloc = Lc*mix(1.0, 1.0 - smoothstep(650.0, 730.0, mb.y), uAspect.y);
      vec2 aD = uAspect.y < 0.999 ? duvet(tPoly, d, Lloc*pow(1.0 - uAspect.y, 3.0), uPolyP/Nc, densite, pb, 5.0, Nc) : vec2(0.0);
      if(uAspect.y > 0.001){ vec2 aF = aiguilles(tPoly, d, Lloc*uAspect.y*1.15, pb, uPolyP, 5.0); if(aF.x > aD.x) aD = aF; }
      if(aD.x > 0.0) col = mix(col, brin(cC, aD.y), aD.x*fondu);
    }
    float aC = clamp(0.5 - d/w, 0.0, 1.0)*fondu;
    if(aC > 0.0){
      cC = bossesCorps(cC, mb, d, pb);
      cC = mix(cC, vec3(1.0), 0.2*uFlux.w*smoothstep(-36.0, 0.0, d));   // liseré clair du corps
      col = mix(col, cC, aC);
    }
    vec4 perles = collier(mb, pb);
    col = mix(col, perles.rgb, perles.a);
  }
  // piquants de la tête, devant le cou : abscisse = angle autour du centre de la tête, longueur selon l'endroit
  if(L > 0.5 && dT < 1e3){
    vec3 g; forme(pT, g);
    float Lt = longueurTete(-normalize(g).y);
    float Nt = floor(6.2831853*170.0/sp);
    float tT = (atan(pT.y - YE, pT.x - CX)/6.2831853 + 0.5)*6.2831853*170.0;
    vec2 aTd = uAspect.y < 0.999 ? duvet(tT, dT, Lt*pow(1.0 - uAspect.y, 3.0), 6.2831853*170.0/Nt, densite, pxm, 1.0, Nt) : vec2(0.0);
    if(uAspect.y > 0.001){ vec2 aF = flammes(tT, dT, L*uAspect.y, -normalize(g).y, pxm, 6.2831853*170.0); if(aF.x > aTd.x) aTd = aF; }
    if(aTd.x > 0.0){
      vec2 uv = (pT.xy - uZoneTete.xy)/(uZoneTete.zw - uZoneTete.xy);
      col = mix(col, brin(peau(pT.xy, texture(uTexTete, uv).rgb), aTd.y), aTd.x);
    }
  }
  // Colère : les mèches naissent sous le contour ; entre elles, la surface se creuse d'un sillon d'ombre
  if(surTete && uAspect.y > 0.001 && L > 0.5){
    vec3 g; forme(pT, g); vec3 n = normalize(g);
    float ndv = clamp((uRot*n).z, 0.0, 1.0), din = 165.0*(1.0 - sqrt(1.0 - ndv*ndv));
    if(din < 9.0){
      float haut = -n.y;
      vec2 aR = flammes((atan(pT.y - YE, pT.x - CX)/6.2831853 + 0.5)*6.2831853*170.0, -din, L*uAspect.y, haut, pxm, 6.2831853*170.0);
      cT *= 1.0 - 0.28*uAspect.y*smoothstep(0.25, 0.7, haut)*(1.0 - smoothstep(0.0, 9.0, din))*(1.0 - aR.x);
    }
  }
  if(surTete) col = mix(col, yeux(m0, cT, pxm), aT);
  return col;
}

void main(){
  vec2 P = mix(uRegion.xy, uRegion.zw, vec2(vUv.x, 1.0 - vUv.y));
  float px = (uRegion.z - uRegion.x)/uTaille.x;
  vec3 col = vec3(0.086);
  if(P.x >= uVue.x && P.x <= uVue.z && P.y >= uVue.y && P.y <= uVue.w){
    vec2 m = (P - uContenu.yz)/uContenu.x;
    float pxm = px/uContenu.x;
    // apparition : la tête précède le cou, les épaules suivent (exposant relevé sur l'original)
    float g = mix(0.8, 1.0, smoothstep(450.0, 620.0, m.y)) + 0.35*smoothstep(620.0, 850.0, m.y);
    col = mix(vec3(1.0), buste(m, pxm), pow(uOpacite, g));
    if(uRepere.w > 0.5){
      vec2 r = abs(m - uRepere.xy);
      float cote = uRepere.z;
      float bord = abs(max(r.x, r.y) - cote);
      float coin = step(cote*0.45, min(r.x, r.y));
      float centre = step(max(r.x,r.y), 1.0);
      float trait = (1.0 - smoothstep(0.35, 0.9, bord)) * coin + centre;
      col = mix(col, vec3(0.42,0.50,0.66), clamp(trait,0.0,1.0)*0.9);
    }
  }
  if(uAvecUI > 0.5){
    vec4 ui = texture(uUI, (P - uRegion.xy)/(uRegion.zw - uRegion.xy));
    col = mix(col, ui.rgb, ui.a);
  }
  sortie = vec4(col, 1.0);
}`;

  const SCENE = `#version 300 es
precision highp float;
out vec4 sortie;
uniform sampler2D uPlan; uniform vec4 uRegion;
uniform mat3 uHinv;        // écran -> plan
uniform vec3 uW;           // 3e ligne de l'homographie plan -> écran (profondeur relative)
uniform vec4 uFlou;        // base (px), force (px), profondeur au point net, maximum (px)
uniform vec2 uEcran; uniform vec3 uFond;
vec3 echant(vec2 s){
  vec3 p = uHinv*vec3(s,1.0); vec2 P = p.xy/p.z;
  vec2 uv = (P - uRegion.xy)/(uRegion.zw - uRegion.xy);
  if(uv.x<0.0||uv.y<0.0||uv.x>1.0||uv.y>1.0) return uFond;
  return texture(uPlan, vec2(uv.x, 1.0-uv.y)).rgb;
}
void main(){
  vec2 s = vec2(gl_FragCoord.x, uEcran.y - gl_FragCoord.y);
  vec3 p = uHinv*vec3(s,1.0); vec2 P = p.xy/p.z;
  float w = dot(uW, vec3(P,1.0));
  float r = clamp(uFlou.x + uFlou.y*abs(w - uFlou.z)/max(w,1e-4), 0.0, uFlou.w);
  vec3 c;
  if(r < 0.35) c = echant(s);
  else {
    // nombre d'échantillons croissant avec le rayon, spirale tournée d'un angle propre au pixel : plus de bandes aux grands flous
    c = vec3(0.0); int N = int(clamp(r*2.2, 24.0, 96.0));
    float rot = 6.2831853*fract(sin(dot(floor(s), vec2(12.9898, 78.233)))*43758.5453);
    for(int i=0;i<96;i++){
      if(i >= N) break;
      float rr = r*sqrt((float(i)+0.5)/float(N));
      float th = float(i)*2.39996323 + rot;
      c += echant(s + rr*vec2(cos(th), sin(th)));
    }
    c /= float(N);
  }
  sortie = vec4(c,1.0);
}`;

  function compiler(gl, type, src) {
    const sh = gl.createShader(type); gl.shaderSource(sh, src); gl.compileShader(sh);
    if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(sh));
    return sh;
  }
  function programme(gl, fs) {
    const p = gl.createProgram();
    gl.attachShader(p, compiler(gl, gl.VERTEX_SHADER, SOMMET));
    gl.attachShader(p, compiler(gl, gl.FRAGMENT_SHADER, fs));
    gl.bindAttribLocation(p, 0, 'aPos'); gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const u = {}; const n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS);
    for (let i = 0; i < n; i++) { const nom = gl.getActiveUniform(p, i).name.replace('[0]', ''); u[nom] = gl.getUniformLocation(p, nom); }
    return { p, u };
  }
  function chargerImage(src) {
    return new Promise((ok, ko) => { const im = new Image(); im.onload = () => ok(im); im.onerror = ko; im.src = src; });
  }
  function texture(gl, source, lisse) {
    const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, source);
    const f = lisse === false ? gl.NEAREST : gl.LINEAR;
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, f); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, f);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return t;
  }

  // rotation tête (y vers le bas) : R = Rz(roulis) . Rx(tangage) . Ry(lacet), mêmes conventions que l'ajustement
  function rotation(lacet, tangage, roulis) {
    const cy = Math.cos(lacet), sy = Math.sin(lacet), cp = Math.cos(tangage), sp = Math.sin(tangage), cr = Math.cos(roulis), sr = Math.sin(roulis);
    const Ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]];
    const Rx = [[1, 0, 0], [0, cp, -sp], [0, sp, cp]];
    const Rz = [[cr, -sr, 0], [sr, cr, 0], [0, 0, 1]];
    const mul = (A, B) => A.map((l, i) => B[0].map((_, j) => l[0] * B[0][j] + l[1] * B[1][j] + l[2] * B[2][j]));
    return mul(Rz, mul(Rx, Ry));
  }
  // centre de chaque oeil projeté à l'écran, et matrice écran -> oeil (colonnes pour mat2)
  // decal : déplacement des yeux sur le visage (px modèle), pour un regard qui part de côté sans tourner la tête
  function reperesYeux(R, pose, decal) {
    const y = YEUX.y + decal[1];
    const u = (y - TETE.ye) / TETE.rBas, pu = Math.pow(Math.abs(u), TETE.qBas);
    const out = { centres: [], jG: null, jD: null };
    for (const cote of [-1, 1]) {
      const zc = TETE.menton * TETE.rx * Math.pow(Math.max(0, u), TETE.mentonExp);
      const x = cote * YEUX.dx + decal[0], z = zc + TETE.rx * Math.sqrt(Math.max(0, 1 - pu - (x * x) / (TETE.rx * TETE.rx)));
      const p = [TETE.cx + x - PIVOT[0], y - PIVOT[1], z - PIVOT[2]];
      const w = R.map((l) => l[0] * p[0] + l[1] * p[1] + l[2] * p[2]);
      out.centres.push(w[0] + PIVOT[0] + pose[3], w[1] + PIVOT[1] + pose[4]);
      const t = [1, 0, -x / (z - zc)];                                    // tangente horizontale de la surface
      const a = R[0][0] * t[0] + R[0][2] * t[2], c = R[1][0] * t[0] + R[1][2] * t[2];
      const b = -Math.sin(pose[2]), d = Math.cos(pose[2]);          // verticale : roulis seul
      const det = a * d - b * c;
      const inv = [d / det, -c / det, -b / det, a / det];          // colonnes de l'inverse
      if (cote < 0) out.jG = inv; else out.jD = inv;
    }
    return out;
  }
  const colonnes = (M) => [M[0][0], M[1][0], M[2][0], M[0][1], M[1][1], M[2][1], M[0][2], M[1][2], M[2][2]];

  // homographie qui envoie les 4 points src sur les 4 points dst
  function homographie(src, dst) {
    const A = [], b = [];
    for (let k = 0; k < 4; k++) {
      const [x, y] = src[k], [u, v] = dst[k];
      A.push([x, y, 1, 0, 0, 0, -u * x, -u * y]); b.push(u);
      A.push([0, 0, 0, x, y, 1, -v * x, -v * y]); b.push(v);
    }
    for (let i = 0; i < 8; i++) {
      let p = i; for (let r = i + 1; r < 8; r++) if (Math.abs(A[r][i]) > Math.abs(A[p][i])) p = r;
      [A[i], A[p]] = [A[p], A[i]]; [b[i], b[p]] = [b[p], b[i]];
      for (let r = 0; r < 8; r++) if (r !== i) {
        const f = A[r][i] / A[i][i];
        for (let c = i; c < 8; c++) A[r][c] -= f * A[i][c];
        b[r] -= f * b[i];
      }
    }
    const h = b.map((v, i) => v / A[i][i]);
    return [[h[0], h[1], h[2]], [h[3], h[4], h[5]], [h[6], h[7], 1]];
  }
  function inverse3(m) {
    const [a, b, c] = m[0], [d, e, f] = m[1], [g, h, i] = m[2];
    const A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
    const det = a * A + b * B + c * C;
    return [[A / det, -(b * i - c * h) / det, (b * f - c * e) / det],
            [B / det, (a * i - c * g) / det, -(a * f - c * d) / det],
            [C / det, -(a * h - b * g) / det, (a * e - b * d) / det]];
  }
  const appliquer = (H, x, y) => { const w = H[2][0] * x + H[2][1] * y + H[2][2]; return [(H[0][0] * x + H[0][1] * y + H[0][2]) / w, (H[1][0] * x + H[1][1] * y + H[1][2]) / w, w]; };

  // conserver : garder le tampon entre deux images (captures du mode film) ; inutile en interactif, et coûteux sur téléphone
  async function creer(canvas, donnees, conserver = true) {
    const gl = canvas.getContext('webgl2', { antialias: false, preserveDrawingBuffer: conserver, premultipliedAlpha: false });
    if (!gl) throw new Error('WebGL2 indisponible');
    const progPlan = programme(gl, PLAN), progScene = programme(gl, SCENE);
    const vbo = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, -1, 1, 1, -1, 1, 1]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    const [imC, imT] = await Promise.all([chargerImage(donnees.textures.corps), chargerImage(donnees.textures.tete)]);
    const texCorps = texture(gl, imC), texTete = texture(gl, imT);
    const poly = new Float32Array(128); donnees.polygone.forEach((p, i) => { poly[2 * i] = p[0]; poly[2 * i + 1] = p[1]; });
    const nPoly = donnees.polygone.length;
    // abscisse curviligne de chaque sommet : le duvet du corps pousse le long du contour
    const polyS = new Float32Array(64); let polyP = 0;
    donnees.polygone.forEach((p, i) => { if (i) polyP += Math.hypot(p[0] - donnees.polygone[i - 1][0], p[1] - donnees.polygone[i - 1][1]); polyS[i] = polyP; });
    polyP += Math.hypot(donnees.polygone[0][0] - donnees.polygone[nPoly - 1][0], donnees.polygone[0][1] - donnees.polygone[nPoly - 1][1]);
    const xs = donnees.polygone.map((p) => p[0]), ys = donnees.polygone.map((p) => p[1]);
    const boite = [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)];
    let fbo = null, texPlan = null, taillePlan = [0, 0];
    let texUI = null;
    const ui1 = new Uint8Array([0, 0, 0, 0]);
    texUI = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, texUI);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, ui1);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);

    function cible(w, h) {
      if (taillePlan[0] === w && taillePlan[1] === h) return;
      if (fbo) { gl.deleteFramebuffer(fbo); gl.deleteTexture(texPlan); }
      texPlan = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, texPlan);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      fbo = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fbo);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, texPlan, 0);
      taillePlan = [w, h];
    }

    /*
     * e : état complet d'une image
     *   region [x0,y0,x1,y1], echelle (pixels de cible par unité de plan), vue [x0,y0,x1,y1],
     *   contenu [s,Tx,Ty], pose [lacet,tangage,roulis,dx,dy], yeux [l,r,sourire], halo [i,l],
     *   opacite, repere [x,y,taille,visible], ui (canvas ou null), uiNeuve (bool),
     *   coins (4 points écran de la vue) ou null, flou [base, force, xNet, yNet, max], fond [r,g,b],
     *   logo [x, y, rayon, visible] facultatif, dans le repère local de la tête,
     *   forme [échelle largeur, échelle hauteur, paupière haute, pente], etoile [phase, amplitude, rotation],
     *   decalYeux [dx, dy] : facultatifs (émotions de la version interactive)
     */
    function rendre(e) {
      const W = canvas.width, Hc = canvas.height;
      const rw = e.region[2] - e.region[0], rh = e.region[3] - e.region[1];
      const tw = Math.max(1, Math.round(rw * e.echelle)), th = Math.max(1, Math.round(rh * e.echelle));
      // sans flou, sans homographie et à la taille de l'écran, la passe « scène » recopie le plan pixel pour pixel :
      // le plan se dessine alors directement à l'écran (même image, une passe plein écran de moins)
      // (une région de la taille du canvas, vue comprise, se dessine aussi en direct : le canvas réduit à la boule)
      const direct = !e.coins && e.flou[4] < 0.35 && tw === W && th === Hc && e.region.every((v, i) => e.vue[i] === v);
      if (!direct) cible(tw, th);
      if (e.ui && e.uiNeuve) {
        gl.bindTexture(gl.TEXTURE_2D, texUI);
        gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, e.ui);
      }
      // passe 1 : plan
      gl.bindFramebuffer(gl.FRAMEBUFFER, direct ? null : fbo); gl.viewport(0, 0, tw, th);
      const P = progPlan; gl.useProgram(P.p); const u = P.u;
      gl.uniform4fv(u.uRegion, e.region); gl.uniform2f(u.uTaille, tw, th);
      gl.uniform4fv(u.uVue, e.vue); gl.uniform3fv(u.uContenu, e.contenu);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, texUI); gl.uniform1i(u.uUI, 0);
      gl.uniform1f(u.uAvecUI, e.ui ? 1 : 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, texCorps); gl.uniform1i(u.uTexCorps, 1);
      gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_2D, texTete); gl.uniform1i(u.uTexTete, 2);
      gl.uniform4fv(u.uZoneTete, donnees.textures.teteZone); gl.uniform4fv(u.uZoneCorps, donnees.textures.corpsZone);
      gl.uniform2fv(u.uPoly, poly); gl.uniform1i(u.uPolyN, nPoly); gl.uniform4fv(u.uBoite, boite);
      const R = rotation(e.pose[0], e.pose[1], e.pose[2]);
      gl.uniformMatrix3fv(u.uRot, false, colonnes(R));
      gl.uniform3fv(u.uPivot, PIVOT); gl.uniform2f(u.uDecal, e.pose[3], e.pose[4]); gl.uniform1f(u.uLacet, e.pose[0]);
      gl.uniform3fv(u.uYeux, e.yeux); gl.uniform2fv(u.uHalo, e.halo);
      gl.uniform1f(u.uOpacite, e.opacite); gl.uniform4fv(u.uRepere, e.repere || [0, 0, 0, 0]); gl.uniform4fv(u.uLogo, e.logo || [0, 0, 0, 0]);
      gl.uniform2fv(u.uFondu, e.fondu); gl.uniform2fv(u.uRim, e.rim);
      gl.uniform4fv(u.uForme, e.forme || [1, 1, 0, 0]); gl.uniform3fv(u.uEtoile, e.etoile || [0, 0, 0]);
      // sans palette (mode film), la texture d'origine, sans duvet ni forme compacte
      const pal = e.palette;
      gl.uniform3fv(u.uPalA, pal ? pal[0] : [1, 1, 1]); gl.uniform3fv(u.uPalB, pal ? pal[1] : [1, 1, 1]); gl.uniform3fv(u.uPalC, pal ? pal[2] : [1, 1, 1]);
      gl.uniform4fv(u.uFlux, pal ? [e.temps || 0, e.flux ?? 0.5, e.lum ?? 1, e.melange ?? 1] : [0, 0, 1, 0]);
      gl.uniform4fv(u.uPiquants, e.piquants || [0, 0, 0, 0]);
      gl.uniform4fv(u.uAspect, e.aspect || [0, 0, 0, 0]);
      gl.uniform4fv(u.uBrins, e.brins || [0.5, 7, 0.5, 0]);
      gl.uniform4fv(u.uBoule, e.boule || [1, 0, 568, 180]);
      gl.uniform1fv(u.uPolyS, polyS); gl.uniform1f(u.uPolyP, polyP);
      const Y = reperesYeux(R, e.pose, e.decalYeux || [0, 0]);
      gl.uniform4fv(u.uCentres, Y.centres); gl.uniformMatrix2fv(u.uJG, false, Y.jG); gl.uniformMatrix2fv(u.uJD, false, Y.jD);
      gl.drawArrays(gl.TRIANGLES, 0, 6);
      if (direct) return [[1, 0, 0], [0, 1, 0], [0, 0, 1]];   // homographie identité
      // passe 2 : scène
      gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0, 0, W, Hc);
      const S = progScene; gl.useProgram(S.p);
      const v = e.vue;
      const H = e.coins ? homographie([[v[0], v[1]], [v[2], v[1]], [v[2], v[3]], [v[0], v[3]]], e.coins)
                        : [[W / (v[2] - v[0]), 0, -v[0] * W / (v[2] - v[0])], [0, Hc / (v[3] - v[1]), -v[1] * Hc / (v[3] - v[1])], [0, 0, 1]];
      const Hi = inverse3(H);
      const wNet = appliquer(H, e.flou[2], e.flou[3])[2];
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, texPlan); gl.uniform1i(S.u.uPlan, 0);
      gl.uniform4fv(S.u.uRegion, e.region);
      gl.uniformMatrix3fv(S.u.uHinv, false, colonnes(Hi));
      gl.uniform3f(S.u.uW, H[2][0] / wNet, H[2][1] / wNet, H[2][2] / wNet);
      gl.uniform4f(S.u.uFlou, e.flou[0], e.flou[1], 1.0, e.flou[4]);
      gl.uniform2f(S.u.uEcran, W, Hc); gl.uniform3fv(S.u.uFond, e.fond || [0.086, 0.086, 0.086]);
      gl.drawArrays(gl.TRIANGLES, 0, 6);
      return H;
    }
    return { rendre, gl, homographie, inverse3, appliquer, TETE, YEUX, PIVOT };
  }

  global.Personnage = { creer, rotation };
})(window);
