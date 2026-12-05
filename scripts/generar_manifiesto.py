"""Genera el manifiesto del agente, agente.json (DAS, secciones 2.3 y 6.4).

Reúne lo que define el comportamiento del agente:
- el SHA del código;
- la versión de cada plantilla de prompt;
- el proveedor y el modelo LLM configurados (LLM_PROVEEDOR y LLM_MODELO);
- el modelo de embeddings y su revisión (EMBEDDING_MODEL y EMBEDDING_REVISION);
- el hash del corpus RAG (CORPUS_HASH), o "no-disponible-en-ci".

`version` es un hash corto de todo lo anterior salvo el SHA: dos generaciones con la misma
versión usaron las mismas plantillas, modelos y corpus. El job imagen pone esa versión como etiqueta
OCI (mundus.agente.version) de las imágenes de backend y frontend; el manifiesto entrará a la imagen
del asistente cuando exista (pendiente de I3 e I4).

Uso: python scripts/generar_manifiesto.py --salida agente.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys

import agente_comun as ac

NO_CONFIGURADO = "no-configurado"
MODELO_EMBEDDINGS = "intfloat/multilingual-e5-base"


def sha_del_codigo() -> str:
    if os.getenv("GITHUB_SHA"):
        return os.environ["GITHUB_SHA"]
    try:
        return subprocess.run(
            ["git", "rev-parse", "HEAD"], cwd=ac.RAIZ, capture_output=True, text=True, check=True
        ).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return "desconocido"


def manifiesto(entorno: dict[str, str]) -> dict:
    datos = {
        "plantillas": {p["proposito"]: p["version"] for p in ac.plantillas().values()},
        "llm": {
            "proveedor": entorno.get("LLM_PROVEEDOR") or NO_CONFIGURADO,
            "modelo": entorno.get("LLM_MODELO") or NO_CONFIGURADO,
        },
        "embeddings": {
            "modelo": entorno.get("EMBEDDING_MODEL") or MODELO_EMBEDDINGS,
            # La revisión fija de e5 es el pendiente 7 del DAS (I3).
            "revision": entorno.get("EMBEDDING_REVISION") or "no-fijada",
        },
        "corpus": entorno.get("CORPUS_HASH") or "no-disponible-en-ci",
    }
    canonico = json.dumps(datos, sort_keys=True, ensure_ascii=False).encode("utf-8")
    return {"version": hashlib.sha256(canonico).hexdigest()[:12], "codigo": sha_del_codigo(), **datos}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--salida", type=ac.ruta_en_repo, default=ac.RAIZ / "agente.json")
    args = parser.parse_args(argv)
    datos = manifiesto(dict(os.environ))
    args.salida.parent.mkdir(parents=True, exist_ok=True)
    args.salida.write_text(json.dumps(datos, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(datos, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
