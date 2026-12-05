# Permite importar los scripts (agente_comun, estimar_costo, ...) desde scripts/tests/.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
