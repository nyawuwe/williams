"""Essai des statistiques de StatutPc : jour, période, calendrier et bilan doivent rendre ce que rend releve.py,
et le CSV ce qu'exporte Faucon PC (stats.js, exportCsv ; une valeur absente donne une cellule vide).

    javac -encoding UTF-8 -cp <org.json.jar> -d <classes> src/pc/faucon/mobile/StatutPc.java essais-pc/StatsSortie.java
    python -I essais-pc/comparer_stats.py <compagnon> <dossier d'échantillons> "<classes>;<org.json.jar>"

Sortie attendue, en dernière ligne : « essai stats : ok ».
"""
import json
import math
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, sys.argv[1])
import releve  # noqa: E402

dossier = Path(sys.argv[2])
lire = lambda nom: json.loads((dossier / nom).read_text(encoding="utf-8"))  # noqa: E731
py = {"jour": releve._jour(lire("stats_day.json")), "h24": releve._periode(lire("stats_range_24h.json")),
      "j7": releve._periode(lire("stats_range_7j.json")), "calendrier": releve._calendrier(lire("stats_calendrier.json")),
      "bilan": releve._bilan(lire("stats_bilan.json"))}
r = subprocess.run(["java", "-cp", sys.argv[3], "pc.faucon.mobile.StatsSortie", str(dossier)],
                   capture_output=True, encoding="utf-8")
if r.returncode:
    sys.exit(r.stderr)
jv = json.loads(r.stdout)


def norm(x):
    if isinstance(x, dict):
        return {k: norm(v) for k, v in x.items() if v is not None}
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


def cellule(v):
    if v is None or isinstance(v, bool):
        return ""
    if isinstance(v, (int, float)):
        r = math.floor(v * 10 + 0.5) / 10
        return (str(int(r)) if r.is_integer() else repr(r)).replace(".", ",")
    return '"' + str(v).replace('"', '""') + '"'


def csv(d):
    nb = lambda v: v if isinstance(v, (int, float)) and not isinstance(v, bool) else None  # noqa: E731
    div = lambda v, k=1024: None if nb(v) is None else v / k  # noqa: E731
    lignes = [["Début", "RAM occupée (Go)", "RAM pointe (Go)", "Mémoire réservée (Go)", "Processeur (%)",
               "Échanges disque (pages/s)"]]
    se = d.get("series") or {}
    col = lambda k, i: (se.get(k) or [])[i] if i < len(se.get(k) or []) else None  # noqa: E731
    for i, t in enumerate(se.get("t") or []):
        lignes.append([datetime.fromtimestamp(t, timezone.utc).strftime("%d/%m/%Y %H:%M:%S") if nb(t) is not None else None,
                       div(col("ram", i)), div(col("ram_max", i)), div(col("cm", i)), div(col("cpu", i), 1),
                       div(col("pg", i), 1)])
    lignes += [[], ["Application", "Projet", "Moyenne quand active (Go)", "Pic (Go)", "Processeur moyen (%)", "Présence (%)"]]
    for a in d.get("top_apps") or []:
        lignes.append([releve.txt(a.get("label")), releve.txt(a.get("project")), div(a.get("avg_running")),
                       div(a.get("peak")), nb(a.get("cpu_avg")), nb(a.get("presence"))])
    return "\ufeff" + "\r\n".join(";".join(cellule(c) for c in l) for l in lignes)


comparer(norm(py), norm({k: jv[k] for k in py}), "stats")
for cle, fichier in (("csv_jour", "stats_day.json"), ("csv_h24", "stats_range_24h.json")):
    attendu = csv(lire(fichier))
    if jv[cle] != attendu:
        a, b = jv[cle].split("\r\n"), attendu.split("\r\n")
        diff = next((f"ligne {i} : {x!r} contre {y!r}" for i, (x, y) in enumerate(zip(a, b)) if x != y),
                    f"{len(a)} lignes contre {len(b)}")
        ecarts.append(f"{cle} : {diff}")
if ecarts:
    sys.exit("\n".join(ecarts[:40]))
if max(jv["csv_jour"].count("\r\n"), jv["csv_h24"].count("\r\n")) <= 10:
    print("(échantillon court : moins de dix lignes de CSV)")
print("essai stats : ok")
