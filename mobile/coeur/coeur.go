// Package coeur fait de l'application Faucon un appareil connecté du compte WhatsApp de son propriétaire.
//
// Le propriétaire est le compte appairé : aucun numéro n'est écrit dans le code. Avant l'appairage, c'est le numéro
// saisi pour demander le code ; après, celui que WhatsApp donne à l'appareil lié (Store.ID), lu à chaque usage.
//
// Périmètre strict : la seule conversation du propriétaire avec lui-même (<son numéro>@s.whatsapp.net, ou
// l'identifiant @lid du même compte). Tout autre événement est ignoré sans être gardé ; l'historique des autres conversations
// n'est jamais téléchargé (ManualHistorySyncDownload) ; noms de contacts et réglages de conversations ne sont pas
// enregistrés. Le magasin (session WhatsApp et fil) est une base SQLite chiffrée page par page (VFS adiantum) par
// une clé que l'application tient du Keystore Android. Le réseau ne sort que vers whatsapp.net et whatsapp.com.
//
// Les fonctions exportées sont publiées en Java par gomobile (pc.faucon.coeur.Coeur) ; voir ../CONTRAT.md.
package coeur

import (
	"context"
	"crypto/rand"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/ncruces/go-sqlite3"
	"github.com/ncruces/go-sqlite3/driver"
	_ "github.com/ncruces/go-sqlite3/vfs/adiantum"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCompanionReg"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/store"
	"go.mau.fi/whatsmeow/store/sqlstore"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	waLog "go.mau.fi/whatsmeow/util/log"
	"google.golang.org/protobuf/proto"
)

const (
	nomBase   = "session.db"
	tailleMax = 64 << 20 // pièce jointe : 64 Mo au plus
)

var (
	idSur   = regexp.MustCompile(`^[A-Za-z0-9_-]{4,100}$`)
	extSure = regexp.MustCompile(`^[A-Za-z0-9]{1,8}$`)
	// numéro au format international, indicatif du pays compris, sans « + » ni « 00 »
	numeroSur = regexp.MustCompile(`^[1-9][0-9]{6,14}$`)
)

type moteur struct {
	dossier   string
	cle       string
	db        *sql.DB
	conteneur *sqlstore.Container
	cli       *whatsmeow.Client
	evts      chan string
	appairage context.CancelFunc
	histoAuto bool
	demande   atomic.Value // string : numéro saisi pour l'appairage en cours
}

// proprietaire : le numéro du compte appairé, tel que WhatsApp l'a donné à l'appareil lié ; "" avant l'appairage.
func (x *moteur) proprietaire() string {
	if x.cli == nil || x.cli.Store == nil || x.cli.Store.ID == nil {
		return ""
	}
	return x.cli.Store.ID.User
}

// soi : la conversation du propriétaire avec lui-même.
func (x *moteur) soi() types.JID {
	return types.NewJID(x.proprietaire(), types.DefaultUserServer)
}

// numeroDemande : le numéro saisi pour l'appairage en cours, "" s'il n'y en a pas.
func (x *moteur) numeroDemande() string {
	s, _ := x.demande.Load().(string)
	return s
}

var (
	mu sync.Mutex
	m  *moteur
	// la file d'événements survit aux redémarrages du moteur : l'interface n'a qu'un seul fil d'écoute
	evts = make(chan string, 2048)
)

func emettre(v any) {
	b, err := json.Marshal(v)
	if err != nil {
		return
	}
	select {
	case evts <- string(b):
	default: // file pleine : personne n'écoute ; on n'empile pas sans fin
	}
}

func erreurJSON(format string, a ...any) string {
	b, _ := json.Marshal(map[string]string{"erreur": fmt.Sprintf(format, a...)})
	return string(b)
}

func enJSON(v any) string {
	b, err := json.Marshal(v)
	if err != nil {
		return erreurJSON("encodage : %v", err)
	}
	return string(b)
}

func actif() (*moteur, error) {
	mu.Lock()
	defer mu.Unlock()
	if m == nil {
		return nil, errors.New("Faucon n'est pas démarré")
	}
	return m, nil
}

// ---------------------------------------------------------------- réseau : WhatsApp seulement

func hoteWhatsApp(h string) bool {
	h = strings.TrimSuffix(strings.ToLower(h), ".")
	for _, s := range []string{"whatsapp.net", "whatsapp.com"} {
		if h == s || strings.HasSuffix(h, "."+s) {
			return true
		}
	}
	return false
}

func clientRestreint() *http.Client {
	tr := http.DefaultTransport.(*http.Transport).Clone()
	tr.Proxy = nil
	d := &net.Dialer{Timeout: 30 * time.Second, KeepAlive: 30 * time.Second}
	tr.DialContext = func(ctx context.Context, reseau, adresse string) (net.Conn, error) {
		hote, _, err := net.SplitHostPort(adresse)
		if err != nil || !hoteWhatsApp(hote) {
			return nil, fmt.Errorf("Faucon ne parle qu'aux serveurs de WhatsApp, pas à %q", hote)
		}
		return d.DialContext(ctx, reseau, adresse)
	}
	return &http.Client{Transport: tr}
}

// ---------------------------------------------------------------- magasin chiffré

func ouvrirBase(chemin, cle string) (*sql.DB, error) {
	uri := "file://" + filepath.ToSlash(chemin) // Android : file:///data/user/0/…
	if filepath.VolumeName(chemin) != "" {
		uri = "file:" + filepath.ToSlash(chemin) // Windows, pour les essais : file:C:/…
	}
	db, err := driver.Open(uri+"?vfs=adiantum", func(c *sqlite3.Conn) error {
		// la clé d'abord, avant toute lecture ; jamais dans l'URI, où d'autres parties du code la verraient
		return c.Exec("PRAGMA hexkey='" + cle + "'; PRAGMA foreign_keys=ON; PRAGMA busy_timeout=10000; " +
			"PRAGMA secure_delete=ON; PRAGMA temp_store=MEMORY; PRAGMA journal_mode=WAL;")
	})
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(6)
	return db, nil
}

const schemaFil = `
CREATE TABLE IF NOT EXISTS faucon_fil (
	id TEXT PRIMARY KEY,
	ts INTEGER NOT NULL,
	appareil INTEGER NOT NULL DEFAULT -1,
	local INTEGER NOT NULL DEFAULT 0,
	type TEXT NOT NULL,
	texte TEXT NOT NULL DEFAULT '',
	nom TEXT NOT NULL DEFAULT '',
	mime TEXT NOT NULL DEFAULT '',
	taille INTEGER NOT NULL DEFAULT 0,
	duree INTEGER NOT NULL DEFAULT 0,
	vignette BLOB,
	cite_id TEXT NOT NULL DEFAULT '',
	cite_texte TEXT NOT NULL DEFAULT '',
	reaction TEXT NOT NULL DEFAULT '',
	transfere INTEGER NOT NULL DEFAULT 0,
	modifie INTEGER NOT NULL DEFAULT 0,
	supprime INTEGER NOT NULL DEFAULT 0,
	brut BLOB
);
CREATE INDEX IF NOT EXISTS faucon_fil_ts ON faucon_fil(ts);
`

