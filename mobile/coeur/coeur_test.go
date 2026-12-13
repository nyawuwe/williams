package coeur

import (
	"bytes"
	"context"
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/store"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
)

const cleEssai = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"

// numéros fictifs : le propriétaire de l'essai et un autre compte
const (
	proprioEssai = "10000000001"
	autreEssai   = "10000000002"
)

func vider() {
	for {
		select {
		case <-evts:
		default:
			return
		}
	}
}

func message(chat types.JID, id, texte string) *events.Message {
	return &events.Message{
		Info: types.MessageInfo{MessageSource: types.MessageSource{Chat: chat, Sender: types.NewADJID(proprioEssai, 0, 0), IsFromMe: true},
			ID: id, Timestamp: time.Unix(1795849451, 0)},
		Message: &waE2E.Message{Conversation: proto.String(texte)},
	}
}

func TestMagasinChiffreEtPerimetre(t *testing.T) {
	dossier := t.TempDir()
	if e := Demarrer(dossier, cleEssai); e != "" {
		t.Fatalf("démarrage : %s", e)
	}
	defer Arreter()
	vider()
	var etat map[string]any
	_ = json.Unmarshal([]byte(Etat()), &etat)
	if etat["appaire"] != false || etat["rejeu"] != false || etat["numero"] != "" {
		t.Fatalf("état initial : %v", etat)
	}
	// avant l'appairage, aucune conversation n'est celle du propriétaire
	if m.estSoi(types.NewJID(proprioEssai, types.DefaultUserServer)) {
		t.Fatal("une conversation est acceptée avant l'appairage")
	}

	// appareil lié au compte de l'essai : le propriétaire est lu dans le magasin, pas dans le code
	lie := types.NewADJID(proprioEssai, 0, 3)
	m.cli.Store.ID = &lie
	soi := m.soi()
	if soi.User != proprioEssai {
		t.Fatalf("propriétaire : %v", soi)
	}

	// une autre conversation : rien n'est gardé, rien n'est émis
	autre := types.NewJID(autreEssai, types.DefaultUserServer)
	m.surMessage(message(autre, "AUTRE0001", "secret d'un autre"), true)
	m.surMessage(message(types.NewJID("12036302", types.GroupServer), "GROUPE001", "groupe"), true)
	m.surMessage(message(types.StatusBroadcastJID, "STATUT001", "statut"), true)
	// la conversation du propriétaire avec lui-même : gardée et émise
	m.surMessage(message(soi, "SOI00001", "MARQUEUR-EN-CLAIR techlead bonjour"), true)
	var lignes []Ligne
	_ = json.Unmarshal([]byte(Fil(0, 100)), &lignes)
	if len(lignes) != 1 || lignes[0].ID != "SOI00001" || lignes[0].Appareil != 0 {
		t.Fatalf("fil : %+v", lignes)
	}
	ev := Attendre(100)
	if !strings.Contains(ev, "SOI00001") || !strings.Contains(ev, "\"type\":\"message\"") {
		t.Fatalf("événement : %q", ev)
	}
	if ev2 := Attendre(50); ev2 != "" && strings.Contains(ev2, "AUTRE") {
		t.Fatalf("une autre conversation a été émise : %q", ev2)
	}

	// réaction, modification et suppression ne touchent que le message visé
	reac := &events.Message{Info: types.MessageInfo{MessageSource: types.MessageSource{Chat: soi, IsFromMe: true}, ID: "REAC0001"},
		Message: &waE2E.Message{ReactionMessage: &waE2E.ReactionMessage{Key: &waCommon.MessageKey{ID: proto.String("SOI00001")}, Text: proto.String("👍")}}}
	m.surMessage(reac, true)
	_ = json.Unmarshal([]byte(Fil(0, 100)), &lignes)
	if len(lignes) != 1 || lignes[0].Reaction != "👍" {
		t.Fatalf("réaction : %+v", lignes)
	}
	_ = json.Unmarshal([]byte(Etat()), &etat)
	if etat["numero"] != proprioEssai {
		t.Fatalf("numéro de l'état : %v", etat)
	}
	m.cli.Store.ID = nil // la suite de l'essai se fait sans appareil lié

	// essais : rejeu, avec une pièce locale
	piece := filepath.Join(t.TempDir(), "donnees.json")
	_ = os.WriteFile(piece, []byte(`{"faucon":1}`), 0o600)
	rejeu := filepath.Join(t.TempDir(), "rejouer.json")
	_ = os.WriteFile(rejeu, []byte(`[{"id":"3EB0AAAA","ts":1795849000000,"appareil":-1,"texte":"Faucon : ancien","type":"texte"},
		{"id":"3EB0BBBB","ts":1795849500000,"appareil":-1,"texte":"","type":"document","nom":"faucon-donnees-2026-11-28-0842.json","mime":"application/json","fichier":`+jsonChaine(piece)+`}]`), 0o600)
	var r map[string]any
	_ = json.Unmarshal([]byte(Rejouer(rejeu)), &r)
	if r["nombre"] != float64(2) {
		t.Fatalf("rejeu : %v", r)
	}
	_ = json.Unmarshal([]byte(Fil(0, 100)), &lignes)
	if len(lignes) != 3 || lignes[0].ID != "3EB0AAAA" || lignes[2].ID != "3EB0BBBB" {
		t.Fatalf("ordre du fil : %+v", lignes)
	}
	var med map[string]string
	_ = json.Unmarshal([]byte(Media("3EB0BBBB")), &med)
	if !strings.HasSuffix(med["chemin"], ".json") {
		t.Fatalf("média du rejeu : %v", med)
	}
	if !strings.Contains(Media("../../etc"), "erreur") {
		t.Fatal("un identifiant dangereux est accepté")
	}
	_ = json.Unmarshal([]byte(Etat()), &etat)
	if etat["rejeu"] != true {
		t.Fatalf("rejeu non signalé : %v", etat)
	}
	if !strings.Contains(Envoyer("techlead test", ""), "erreur") {
		t.Fatal("un envoi sans appairage n'a pas été refusé")
	}

	// chiffrement au repos : ni en-tête SQLite, ni texte en clair, dans aucun fichier du magasin
	Arreter()
	for _, n := range []string{nomBase, nomBase + "-wal"} {
		b, err := os.ReadFile(filepath.Join(dossier, n))
		if err != nil {
			continue
		}
		if bytes.HasPrefix(b, []byte("SQLite format 3")) || bytes.Contains(b, []byte("MARQUEUR-EN-CLAIR")) ||
			bytes.Contains(b, []byte("faucon-donnees")) {
			t.Fatalf("%s est lisible en clair", n)
		}
	}
	// une autre clé n'ouvre pas le magasin
	if e := Demarrer(dossier, strings.Repeat("ab", 32)); e == "" {
		Arreter()
		t.Fatal("le magasin s'ouvre avec une autre clé")
	}
	// la bonne clé le rouvre, données intactes
	if e := Demarrer(dossier, cleEssai); e != "" {
		t.Fatalf("réouverture : %s", e)
	}
	_ = json.Unmarshal([]byte(Fil(0, 100)), &lignes)
	if len(lignes) != 3 {
		t.Fatalf("après réouverture : %d lignes", len(lignes))
	}
	for _, n := range []string{"", "12", "0010000000001", "+1 abc 2345678", strings.Repeat("9", 16)} {
		if !strings.Contains(Appairer(n), "numéro invalide") {
			t.Fatalf("un numéro invalide est accepté à l'appairage : %q", n)
		}
	}
}

