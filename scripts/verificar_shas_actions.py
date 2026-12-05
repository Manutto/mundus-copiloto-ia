"""Comprueba que cada action de .github/workflows/ esté fijada por SHA y que ese SHA sea el de su tag.

Cada `uses:` externo debe tener la forma `dueño/repo[/ruta]@<sha de 40 caracteres> # <tag>`
(DAS, sección 3, regla 3). El script pide a la API de GitHub el commit al que apunta el tag
(sigue los tags anotados) y falla si no coincide, si el SHA no está completo o si falta el tag.
Evita que se repita un SHA mal copiado, como el de actions/cache en el PR #4.

Uso (desde la raíz del repo): python scripts/verificar_shas_actions.py
Usa GITHUB_TOKEN o GH_TOKEN si existen (solo lectura). Devuelve 1 si encuentra errores.
"""

from __future__ import annotations

import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable

RAIZ = Path(__file__).resolve().parents[1]
WORKFLOWS = RAIZ / ".github" / "workflows"
API = "https://api.github.com"

USES = re.compile(r"^\s*(?:-\s*)?uses:\s*(?P<ref>\S+)(?:\s*#\s*(?P<tag>\S+))?")
FIJADA = re.compile(r"^(?P<repo>[\w.-]+/[\w.-]+)(?:/[\w./-]+)?@(?P<sha>[0-9a-f]{40})$")


def leer_usos(carpeta: Path = WORKFLOWS) -> list[dict]:
    """Devuelve cada `uses:` externo con su archivo, línea, referencia y tag del comentario."""
    usos = []
    for archivo in sorted(carpeta.glob("*.y*ml")):
        for numero, linea in enumerate(archivo.read_text(encoding="utf-8").splitlines(), start=1):
            m = USES.match(linea)
            if not m:
                continue
            ref = m.group("ref").strip("'\"")
            if ref.startswith(("./", "docker://")):
                continue
            usos.append({"archivo": archivo.name, "linea": numero, "ref": ref, "tag": m.group("tag")})
    return usos


def pedir_json(url: str) -> dict:
    solicitud = urllib.request.Request(url, headers={"Accept": "application/vnd.github+json"})
    token = os.getenv("GITHUB_TOKEN") or os.getenv("GH_TOKEN")
    if token:
        solicitud.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(solicitud, timeout=30) as respuesta:
        return json.load(respuesta)


def sha_del_tag(repo: str, tag: str, pedir: Callable[[str], dict] = pedir_json) -> str:
    """SHA del commit al que apunta el tag; sigue los tags anotados."""
    objeto = pedir(f"{API}/repos/{repo}/git/ref/tags/{tag}")["object"]
    while objeto["type"] == "tag":
        objeto = pedir(f"{API}/repos/{repo}/git/tags/{objeto['sha']}")["object"]
    return objeto["sha"]


def verificar(usos: list[dict], pedir: Callable[[str], dict] = pedir_json) -> tuple[list[str], list[str]]:
    errores, verificadas = [], []
    for uso in usos:
        donde = f"{uso['archivo']}:{uso['linea']}"
        m = FIJADA.match(uso["ref"])
        if not m:
            errores.append(f"{donde}: {uso['ref']} no está fijada por un SHA completo de 40 caracteres")
            continue
        if not uso["tag"]:
            errores.append(f"{donde}: {uso['ref']} no tiene el tag en un comentario (# vX.Y.Z)")
            continue
        repo, sha = m.group("repo"), m.group("sha")
        try:
            real = sha_del_tag(repo, uso["tag"], pedir)
        except (urllib.error.URLError, KeyError, ValueError) as ex:
            errores.append(f"{donde}: no se pudo resolver {repo}@{uso['tag']}: {ex}")
            continue
        if real != sha:
            errores.append(f"{donde}: {repo} {uso['tag']} apunta a {real}, pero el workflow fija {sha}")
        else:
            verificadas.append(f"{repo} {uso['tag']} → {sha} (coincide)")
    return errores, verificadas


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    usos = leer_usos()
    if not usos:
        print(f"No hay actions externas en {WORKFLOWS}.")
        return 1
    errores, verificadas = verificar(usos)
    for linea in sorted(set(verificadas)):
        print(f"OK  {linea}")
    for error in errores:
        print(f"::error::{error}")
    print(f"{len(usos)} uso(s) revisado(s), {len(errores)} error(es).")
    return 1 if errores else 0


if __name__ == "__main__":
    sys.exit(main())