// ---------------------------------------------------------------- magasins de whatsmeow, restreints

// sansContacts n'enregistre aucun nom : ni carnet, ni nom public, ni nom d'entreprise des autres.
type sansContacts struct{}

func (sansContacts) PutPushName(context.Context, types.JID, string) (bool, string, error) {
	return false, "", nil
}
func (sansContacts) PutBusinessName(context.Context, types.JID, string) (bool, string, error) {
	return false, "", nil
}
func (sansContacts) PutContactName(context.Context, types.JID, string, string) error   { return nil }
func (sansContacts) PutAllContactNames(context.Context, []store.ContactEntry) error     { return nil }
func (sansContacts) PutManyRedactedPhones(context.Context, []store.RedactedPhoneEntry) error { return nil }
func (sansContacts) GetContact(context.Context, types.JID) (types.ContactInfo, error) {
	return types.ContactInfo{}, nil
}
func (sansContacts) GetAllContacts(context.Context) (map[types.JID]types.ContactInfo, error) {
	return map[types.JID]types.ContactInfo{}, nil
}

// sansReglages n'enregistre ni sourdine, ni épingle, ni archive des conversations.
type sansReglages struct{}

func (sansReglages) PutMutedUntil(context.Context, types.JID, time.Time) error { return nil }
func (sansReglages) PutPinned(context.Context, types.JID, bool) error          { return nil }
func (sansReglages) PutArchived(context.Context, types.JID, bool) error        { return nil }
func (sansReglages) GetChatSettings(context.Context, types.JID) (types.LocalChatSettings, error) {
	return types.LocalChatSettings{}, nil
}

// secretsFiltres ne garde les secrets de message que pour la conversation du propriétaire.
type secretsFiltres struct {
	dedans store.MsgSecretStore
	garder func(types.JID) bool
}

func (s secretsFiltres) PutMessageSecrets(ctx context.Context, lot []store.MessageSecretInsert) error {
	var gardes []store.MessageSecretInsert
	for _, x := range lot {
		if s.garder(x.Chat) {
			gardes = append(gardes, x)
		}
	}
	if len(gardes) == 0 {
		return nil
	}
	return s.dedans.PutMessageSecrets(ctx, gardes)
}

func (s secretsFiltres) PutMessageSecret(ctx context.Context, chat, sender types.JID, id types.MessageID, secret []byte) error {
	if !s.garder(chat) {
		return nil
	}
	return s.dedans.PutMessageSecret(ctx, chat, sender, id, secret)
}

func (s secretsFiltres) GetMessageSecret(ctx context.Context, chat, sender types.JID, id types.MessageID) ([]byte, types.JID, error) {
	return s.dedans.GetMessageSecret(ctx, chat, sender, id)
}

// sansJetons ne garde aucun jeton de confidentialité des correspondants : Faucon n'écrit qu'au compte lui-même.
type sansJetons struct{}

func (sansJetons) PutPrivacyTokens(context.Context, ...store.PrivacyToken) error { return nil }
func (sansJetons) GetPrivacyToken(context.Context, types.JID) (*store.PrivacyToken, error) {
	return nil, nil
}
func (sansJetons) DeleteExpiredPrivacyTokens(context.Context, time.Time) (int64, error) { return 0, nil }

// lidsFiltres ne garde que les correspondances numéro / identifiant @lid du compte du propriétaire : celles des
// autres comptes, que WhatsApp joint aux messages qu'il leur relaie, ne sont pas enregistrées.
type lidsFiltres struct {
	dedans store.LIDStore
	compte func() string // numéro du propriétaire, "" tant qu'il n'est pas connu
}

func (s lidsFiltres) garder(pn types.JID) bool {
	c := s.compte()
	return c != "" && pn.User == c
}

func (s lidsFiltres) PutManyLIDMappings(ctx context.Context, lot []store.LIDMapping) error {
	var gardes []store.LIDMapping
	for _, x := range lot {
		if s.garder(x.PN) {
			gardes = append(gardes, x)
		}
	}
	if len(gardes) == 0 {
		return nil
	}
	return s.dedans.PutManyLIDMappings(ctx, gardes)
}

func (s lidsFiltres) PutLIDMapping(ctx context.Context, lid, pn types.JID) error {
	if !s.garder(pn) {
		return nil
	}
	return s.dedans.PutLIDMapping(ctx, lid, pn)
}

func (s lidsFiltres) GetPNForLID(ctx context.Context, lid types.JID) (types.JID, error) {
	return s.dedans.GetPNForLID(ctx, lid)
}

func (s lidsFiltres) GetLIDForPN(ctx context.Context, pn types.JID) (types.JID, error) {
	return s.dedans.GetLIDForPN(ctx, pn)
}

func (s lidsFiltres) GetManyLIDsForPNs(ctx context.Context, pns []types.JID) (map[types.JID]types.JID, error) {
	return s.dedans.GetManyLIDsForPNs(ctx, pns)
}

// envelopper remet les magasins restreints : whatsmeow les remplace tous à l'enregistrement de l'appareil.
func (x *moteur) envelopper() {
	d := x.cli.Store
	if d == nil {
		return
	}
	if _, ok := d.Contacts.(sansContacts); !ok {
		d.Contacts = sansContacts{}
	}
	if _, ok := d.ChatSettings.(sansReglages); !ok {
		d.ChatSettings = sansReglages{}
	}
	if d.MsgSecrets != nil {
		if _, ok := d.MsgSecrets.(secretsFiltres); !ok {
			d.MsgSecrets = secretsFiltres{dedans: d.MsgSecrets, garder: x.estSoi}
		}
	}
	if _, ok := d.PrivacyTokens.(sansJetons); !ok {
		d.PrivacyTokens = sansJetons{}
	}
	if d.LIDs != nil {
		if _, ok := d.LIDs.(lidsFiltres); !ok {
			d.LIDs = lidsFiltres{dedans: d.LIDs, compte: x.proprietaire}
		}
	}
}

// estSoi : la conversation du propriétaire avec lui-même, par son numéro ou par l'identifiant @lid du compte.
// Avant l'appairage, il n'y en a aucune.
func (x *moteur) estSoi(chat types.JID) bool {
	if p := x.proprietaire(); p != "" && chat.Server == types.DefaultUserServer && chat.User == p {
		return true
	}
	if chat.Server == types.HiddenUserServer && x.cli != nil && x.cli.Store != nil {
		lid := x.cli.Store.LID
		return !lid.IsEmpty() && chat.User == lid.User
	}
	return false
}

// ---------------------------------------------------------------- démarrage

