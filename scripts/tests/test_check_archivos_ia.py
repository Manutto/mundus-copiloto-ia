"""Pruebas de scripts/check-archivos-ia.sh en un repo git temporal."""
import shutil
import subprocess
from pathlib import Path

import pytest

import agente_comun as ac

SCRIPT = ac.RAIZ / "scripts" / "check-archivos-ia.sh"
LISTA = ac.RAIZ / "scripts" / "archivos-ia.txt"

pytestmark = pytest.mark.skipif(not (shutil.which("git") and shutil.which("sh")), reason="requiere git y sh")


def patrones(ruta: Path) -> list[str]:
    return [l.strip() for l in ruta.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]


def git(repo: Path, *args: str) -> None:
    subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)


@pytest.fixture
def repo(tmp_path):
    git(tmp_path, "init", "-q")
    git(tmp_path, "config", "user.email", "pruebas@example.com")
    git(tmp_path, "config", "user.name", "Pruebas")
    (tmp_path / "scripts").mkdir()
    shutil.copy(SCRIPT, tmp_path / "scripts" / SCRIPT.name)
    shutil.copy(LISTA, tmp_path / "scripts" / LISTA.name)
    (tmp_path / "README.md").write_text("ok\n", encoding="utf-8")
    plantillas = tmp_path / "Asistente" / "plantillas"
    plantillas.mkdir(parents=True)
    (plantillas / "redaccion_seccion.yaml").write_text("version: 1\n", encoding="utf-8")
    git(tmp_path, "add", ".")
    git(tmp_path, "commit", "-q", "-m", "inicial")
    return tmp_path


def correr(repo: Path, *args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["sh", "scripts/check-archivos-ia.sh", *args], cwd=repo, capture_output=True, text=True)


def test_repo_limpio_pasa_y_las_plantillas_del_producto_no_cuentan(repo):
    r = correr(repo)
    assert r.returncode == 0, r.stdout + r.stderr


@pytest.mark.parametrize("archivo", ["CLAUDE.md", "docs/CLAUDE.md", ".cursor/rules.mdc", "AGENTS.md",
                                     ".github/copilot-instructions.md", "prompts/sistema.txt",
                                     "notas-personales/estado.md", "guia.prompt.md"])
def test_detecta_archivos_rastreados(repo, archivo):
    ruta = repo / archivo
    ruta.parent.mkdir(parents=True, exist_ok=True)
    ruta.write_text("x\n", encoding="utf-8")
    git(repo, "add", "-f", archivo)
    git(repo, "commit", "-q", "-m", "agrega")
    r = correr(repo)
    assert r.returncode == 1
    assert archivo in r.stdout


def test_modo_staged_revisa_solo_lo_que_esta_en_el_stage(repo):
    assert correr(repo, "--staged").returncode == 0  # stage vacío
    (repo / "GEMINI.md").write_text("x\n", encoding="utf-8")
    git(repo, "add", "-f", "GEMINI.md")
    r = correr(repo, "--staged")
    assert r.returncode == 1 and "GEMINI.md" in r.stdout


def test_la_lista_es_igual_a_la_del_gitignore():
    gitignore = (ac.RAIZ / ".gitignore").read_text(encoding="utf-8")
    seccion = gitignore.split("Archivos de asistentes de IA", 1)[1].split("\n\n", 1)[0]
    en_gitignore = [l.strip() for l in seccion.splitlines()[1:] if l.strip() and not l.startswith("#")]
    assert patrones(LISTA) == en_gitignore