type lidsEssai struct {
	gardes []store.LIDMapping
}

func (l *lidsEssai) PutManyLIDMappings(_ context.Context, m []store.LIDMapping) error {
	l.gardes = append(l.gardes, m...)
	return nil
}
func (l *lidsEssai) PutLIDMapping(_ context.Context, lid, pn types.JID) error {
	l.gardes = append(l.gardes, store.LIDMapping{LID: lid, PN: pn})
	return nil
}
func (l *lidsEssai) GetPNForLID(context.Context, types.JID) (types.JID, error) { return types.EmptyJID, nil }
func (l *lidsEssai) GetLIDForPN(context.Context, types.JID) (types.JID, error) { return types.EmptyJID, nil }
func (l *lidsEssai) GetManyLIDsForPNs(context.Context, []types.JID) (map[types.JID]types.JID, error) {
	return nil, nil
}

func TestMagasinsRestreints(t *testing.T) {
	dedans := &lidsEssai{}
	ctx := context.Background()
	autreLID, autrePN := types.NewJID("111", types.HiddenUserServer), types.NewJID(autreEssai, types.DefaultUserServer)
	soiLID, soiPN := types.NewJID("222", types.HiddenUserServer), types.NewJID(proprioEssai, types.DefaultUserServer)
	// propriétaire encore inconnu : rien n'est gardé
	_ = (lidsFiltres{dedans: dedans, compte: func() string { return "" }}).PutLIDMapping(ctx, soiLID, soiPN)
	if len(dedans.gardes) != 0 {
		t.Fatalf("correspondance gardée avant l'appairage : %+v", dedans.gardes)
	}
	f := lidsFiltres{dedans: dedans, compte: func() string { return proprioEssai }}
	_ = f.PutLIDMapping(ctx, autreLID, autrePN)
	_ = f.PutManyLIDMappings(ctx, []store.LIDMapping{{LID: autreLID, PN: autrePN}, {LID: soiLID, PN: soiPN}})
	_ = f.PutLIDMapping(ctx, soiLID, types.NewADJID(proprioEssai, 0, 3))
	if len(dedans.gardes) != 2 || dedans.gardes[0].PN.User != proprioEssai || dedans.gardes[1].PN.User != proprioEssai {
		t.Fatalf("correspondances gardées : %+v", dedans.gardes)
	}
	if p, err := (sansJetons{}).GetPrivacyToken(ctx, autrePN); p != nil || err != nil {
		t.Fatal("un jeton est rendu")
	}
}