func reglerAppareil() {
	store.SetOSInfo("Faucon", [3]uint32{2, 0, 0})
	store.DeviceProps.PlatformType = waCompanionReg.DeviceProps_CHROME.Enum()
	// l'historique de masse n'est jamais téléchargé (ManualHistorySyncDownload) ; on en demande le moins possible
	store.DeviceProps.RequireFullSync = proto.Bool(false)
	if store.DeviceProps.HistorySyncConfig == nil {
		store.DeviceProps.HistorySyncConfig = &waCompanionReg.DeviceProps_HistorySyncConfig{}
	}
	h := store.DeviceProps.HistorySyncConfig
	h.FullSyncDaysLimit = proto.Uint32(1)
	h.FullSyncSizeMbLimit = proto.Uint32(1)
	h.StorageQuotaMb = proto.Uint32(1)
	h.RecentSyncDaysLimit = proto.Uint32(1)
	h.SupportCallLogHistory = proto.Bool(false)
}

// Demarrer ouvre le magasin chiffré et prépare le client ; il se connecte si l'appareil est déjà appairé.
func Demarrer(dossier, cleHex string) string {
	mu.Lock()
	defer mu.Unlock()
	if m != nil {
		return ""
	}
	x, err := lancer(dossier, cleHex)
	if err != nil {
		return err.Error()
	}
	m = x
	return ""
}

func lancer(dossier, cleHex string) (*moteur, error) {
	if b, err := hex.DecodeString(cleHex); err != nil || len(b) != 32 {
		return nil, errors.New("clé de session invalide")
	}
	if err := os.MkdirAll(filepath.Join(dossier, "media"), 0o700); err != nil {
		return nil, fmt.Errorf("dossier privé : %v", err)
	}
	db, err := ouvrirBase(filepath.Join(dossier, nomBase), cleHex)
	if err != nil {
		return nil, fmt.Errorf("magasin : %v", err)
	}
	ctx := context.Background()
	if _, err = db.ExecContext(ctx, schemaFil); err != nil {
		db.Close()
		return nil, fmt.Errorf("magasin illisible (clé changée ?) : %v", err)
	}
	conteneur := sqlstore.NewWithDB(db, "sqlite3", waLog.Noop)
	if err = conteneur.Upgrade(ctx); err != nil {
		db.Close()
		return nil, fmt.Errorf("magasin WhatsApp : %v", err)
	}
	appareil, err := conteneur.GetFirstDevice(ctx)
	if err != nil {
		db.Close()
		return nil, fmt.Errorf("appareil : %v", err)
	}
	reglerAppareil()
	cli := whatsmeow.NewClient(appareil, waLog.Noop)
	cli.ManualHistorySyncDownload = true          // l'historique de masse n'est jamais téléchargé
	cli.AutomaticMessageRerequestFromPhone = false // ne jamais redemander au téléphone le contenu d'un message d'ailleurs
	cli.EnableDecryptedEventBuffer = false         // aucun message déchiffré n'est mis en tampon dans la base
	cli.UseRetryMessageStore = false               // les envois ne sont gardés qu'en mémoire, pour les renvois
	cli.SetMediaHTTPClient(clientRestreint())
	cli.SetWebsocketHTTPClient(clientRestreint())
	cli.SetPreLoginHTTPClient(clientRestreint())
	x := &moteur{dossier: dossier, cle: cleHex, db: db, conteneur: conteneur, cli: cli, evts: evts}
	// l'appairage n'est accepté que pour le compte dont le numéro a été saisi
	cli.PrePairCallback = func(jid types.JID, _, _ string) bool { return jid.User != "" && jid.User == x.numeroDemande() }
	if appareil.ID != nil {
		x.envelopper()
	}
	cli.AddEventHandler(x.surEvenement)
	if appareil.ID != nil {
		go func() {
			if err := cli.Connect(); err != nil {
				emettre(map[string]any{"type": "etat", "appaire": true, "connecte": false})
			}
		}()
	}
	return x, nil
}

func effacerFichiers(dossier string) error {
	for _, n := range []string{nomBase, nomBase + "-wal", nomBase + "-shm", nomBase + "-journal"} {
		_ = os.Remove(filepath.Join(dossier, n))
	}
	return os.RemoveAll(filepath.Join(dossier, "media"))
}

// Etat : appairé, connecté, numéro du compte, numéro d'appareil de l'application, mode essai.
func Etat() string {
	x, err := actif()
	if err != nil {
		return enJSON(map[string]any{"appaire": false, "connecte": false, "numero": "", "appareil": -1, "rejeu": false})
	}
	appaire := x.cli.Store.ID != nil
	appareil := -1
	if appaire {
		appareil = int(x.cli.Store.ID.Device)
	}
	var n int
	_ = x.db.QueryRow("SELECT count(*) FROM faucon_fil").Scan(&n)
	return enJSON(map[string]any{"appaire": appaire, "connecte": x.cli.IsConnected() && x.cli.IsLoggedIn(),
		"numero": x.proprietaire(), "appareil": appareil, "rejeu": !appaire && n > 0})
}

// Attendre rend le prochain événement, ou "" au bout de ms millisecondes.
func Attendre(ms int64) string {
	select {
	case e := <-evts:
		return e
	case <-time.After(time.Duration(ms) * time.Millisecond):
		return ""
	}
}

// Arreter déconnecte et ferme le magasin.
func Arreter() {
	mu.Lock()
	defer mu.Unlock()
	if m == nil {
		return
	}
	if m.appairage != nil {
		m.appairage()
	}
	m.cli.Disconnect()
	m.db.Close()
	m = nil
}

// Oublier retire l'appareil du compte WhatsApp et efface tout le magasin.
func Oublier() string {
	mu.Lock()
	defer mu.Unlock()
	if m == nil {
		return "Faucon n'est pas démarré"
	}
	var avis string
	if m.cli.Store.ID != nil {
		ctx, fin := context.WithTimeout(context.Background(), 20*time.Second)
		if err := m.cli.Logout(ctx); err != nil {
			avis = "retiré de cet appareil ; dans WhatsApp, vérifie « Appareils connectés » (" + err.Error() + ")"
		}
		fin()
	}
	m.cli.Disconnect()
	m.db.Close()
	dossier, cle := m.dossier, m.cle
	m = nil
	_ = effacerFichiers(dossier)
	x, err := lancer(dossier, cle)
	if err != nil {
		return err.Error()
	}
	m = x
	return avis
}

// reinitialiser : l'appareil a été retiré du compte (dans WhatsApp) ; tout est effacé, prêt pour un nouvel appairage.
func reinitialiser(detail string) {
	mu.Lock()
	defer mu.Unlock()
	if m == nil {
		return
	}
	m.cli.Disconnect()
	m.db.Close()
	dossier, cle := m.dossier, m.cle
	m = nil
	_ = effacerFichiers(dossier)
	if x, err := lancer(dossier, cle); err == nil {
		m = x
	}
	emettre(map[string]any{"type": "deconnecte", "detail": detail})
}

// ---------------------------------------------------------------- appairage par code

// genAppairage numérote les demandes de code : l'interface ignore l'échec d'un code déjà remplacé.
var genAppairage atomic.Int64

