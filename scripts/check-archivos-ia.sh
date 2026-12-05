#!/bin/sh
# Falla si el repo contiene archivos de asistentes de IA (DAS, sección 8).
#   sh scripts/check-archivos-ia.sh           revisa todos los archivos rastreados (job seguridad)
#   sh scripts/check-archivos-ia.sh --staged  revisa solo lo que está en el stage (hook pre-commit)
# Usa la lista scripts/archivos-ia.txt con la sintaxis de .gitignore. El .gitignore solo no basta:
# un archivo ya rastreado se sigue subiendo.
set -eu

raiz="$(git rev-parse --show-toplevel)"
cd "$raiz"
lista="scripts/archivos-ia.txt"

if [ "${1:-}" = "--staged" ]; then
  # Archivos agregados, copiados, modificados o renombrados en el stage.
  encontrados="$(git diff --cached --name-only --diff-filter=ACMR -z \
    | xargs -0 -r git ls-files -ci --exclude-from="$lista" --)"
else
  encontrados="$(git ls-files -ci --exclude-from="$lista")"
fi

if [ -n "$encontrados" ]; then
  echo "Archivos de asistentes de IA en el repo (DAS, sección 8):"
  echo "$encontrados" | sed 's/^/  - /'
  echo "Sácalos del índice con: git rm --cached <archivo> (quedan en tu disco)."
  exit 1
fi
echo "OK: sin archivos de asistentes de IA."
