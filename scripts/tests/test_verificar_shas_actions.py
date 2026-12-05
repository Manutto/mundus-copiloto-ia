import urllib.error

import verificar_shas_actions as v

SHA_A = "a" * 40
SHA_B = "b" * 40
SHA_TAG = "c" * 40


def api_falsa(respuestas):
    def pedir(url):
        if url not in respuestas:
            raise urllib.error.URLError(f"404 {url}")
        return respuestas[url]
    return pedir


def uso(ref, tag="v1.0.0"):
    return {"archivo": "ci.yml", "linea": 10, "ref": ref, "tag": tag}


def test_lee_los_uses_del_workflow(tmp_path):
    (tmp_path / "ci.yml").write_text(
        "steps:\n"
        f"  - uses: actions/checkout@{SHA_A} # v7.0.1\n"
        "  - uses: ./acciones/local\n"
        f"    uses: org/repo/sub/ruta@{SHA_B} # v2\n", encoding="utf-8")
    usos = v.leer_usos(tmp_path)
    assert [(u["ref"], u["tag"]) for u in usos] == [(f"actions/checkout@{SHA_A}", "v7.0.1"),
                                                   (f"org/repo/sub/ruta@{SHA_B}", "v2")]


def test_sha_que_coincide_con_el_tag():
    pedir = api_falsa({f"{v.API}/repos/actions/cache/git/ref/tags/v1.0.0": {"object": {"type": "commit", "sha": SHA_A}}})
    errores, ok = v.verificar([uso(f"actions/cache@{SHA_A}")], pedir)
    assert errores == [] and len(ok) == 1


def test_sigue_los_tags_anotados():
    pedir = api_falsa({
        f"{v.API}/repos/org/repo/git/ref/tags/v1.0.0": {"object": {"type": "tag", "sha": SHA_TAG}},
        f"{v.API}/repos/org/repo/git/tags/{SHA_TAG}": {"object": {"type": "commit", "sha": SHA_A}},
    })
    assert v.verificar([uso(f"org/repo/ruta@{SHA_A}")], pedir)[0] == []


def test_detecta_un_sha_que_no_es_el_del_tag():
    pedir = api_falsa({f"{v.API}/repos/actions/cache/git/ref/tags/v1.0.0": {"object": {"type": "commit", "sha": SHA_B}}})
    errores, _ = v.verificar([uso(f"actions/cache@{SHA_A}")], pedir)
    assert "apunta a" in errores[0]


def test_falla_sin_sha_completo_sin_tag_o_si_el_tag_no_existe():
    errores, _ = v.verificar([uso("actions/cache@v4"), uso(f"actions/cache@{SHA_A}", tag=None),
                              uso(f"actions/cache@{SHA_A}", tag="v9.9.9")], api_falsa({}))
    assert "SHA completo" in errores[0]
    assert "no tiene el tag" in errores[1]
    assert "no se pudo resolver" in errores[2]