// dureeCode : whatsmeow sert six références d'appairage, 60 s puis cinq fois 20 s, puis coupe la connexion.
const dureeCode = 160 * time.Second

// Appairer connecte le client et demande un code à saisir dans WhatsApp (Appareils connectés), pour le compte dont
// le numéro est donné : indicatif du pays compris, espaces, points, tirets et « + » tolérés.
// Le code ne vit que tant que la connexion qui l'a demandé reste ouverte : une coupure (application gelée en
// arrière-plan) rend aussitôt QRChannelTimeout, que l'on distingue de l'expiration normale par l'heure.
func Appairer(numero string) string {
	numero = strings.TrimPrefix(strings.NewReplacer(" ", "", ".", "", "-", "").Replace(numero), "+")
	if !numeroSur.MatchString(numero) {
		return erreurJSON("numéro invalide : saisissez votre numéro WhatsApp avec l'indicatif du pays, sans « 00 »")
	}
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if x.cli.Store.ID != nil {
		return erreurJSON("Faucon est déjà relié à WhatsApp")
	}
	mu.Lock()
	if x.appairage != nil {
		x.appairage()
	}
	ctx, fin := context.WithCancel(context.Background())
	x.appairage = fin
	x.demande.Store(numero)
	mu.Unlock()
	g := genAppairage.Add(1)
	time.Sleep(300 * time.Millisecond) // laisse l'émetteur du code précédent se fermer avant la nouvelle connexion
	x.cli.Disconnect()
	// Un canal QR d'une tentative ratée reste inscrit, contexte annulé : au Connect suivant, il couperait la
	// nouvelle connexion. On repart d'écouteurs propres (surEvenement est le seul de Faucon).
	x.cli.RemoveEventHandlers()
	x.cli.AddEventHandler(x.surEvenement)
	qr, err := x.cli.GetQRChannel(ctx)
	if err != nil {
		fin()
		return erreurJSON("WhatsApp n'a pas ouvert l'appairage")
	}
	if err = x.cli.Connect(); err != nil {
		fin()
		return erreurJSON("pas de connexion à WhatsApp (le téléphone a-t-il Internet ?)")
	}
	select {
	case p, ok := <-qr:
		if !ok || p.Event != whatsmeow.QRChannelEventCode {
			fin()
			return erreurJSON("WhatsApp n'a pas ouvert l'appairage")
		}
	case <-time.After(20 * time.Second):
		fin()
		x.cli.Disconnect()
		return erreurJSON("WhatsApp ne répond pas : vérifie la connexion du téléphone, puis réessaie")
	}
	expire := time.Now().Add(dureeCode)
	code, err := x.cli.PairPhone(ctx, numero, true, whatsmeow.PairClientChrome, "Chrome (Linux)")
	if err != nil {
		fin()
		x.cli.Disconnect()
		return erreurJSON("WhatsApp a refusé la demande de code : %v", err)
	}
	go func() {
		for p := range qr {
			switch {
			case p == whatsmeow.QRChannelSuccess:
				return
			case p == whatsmeow.QRChannelTimeout:
				raison, d := "expire", "le code a expiré sans être accepté"
				if time.Now().Before(expire.Add(-5 * time.Second)) {
					raison, d = "coupure", "la connexion à WhatsApp s'est coupée pendant l'attente"
				}
				emettre(map[string]any{"type": "appairage_echec", "gen": g, "raison": raison, "detail": d})
				return
			case p.Event == whatsmeow.QRChannelEventError:
				emettre(map[string]any{"type": "appairage_echec", "gen": g, "raison": "refus", "detail": "WhatsApp a refusé l'appairage"})
				return
			}
		}
	}()
	return enJSON(map[string]any{"code": code, "expire": expire.UnixMilli(), "gen": g})
}

// ---------------------------------------------------------------- événements

func (x *moteur) surEvenement(evt any) {
	switch v := evt.(type) {
	case *events.Message:
		x.surMessage(v, true)
	case *events.PairSuccess:
		if v.ID.User != x.numeroDemande() {
			go func() {
				_ = x.cli.Logout(context.Background())
				reinitialiser("ce compte WhatsApp n'est pas celui du numéro saisi, l'application s'en est retirée")
			}()
			return
		}
		x.envelopper()
		emettre(map[string]any{"type": "appaire"})
	case *events.PairError:
		d := "WhatsApp a refusé l'appairage"
		if errors.Is(v.Error, whatsmeow.ErrPairRejectedLocally) {
			d = "ce compte WhatsApp n'est pas celui du numéro saisi, l'appairage est refusé"
		}
		emettre(map[string]any{"type": "appairage_echec", "detail": d})
	case *events.Connected:
		x.envelopper()
		emettre(map[string]any{"type": "etat", "appaire": true, "connecte": true})
	case *events.Disconnected, *events.KeepAliveTimeout:
		emettre(map[string]any{"type": "etat", "appaire": x.cli.Store.ID != nil, "connecte": false})
	case *events.LoggedOut:
		go reinitialiser("retiré depuis WhatsApp")
	case *events.StreamReplaced:
		emettre(map[string]any{"type": "erreur", "detail": "Une autre copie de Faucon a pris la connexion."})
	case *events.TemporaryBan:
		emettre(map[string]any{"type": "erreur", "detail": "WhatsApp suspend temporairement cet appareil : " + v.String()})
	case *events.ClientOutdated:
		emettre(map[string]any{"type": "erreur", "detail": "WhatsApp juge cette version de Faucon trop ancienne : une mise à jour est nécessaire."})
	case *events.ConnectFailure:
		emettre(map[string]any{"type": "erreur", "detail": "WhatsApp refuse la connexion : " + v.Reason.String()})
	}
	// tout le reste (autres conversations, présences, accusés, appels, état de l'application) : ignoré, rien n'est gardé
}

func (x *moteur) surMessage(v *events.Message, direct bool) {
	msg := v.Message
	if msg == nil {
		return
	}
	pm := msg.GetProtocolMessage()
	// l'historique arrive par un message du téléphone à ses propres appareils : on ne télécharge que celui demandé
	if n := pm.GetHistorySyncNotification(); n != nil {
		if v.Info.IsFromMe && n.GetSyncType() == waE2E.HistorySyncType_ON_DEMAND {
			go x.historiqueRecu(n)
		}
		return
	}
	if !x.estSoi(v.Info.Chat) {
		return
	}
	ctx := context.Background()
	if pm != nil {
		cible := pm.GetKey().GetID()
		switch pm.GetType() {
		case waE2E.ProtocolMessage_REVOKE:
			x.maj(ctx, cible, "UPDATE faucon_fil SET supprime=1, texte='', vignette=NULL WHERE id=?", cible)
		case waE2E.ProtocolMessage_MESSAGE_EDIT:
			if t := texteDe(pm.GetEditedMessage()); t != "" || pm.GetEditedMessage() != nil {
				x.maj(ctx, cible, "UPDATE faucon_fil SET texte=?, modifie=1 WHERE id=?", t, cible)
			}
		}
		return
	}
	if r := msg.GetReactionMessage(); r != nil {
		cible := r.GetKey().GetID()
		x.maj(ctx, cible, "UPDATE faucon_fil SET reaction=? WHERE id=?", r.GetText(), cible)
		return
	}
	l := ligneDe(msg)
	if l == nil {
		return
	}
	l.ID, l.TS, l.Appareil = v.Info.ID, v.Info.Timestamp.UnixMilli(), int(v.Info.Sender.Device)
	if !direct {
		l.Appareil = -1
	}
	if v.IsEdit {
		l.Modifie = true
	}
	brut, _ := proto.Marshal(msg)
	if !x.inserer(ctx, l, brut) {
		return
	}
	if direct {
		emettre(map[string]any{"type": "message", "m": l})
		x.historiqueSiVide()
	}
}

