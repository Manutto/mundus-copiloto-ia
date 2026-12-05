# Permite importar los scripts (agente_comun, estimar_costo, ...) desde scripts/tests/.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import pytest


@pytest.fixture(autouse=True)
def runner_temp(tmp_path, monkeypatch):
    """Simula RUNNER_TEMP de GitHub Actions: las pruebas escriben sus salidas en tmp_path."""
    monkeypatch.setenv("RUNNER_TEMP", str(tmp_path))
    return tmp_path