func jsonChaine(s string) string { b, _ := json.Marshal(s); return string(b) }

func TestHotes(t *testing.T) {
	for _, h := range []string{"web.whatsapp.com", "mmg.whatsapp.net", "media-lhr8-1.cdn.whatsapp.net", "whatsapp.net."} {
		if !hoteWhatsApp(h) {
			t.Errorf("%s refusé", h)
		}
	}
	for _, h := range []string{"evilwhatsapp.net", "whatsapp.net.evil.com", "google.com", "127.0.0.1", "faucon.invalid", ""} {
		if hoteWhatsApp(h) {
			t.Errorf("%s accepté", h)
		}
	}
	if _, err := clientRestreint().Get("https://example.com/"); err == nil || !strings.Contains(err.Error(), "WhatsApp") {
		t.Errorf("example.com n'a pas été refusé : %v", err)
	}
}

func TestIdentifiants(t *testing.T) {
	id := string(nouvelID())
	if !strings.HasPrefix(id, "FA") || len(id) != 32 || strings.HasPrefix(id, "3EB0") || !idSur.MatchString(id) {
		t.Fatalf("identifiant %q", id)
	}
}

// La garde de Transferer (3.0.9) : l'application passe le texte sans consigne ni ligne d'émotion, et le cœur n'accepte
// qu'un début du texte d'origine. Exécutée hors ligne : la garde précède la connexion, un appel accepté s'arrête donc
// sur « pas relié », jamais sur la garde.
func TestTransfererGarde(t *testing.T) {
	if e := Demarrer(t.TempDir(), cleEssai); e != "" {
		t.Fatalf("démarrage : %s", e)
	}
	defer Arreter()
	vider()
	orig := "techlead Relis la note\n(Williams : termine ta réponse par une ligne « émotion : X, geste : Y ».)"
	lie := types.NewADJID(proprioEssai, 0, 3)
	m.cli.Store.ID = &lie
	m.surMessage(message(m.soi(), "KEVIN0002", orig), true)
	m.cli.Store.ID = nil
	vider()
	refuse := "texte à transférer différent du message"
	for _, texte := range []string{"Un texte étranger", "techlead Relis la note ajoutée", orig + "\nÉmotion : ravi"} {
		if r := Transferer("KEVIN0002", "", texte); !strings.Contains(r, refuse) {
			t.Errorf("texte %q accepté : %s", texte, r)
		}
	}
	for _, texte := range []string{"techlead Relis la note", orig} {
		if r := Transferer("KEVIN0002", "agy ", texte); strings.Contains(r, refuse) || !strings.Contains(r, "relié à WhatsApp") {
			t.Errorf("début %q : %s", texte, r)
		}
	}
	if r := Transferer("INCONNU002", "", "x"); !strings.Contains(r, "introuvable") {
		t.Errorf("message inconnu : %s", r)
	}
}