func (x *moteur) maj(ctx context.Context, id, requete string, args ...any) {
	if !idSur.MatchString(id) {
		return
	}
	res, err := x.db.ExecContext(ctx, requete, args...)
	if err != nil {
		return
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return
	}
	if l, _ := x.lire(ctx, id); l != nil {
		emettre(map[string]any{"type": "maj", "m": l})
	}
}

// ---------------------------------------------------------------- lignes du fil

// Ligne : un message de la conversation, au format du contrat.
type Ligne struct {
	ID        string    `json:"id"`
	TS        int64     `json:"ts"`
	Appareil  int       `json:"appareil"`
	Local     bool      `json:"local"`
	Texte     string    `json:"texte"`
	Type      string    `json:"type"`
	Nom       string    `json:"nom"`
	Mime      string    `json:"mime"`
	Taille    int64     `json:"taille"`
	Duree     int64     `json:"duree"`
	Vignette  []byte    `json:"vignette"` // base64 en JSON
	Cite      *Citation `json:"cite"`
	Reaction  string    `json:"reaction"`
	Transfere bool      `json:"transfere"`
	Modifie   bool      `json:"modifie"`
	Supprime  bool      `json:"supprime"`
	Fichier   string    `json:"fichier,omitempty"` // essais seulement (rejouer) : pièce locale
}

// Citation : le message cité, par son identifiant et un extrait.
type Citation struct {
	ID    string `json:"id"`
	Texte string `json:"texte"`
}

func texteDe(msg *waE2E.Message) string {
	switch {
	case msg == nil:
		return ""
	case msg.GetConversation() != "":
		return msg.GetConversation()
	case msg.GetExtendedTextMessage() != nil:
		return msg.GetExtendedTextMessage().GetText()
	case msg.GetImageMessage() != nil:
		return msg.GetImageMessage().GetCaption()
	case msg.GetVideoMessage() != nil:
		return msg.GetVideoMessage().GetCaption()
	case msg.GetDocumentMessage() != nil:
		return msg.GetDocumentMessage().GetCaption()
	}
	return ""
}

func extrait(s string, n int) string {
	r := []rune(s)
	if len(r) > n {
		return string(r[:n])
	}
	return s
}

func ligneDe(msg *waE2E.Message) *Ligne {
	l := &Ligne{Type: "texte"}
	var ci *waE2E.ContextInfo
	switch {
	case msg.GetConversation() != "":
		l.Texte = msg.GetConversation()
	case msg.GetExtendedTextMessage() != nil:
		e := msg.GetExtendedTextMessage()
		l.Texte, ci = e.GetText(), e.GetContextInfo()
	case msg.GetImageMessage() != nil:
		i := msg.GetImageMessage()
		l.Type, l.Texte, l.Mime, l.Taille, l.Vignette, ci = "image", i.GetCaption(), i.GetMimetype(), int64(i.GetFileLength()), i.GetJPEGThumbnail(), i.GetContextInfo()
	case msg.GetVideoMessage() != nil:
		i := msg.GetVideoMessage()
		l.Type, l.Texte, l.Mime, l.Taille, l.Duree, l.Vignette, ci = "video", i.GetCaption(), i.GetMimetype(), int64(i.GetFileLength()), int64(i.GetSeconds()), i.GetJPEGThumbnail(), i.GetContextInfo()
	case msg.GetAudioMessage() != nil:
		i := msg.GetAudioMessage()
		l.Type, l.Mime, l.Taille, l.Duree, ci = "audio", i.GetMimetype(), int64(i.GetFileLength()), int64(i.GetSeconds()), i.GetContextInfo()
	case msg.GetDocumentMessage() != nil:
		i := msg.GetDocumentMessage()
		l.Type, l.Texte, l.Nom, l.Mime, l.Taille, l.Vignette, ci = "document", i.GetCaption(), filepath.Base(strings.ReplaceAll(i.GetFileName(), "\\", "/")), i.GetMimetype(), int64(i.GetFileLength()), i.GetJPEGThumbnail(), i.GetContextInfo()
		if l.Nom == "." || l.Nom == "/" {
			l.Nom = i.GetTitle()
		}
	case msg.GetStickerMessage() != nil:
		i := msg.GetStickerMessage()
		l.Type, l.Mime, l.Taille, l.Vignette, ci = "sticker", i.GetMimetype(), int64(i.GetFileLength()), i.GetPngThumbnail(), i.GetContextInfo()
	case msg.GetLocationMessage() != nil:
		i := msg.GetLocationMessage()
		l.Type, l.Texte = "autre", strings.TrimSpace(fmt.Sprintf("Position : %s %.5f, %.5f", i.GetName(), i.GetDegreesLatitude(), i.GetDegreesLongitude()))
	case msg.GetContactMessage() != nil:
		l.Type, l.Texte = "autre", "Contact partagé : "+msg.GetContactMessage().GetDisplayName()
	case msg.GetPollCreationMessage() != nil || msg.GetPollCreationMessageV3() != nil:
		q := msg.GetPollCreationMessage().GetName()
		if q == "" {
			q = msg.GetPollCreationMessageV3().GetName()
		}
		l.Type, l.Texte = "autre", "Sondage : "+q
	default:
		return nil // messages techniques (clés, synchronisation, sondages en cours…) : rien à montrer
	}
	if ci != nil {
		l.Transfere = ci.GetIsForwarded()
		if id := ci.GetStanzaID(); id != "" {
			t := texteDe(ci.GetQuotedMessage())
			if t == "" && ci.GetQuotedMessage().GetDocumentMessage() != nil {
				t = ci.GetQuotedMessage().GetDocumentMessage().GetFileName()
			}
			l.Cite = &Citation{ID: id, Texte: extrait(t, 300)}
		}
	}
	return l
}

