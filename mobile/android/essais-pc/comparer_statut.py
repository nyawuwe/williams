"""Essai de StatutPc : la traduction Java de /api/status doit rendre le même relevé que releve.nettoyer() (Python).

    javac -encoding UTF-8 -cp <org.json.jar> -d <classes> src/pc/faucon/mobile/StatutPc.java essais-pc/StatutSortie.java
    python -I essais-pc/comparer_statut.py <compagnon> <status.json> "<classes>;<org.json.jar>"

org.json.jar : celui d'Android Studio (plugins/grazie/lib/org.json-json.jar) ; il ne sert qu'à l'essai.
Seuls écarts admis : la source (« direct »), les sources indisponibles et les champs propres au direct (clé du groupe,
groupe arrêtable, actions brutes des pistes, numéro d'onglet), qui doivent être présents.
Sortie attendue, en dernière ligne : « essai StatutPc : ok ».
"""
import json
import math
import subprocess
import sys

sys.path.insert(0, sys.argv[1])
import releve  # noqa: E402

MAINTENANT = 1795824000.0
st = json.load(open(sys.argv[2], encoding="utf-8"))
py = releve.nettoyer({"status": st}, MAINTENANT, inclure_edge=True)
r = subprocess.run(["java", "-cp", sys.argv[3], "pc.faucon.mobile.StatutSortie", sys.argv[2], str(MAINTENANT)],
                   capture_output=True, encoding="utf-8")
if r.returncode:
    sys.exit(r.stderr)
jv = json.loads(r.stdout)
PROPRES = {"cle", "arretable", "actions_direct", "id"}


def norm(x):
    if isinstance(x, dict):
        return {k: norm(v) for k, v in x.items() if k not in PROPRES and v is not None}
    if isinstance(x, list):
        return [norm(v) for v in x]
    return int(x) if isinstance(x, float) and x.is_integer() else x


ecarts = []


def comparer(a, b, p):
    if isinstance(a, dict) and isinstance(b, dict):
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b:
                ecarts.append(f"{p}.{k} : présent d'un seul côté")
            else:
                comparer(a[k], b[k], f"{p}.{k}")
    elif isinstance(a, list) and isinstance(b, list):
        if len(a) != len(b):
            ecarts.append(f"{p} : {len(a)} éléments contre {len(b)}")
        for i, (x, y) in enumerate(zip(a, b)):
            comparer(x, y, f"{p}[{i}]")
    elif isinstance(a, (int, float)) and isinstance(b, (int, float)) and not isinstance(a, bool):
        if not math.isclose(a, b, rel_tol=1e-9, abs_tol=1e-9):
            ecarts.append(f"{p} : {a} contre {b}")
    elif a != b:
        ecarts.append(f"{p} : {a!r} contre {b!r}")


cles = [k for k in jv if k in py and k not in ("source", "indisponibles")]
comparer(norm({k: py[k] for k in cles}), norm({k: jv[k] for k in cles}), "")
groupes = st.get("snapshot", {}).get("groups", [])[:15]
assert [g["cle"] for g in jv["groupes"]] == [g["key"] for g in groupes], "clés des groupes"
assert [g["arretable"] for g in jv["groupes"]] == [bool(g.get("stoppable")) for g in groupes], "groupes arrêtables"
for c, a in zip(jv["conseils"], st.get("advice", [])):
    assert [x["libelle"] for x in c["actions_direct"]] == c["actions"], "actions brutes des pistes"
    assert [x["kind"] for x in c["actions_direct"]] == [x["kind"] for x in a.get("actions", []) if x.get("label")]
assert jv["source"] == "direct"
if ecarts:
    sys.exit("\n".join(["écarts avec releve.nettoyer() :"] + ecarts[:40]))
print("essai StatutPc : ok")