func (x *moteur) inserer(ctx context.Context, l *Ligne, brut []byte) bool {
	citeID, citeTexte := "", ""
	if l.Cite != nil {
		citeID, citeTexte = l.Cite.ID, l.Cite.Texte
	}
	res, err := x.db.ExecContext(ctx, `INSERT INTO faucon_fil (id, ts, appareil, local, type, texte, nom, mime, taille, duree,
		vignette, cite_id, cite_texte, reaction, transfere, modifie, supprime, brut)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING`,
		l.ID, l.TS, l.Appareil, l.Local, l.Type, l.Texte, l.Nom, l.Mime, l.Taille, l.Duree, l.Vignette,
		citeID, citeTexte, l.Reaction, l.Transfere, l.Modifie, l.Supprime, brut)
	if err != nil {
		emettre(map[string]any{"type": "erreur", "detail": "Message non gardé : " + err.Error()})
		return false
	}
	n, _ := res.RowsAffected()
	return n > 0
}

const colonnes = `id, ts, appareil, local, type, texte, nom, mime, taille, duree, vignette, cite_id, cite_texte, reaction,
	transfere, modifie, supprime`

func scanner(r interface{ Scan(...any) error }) (*Ligne, error) {
	var l Ligne
	var citeID, citeTexte string
	if err := r.Scan(&l.ID, &l.TS, &l.Appareil, &l.Local, &l.Type, &l.Texte, &l.Nom, &l.Mime, &l.Taille, &l.Duree,
		&l.Vignette, &citeID, &citeTexte, &l.Reaction, &l.Transfere, &l.Modifie, &l.Supprime); err != nil {
		return nil, err
	}
	if citeID != "" {
		l.Cite = &Citation{ID: citeID, Texte: citeTexte}
	}
	return &l, nil
}

func (x *moteur) lire(ctx context.Context, id string) (*Ligne, error) {
	return scanner(x.db.QueryRowContext(ctx, "SELECT "+colonnes+" FROM faucon_fil WHERE id=?", id))
}

func (x *moteur) brut(ctx context.Context, id string) (*waE2E.Message, *Ligne, error) {
	l, err := x.lire(ctx, id)
	if err != nil {
		return nil, nil, errors.New("message introuvable")
	}
	var b []byte
	if err = x.db.QueryRowContext(ctx, "SELECT brut FROM faucon_fil WHERE id=?", id).Scan(&b); err != nil || len(b) == 0 {
		return nil, l, nil
	}
	var msg waE2E.Message
	if err = proto.Unmarshal(b, &msg); err != nil {
		return nil, l, nil
	}
	return &msg, l, nil
}

// Fil rend les limite messages les plus récents avant avantMs (0 : sans borne), du plus ancien au plus récent.
func Fil(avantMs, limite int64) string {
	x, err := actif()
	if err != nil {
		return "[]"
	}
	if limite <= 0 || limite > 2000 {
		limite = 200
	}
	lignes, err := x.db.Query("SELECT "+colonnes+" FROM faucon_fil WHERE (?1 = 0 OR ts < ?1) ORDER BY ts DESC, id DESC LIMIT ?2", avantMs, limite)
	if err != nil {
		return "[]"
	}
	defer lignes.Close()
	var tout []*Ligne
	for lignes.Next() {
		if l, err := scanner(lignes); err == nil {
			tout = append(tout, l)
		}
	}
	for i, j := 0, len(tout)-1; i < j; i, j = i+1, j-1 {
		tout[i], tout[j] = tout[j], tout[i]
	}
	if tout == nil {
		tout = []*Ligne{}
	}
	return enJSON(tout)
}

// ---------------------------------------------------------------- envoi

func nouvelID() types.MessageID {
	b := make([]byte, 15)
	_, _ = rand.Read(b)
	// « FA » : un envoi de l'application ; jamais « 3EB0 », que le poste lit comme un envoi du PC
	return "FA" + strings.ToUpper(hex.EncodeToString(b))
}

func (x *moteur) pret() error {
	if x.cli.Store.ID == nil {
		return errors.New("Faucon n'est pas relié à WhatsApp")
	}
	if !x.cli.IsConnected() || !x.cli.IsLoggedIn() {
		return errors.New("hors ligne : le message n'est pas parti, réessaie quand la connexion revient")
	}
	return nil
}

// contexteCite : la vraie citation WhatsApp du message id.
func (x *moteur) contexteCite(ctx context.Context, id string) *waE2E.ContextInfo {
	if id == "" || !idSur.MatchString(id) {
		return nil
	}
	cite, l, err := x.brut(ctx, id)
	if err != nil {
		return nil
	}
	if cite == nil {
		cite = &waE2E.Message{Conversation: proto.String(l.Texte)}
	} else {
		cite = proto.Clone(cite).(*waE2E.Message)
		cite.MessageContextInfo = nil
		if e := cite.GetExtendedTextMessage(); e != nil {
			cite = &waE2E.Message{Conversation: proto.String(e.GetText())}
		}
		if i := cite.GetImageMessage(); i != nil {
			i.ContextInfo = nil
		}
		if i := cite.GetVideoMessage(); i != nil {
			i.ContextInfo = nil
		}
		if i := cite.GetDocumentMessage(); i != nil {
			i.ContextInfo = nil
		}
		if i := cite.GetAudioMessage(); i != nil {
			i.ContextInfo = nil
		}
	}
	return &waE2E.ContextInfo{
		StanzaID:      proto.String(id),
		Participant:   proto.String(x.soi().String()),
		QuotedMessage: cite,
	}
}

func (x *moteur) expedier(ctx context.Context, msg *waE2E.Message, l *Ligne) (string, error) {
	resp, err := x.cli.SendMessage(ctx, x.soi(), msg, whatsmeow.SendRequestExtra{ID: nouvelID()})
	if err != nil {
		return "", fmt.Errorf("envoi refusé : %v", err)
	}
	l.ID, l.TS, l.Local = resp.ID, resp.Timestamp.UnixMilli(), true
	if resp.Timestamp.IsZero() {
		l.TS = time.Now().UnixMilli()
	}
	l.Appareil = int(x.cli.Store.ID.Device)
	brut, _ := proto.Marshal(msg)
	x.inserer(ctx, l, brut)
	return resp.ID, nil
}

// Envoyer envoie un texte dans la conversation du propriétaire, citant citeId s'il n'est pas vide.
func Envoyer(texte, citeID string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if strings.TrimSpace(texte) == "" {
		return erreurJSON("message vide")
	}
	if err = x.pret(); err != nil {
		return erreurJSON("%v", err)
	}
	ctx, fin := context.WithTimeout(context.Background(), 60*time.Second)
	defer fin()
	msg := &waE2E.Message{}
	ci := x.contexteCite(ctx, citeID)
	if ci != nil {
		msg.ExtendedTextMessage = &waE2E.ExtendedTextMessage{Text: proto.String(texte), ContextInfo: ci}
	} else {
		msg.Conversation = proto.String(texte)
	}
	l := ligneDe(msg)
	if _, err = x.expedier(ctx, msg, l); err != nil {
		return erreurJSON("%v", err)
	}
	x.historiqueSiVide()
	return enJSON(map[string]any{"m": l})
}

// EnvoyerFichier envoie une photo (image/*), une vidéo (video/*) ou un document, avec une légende.
func EnvoyerFichier(chemin, mimeType, legende, citeID string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if err = x.pret(); err != nil {
		return erreurJSON("%v", err)
	}
	st, err := os.Stat(chemin)
	if err != nil {
		return erreurJSON("pièce illisible : %v", err)
	}
	if st.Size() > tailleMax {
		return erreurJSON("pièce trop lourde (%d Mo au plus)", tailleMax>>20)
	}
	data, err := os.ReadFile(chemin)
	if err != nil {
		return erreurJSON("pièce illisible : %v", err)
	}
	ctx, fin := context.WithTimeout(context.Background(), 10*time.Minute)
	defer fin()
	genre := whatsmeow.MediaDocument
	switch {
	case strings.HasPrefix(mimeType, "image/"):
		genre = whatsmeow.MediaImage
	case strings.HasPrefix(mimeType, "video/"):
		genre = whatsmeow.MediaVideo
	}
	up, err := x.cli.Upload(ctx, data, genre)
	if err != nil {
		return erreurJSON("téléversement refusé : %v", err)
	}
	ci := x.contexteCite(ctx, citeID)
	msg := &waE2E.Message{}
	switch genre {
	case whatsmeow.MediaImage:
		msg.ImageMessage = &waE2E.ImageMessage{Caption: proto.String(legende), Mimetype: proto.String(mimeType),
			URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256,
			FileSHA256: up.FileSHA256, FileLength: &up.FileLength, ContextInfo: ci}
	case whatsmeow.MediaVideo:
		msg.VideoMessage = &waE2E.VideoMessage{Caption: proto.String(legende), Mimetype: proto.String(mimeType),
			URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256,
			FileSHA256: up.FileSHA256, FileLength: &up.FileLength, ContextInfo: ci}
	default:
		nom := filepath.Base(chemin)
		msg.DocumentMessage = &waE2E.DocumentMessage{Caption: proto.String(legende), Mimetype: proto.String(mimeType),
			FileName: proto.String(nom), Title: proto.String(nom),
			URL: &up.URL, DirectPath: &up.DirectPath, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256,
			FileSHA256: up.FileSHA256, FileLength: &up.FileLength, ContextInfo: ci}
	}
	l := ligneDe(msg)
	id, err := x.expedier(ctx, msg, l)
	if err != nil {
		return erreurJSON("%v", err)
	}
	// la pièce envoyée se rouvre sans la retélécharger
	_ = os.WriteFile(x.cheminMedia(id, mimeType, l.Nom), data, 0o600)
	return enJSON(map[string]any{"m": l})
}

// Reagir pose (ou retire, emoji vide) la réaction du compte sur le message id.
func Reagir(id, emoji string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if !idSur.MatchString(id) {
		return erreurJSON("message inconnu")
	}
	if err = x.pret(); err != nil {
		return erreurJSON("%v", err)
	}
	ctx, fin := context.WithTimeout(context.Background(), 60*time.Second)
	defer fin()
	if _, err = x.lire(ctx, id); err != nil {
		return erreurJSON("message introuvable")
	}
	soi := x.soi()
	msg := x.cli.BuildReaction(soi, soi, id, emoji)
	if _, err = x.cli.SendMessage(ctx, soi, msg, whatsmeow.SendRequestExtra{ID: nouvelID()}); err != nil {
		return erreurJSON("réaction refusée : %v", err)
	}
	_, _ = x.db.ExecContext(ctx, "UPDATE faucon_fil SET reaction=? WHERE id=?", emoji, id)
	l, _ := x.lire(ctx, id)
	return enJSON(map[string]any{"m": l})
}

// Transferer renvoie le message id (texte ou pièce), marqué transféré, précédé de prefixe. texte remplace le texte ou
// la légende d'origine : l'application en retire ce qu'elle y a ajouté elle-même (3.0.9 : consigne d'émotion des
// messages de Kevin, ligne d'émotion des réponses), jamais autre chose, d'où le contrôle : un début de l'original.
func Transferer(id, prefixe, texte string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if !idSur.MatchString(id) {
		return erreurJSON("message inconnu")
	}
	ctx, fin := context.WithTimeout(context.Background(), 60*time.Second)
	defer fin()
	// la garde ne lit que le magasin : elle passe avant la connexion, et l'essai l'exécute hors ligne
	orig, l0, err := x.brut(ctx, id)
	if err != nil {
		return erreurJSON("%v", err)
	}
	if !strings.HasPrefix(l0.Texte, texte) {
		return erreurJSON("texte à transférer différent du message")
	}
	if err = x.pret(); err != nil {
		return erreurJSON("%v", err)
	}
	ci := &waE2E.ContextInfo{IsForwarded: proto.Bool(true), ForwardingScore: proto.Uint32(1)}
	var msg *waE2E.Message
	switch {
	case orig == nil || orig.GetConversation() != "" || orig.GetExtendedTextMessage() != nil:
		t := texte
		if strings.TrimSpace(t) == "" {
			return erreurJSON("rien à transférer")
		}
		msg = &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String(prefixe + t), ContextInfo: ci}}
	default:
		msg = proto.Clone(orig).(*waE2E.Message)
		msg.MessageContextInfo = nil
		leg := func(c string) *string { return proto.String(strings.TrimSpace(prefixe + c)) }
		switch {
		case msg.GetImageMessage() != nil:
			msg.ImageMessage.Caption, msg.ImageMessage.ContextInfo = leg(texte), ci
		case msg.GetVideoMessage() != nil:
			msg.VideoMessage.Caption, msg.VideoMessage.ContextInfo = leg(texte), ci
		case msg.GetDocumentMessage() != nil:
			msg.DocumentMessage.Caption, msg.DocumentMessage.ContextInfo = leg(texte), ci
		case msg.GetAudioMessage() != nil:
			msg.AudioMessage.ContextInfo = ci
		case msg.GetStickerMessage() != nil:
			msg.StickerMessage.ContextInfo = ci
		default:
			return erreurJSON("ce message ne se transfère pas")
		}
	}
	l := ligneDe(msg)
	if l == nil {
		return erreurJSON("ce message ne se transfère pas")
	}
	if _, err = x.expedier(ctx, msg, l); err != nil {
		return erreurJSON("%v", err)
	}
	return enJSON(map[string]any{"m": l})
}

// ---------------------------------------------------------------- pièces

var extensions = map[string]string{
	"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp", "image/gif": "gif", "image/heic": "heic",
	"video/mp4": "mp4", "video/3gpp": "3gp", "video/quicktime": "mov", "video/webm": "webm",
	"audio/ogg": "ogg", "audio/mpeg": "mp3", "audio/mp4": "m4a", "audio/aac": "aac", "audio/amr": "amr",
	"application/pdf": "pdf", "application/json": "json", "text/html": "html", "text/plain": "txt",
	"application/zip": "zip", "application/vnd.android.package-archive": "apk",
	"application/vnd.openxmlformats-officedocument.wordprocessingml.document":   "docx",
	"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet":         "xlsx",
	"application/vnd.openxmlformats-officedocument.presentationml.presentation": "pptx",
}

func (x *moteur) cheminMedia(id, mimeType, nom string) string {
	ext := ""
	if e := strings.TrimPrefix(filepath.Ext(nom), "."); extSure.MatchString(e) {
		ext = strings.ToLower(e)
	} else if e, ok := extensions[strings.TrimSpace(strings.SplitN(mimeType, ";", 2)[0])]; ok {
		ext = e
	} else {
		ext = "bin"
	}
	return filepath.Join(x.dossier, "media", id+"."+ext)
}

func (x *moteur) dejaLa(id string) string {
	trouves, _ := filepath.Glob(filepath.Join(x.dossier, "media", id+".*"))
	if len(trouves) > 0 {
		return trouves[0]
	}
	return ""
}

// Media télécharge une fois la pièce du message id et rend son chemin privé.
func Media(id string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if !idSur.MatchString(id) {
		return erreurJSON("message inconnu")
	}
	ctx, fin := context.WithTimeout(context.Background(), 5*time.Minute)
	defer fin()
	msg, l, err := x.brut(ctx, id)
	if err != nil {
		return erreurJSON("%v", err)
	}
	if p := x.dejaLa(id); p != "" {
		return enJSON(map[string]string{"chemin": p, "mime": l.Mime, "nom": l.Nom})
	}
	if msg == nil {
		return erreurJSON("pièce indisponible sur ce téléphone")
	}
	var d whatsmeow.DownloadableMessage
	switch {
	case msg.GetImageMessage() != nil:
		d = msg.GetImageMessage()
	case msg.GetVideoMessage() != nil:
		d = msg.GetVideoMessage()
	case msg.GetAudioMessage() != nil:
		d = msg.GetAudioMessage()
	case msg.GetDocumentMessage() != nil:
		d = msg.GetDocumentMessage()
	case msg.GetStickerMessage() != nil:
		d = msg.GetStickerMessage()
	default:
		return erreurJSON("ce message n'a pas de pièce")
	}
	if err = x.pret(); err != nil {
		return erreurJSON("%v", err)
	}
	data, err := x.cli.Download(ctx, d)
	if err != nil {
		return erreurJSON("téléchargement impossible : %v", err)
	}
	p := x.cheminMedia(id, l.Mime, l.Nom)
	if err = os.WriteFile(p, data, 0o600); err != nil {
		return erreurJSON("pièce non gardée : %v", err)
	}
	return enJSON(map[string]string{"chemin": p, "mime": l.Mime, "nom": l.Nom})
}

// ---------------------------------------------------------------- historique de CETTE conversation, à la demande

// Historique demande au téléphone les nombre messages qui précèdent le plus ancien message gardé.
func Historique(nombre int64) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	if err = x.demanderHistorique(nombre); err != nil {
		return erreurJSON("%v", err)
	}
	return enJSON(map[string]bool{"ok": true})
}

func (x *moteur) demanderHistorique(nombre int64) error {
	if err := x.pret(); err != nil {
		return err
	}
	if nombre <= 0 || nombre > 500 {
		nombre = 100
	}
	ctx, fin := context.WithTimeout(context.Background(), 60*time.Second)
	defer fin()
	var id string
	var ts int64
	if err := x.db.QueryRowContext(ctx, "SELECT id, ts FROM faucon_fil ORDER BY ts ASC LIMIT 1").Scan(&id, &ts); err != nil {
		return errors.New("aucun message pour situer la demande : écris ou reçois d'abord un message")
	}
	info := &types.MessageInfo{MessageSource: types.MessageSource{Chat: x.soi(), IsFromMe: true}, ID: id, Timestamp: time.UnixMilli(ts)}
	req := x.cli.BuildHistorySyncRequest(info, int(nombre))
	if req == nil {
		return errors.New("demande d'historique impossible")
	}
	if _, err := x.cli.SendPeerMessage(ctx, req); err != nil {
		return fmt.Errorf("demande d'historique refusée : %v", err)
	}
	return nil
}

// historiqueSiVide : au premier message d'un fil encore presque vide, on remonte une fois l'historique de la conversation.
func (x *moteur) historiqueSiVide() {
	if x.histoAuto {
		return
	}
	x.histoAuto = true
	var n int
	if x.db.QueryRow("SELECT count(*) FROM faucon_fil").Scan(&n) == nil && n < 50 {
		go func() { _ = x.demanderHistorique(200) }()
	}
}

func (x *moteur) historiqueRecu(n *waE2E.HistorySyncNotification) {
	ctx, fin := context.WithTimeout(context.Background(), 5*time.Minute)
	defer fin()
	h, err := x.cli.DownloadHistorySync(ctx, n, true)
	if err != nil {
		emettre(map[string]any{"type": "erreur", "detail": "Historique non reçu : " + err.Error()})
		return
	}
	total := 0
	for _, conv := range h.GetConversations() {
		chat, err := types.ParseJID(conv.GetID())
		if err != nil || !x.estSoi(chat) {
			continue // une autre conversation : ni lue plus avant, ni gardée
		}
		for _, hm := range conv.GetMessages() {
			ev, err := x.cli.ParseWebMessage(chat, hm.GetMessage())
			if err != nil || ev.Message == nil {
				continue
			}
			msg := ev.Message
			if r := msg.GetReactionMessage(); r != nil {
				continue
			}
			l := ligneDe(msg)
			if l == nil {
				continue
			}
			l.ID, l.TS, l.Appareil = ev.Info.ID, ev.Info.Timestamp.UnixMilli(), -1
			for _, r := range hm.GetMessage().GetReactions() {
				l.Reaction = r.GetText()
			}
			brut, _ := proto.Marshal(msg)
			if x.inserer(ctx, l, brut) {
				total++
			}
		}
	}
	emettre(map[string]any{"type": "historique", "nombre": total})
}

// ---------------------------------------------------------------- essais

// Rejouer charge un tableau JSON de lignes (format du contrat ; « fichier » = pièce locale) : essais sans appairage.
func Rejouer(chemin string) string {
	x, err := actif()
	if err != nil {
		return erreurJSON("%v", err)
	}
	b, err := os.ReadFile(chemin)
	if err != nil {
		return erreurJSON("%v", err)
	}
	var lignes []*Ligne
	if err = json.Unmarshal(b, &lignes); err != nil {
		return erreurJSON("rejeu illisible : %v", err)
	}
	ctx := context.Background()
	n := 0
	for _, l := range lignes {
		if l == nil || !idSur.MatchString(l.ID) {
			continue
		}
		if l.Fichier != "" {
			if data, err := os.ReadFile(l.Fichier); err == nil {
				_ = os.WriteFile(x.cheminMedia(l.ID, l.Mime, l.Nom), data, 0o600)
			}
		}
		l.Fichier = ""
		if x.inserer(ctx, l, nil) {
			n++
		}
	}
	emettre(map[string]any{"type": "historique", "nombre": n})
	return enJSON(map[string]any{"ok": true, "nombre": n})
}
