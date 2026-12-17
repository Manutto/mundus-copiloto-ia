from __future__ import annotations

import re
import unicodedata

from llm.modelos import Faltante, FuenteRevision

LEY = FuenteRevision(tipo="Normativa", titulo="Ley 19.300, artículo 11",
    url="https://www.bcn.cl/leychile/navegar?idNorma=30667&idParte=8640083")
REGLAMENTO = "https://www.bcn.cl/leychile/navegar?idNorma=1053563"
AVES = FuenteRevision(tipo="Criterio SEA", titulo="Aves y quirópteros en líneas de transmisión y parques eólicos",
    url="https://www.sea.gob.cl/sites/default/files/imce/archivos/2026/01/30/DT_Aves-quiropteros_2026_resoluci%C3%B3n.pdf")
AGUA = FuenteRevision(tipo="Criterio SEA", titulo="Contenidos técnicos para la evaluación ambiental del recurso hídrico",
    url="https://www.sea.gob.cl/sites/default/files/imce/archivos/2022/09/21/05_dt_recurso_hidrico.pdf")
TRANSPORTE = FuenteRevision(tipo="Guía SEA", titulo="Guía para la descripción de la acción del transporte terrestre en el SEIA",
    url="https://www.sea.gob.cl/sites/default/files/imce/archivos/2017/11/24/guia_transpport_171122_web.pdf")
PAS_140 = FuenteRevision(tipo="Guía PAS", titulo="Guía trámite PAS 140, sección 6",
    url="https://www.sea.gob.cl/sites/default/files/imce/archivos/2024/11/14/Guia_PAS_140_2024.pdf#page=20")
PAS_156 = FuenteRevision(tipo="Guía PAS", titulo="Guía trámite PAS 156, modificaciones de cauce",
    url="https://www.sea.gob.cl/documentacion/guias-y-criterios/guia-tramite-pas-del-articulo-156-del-reglamento-del-seia-permiso")


def regla(dato: str, motivo: str, decision: str, *fuentes: FuenteRevision) -> Faltante:
    return Faltante(dato=dato, motivo=motivo, decisionDependiente=decision,
                    responsableSugerido="Profesional ambiental", fuentes=list(fuentes))


def revisiones(codigo: str, ingreso: str, tipologia: str, descripcion: str) -> list[Faltante]:
    if ingreso not in {"DIA", "EIA"}:
        return []
    articulo, letra, parte = ("19", "a", "9369831") if ingreso == "DIA" else ("18", "c", "9369829")
    ds40 = FuenteRevision(tipo="Normativa", titulo=f"D.S. 40, artículo {articulo}, letra {letra}",
                           url=f"{REGLAMENTO}&idParte={parte}")
    descripcion = unicodedata.normalize("NFKD", descripcion.lower()).encode("ascii", "ignore").decode()
    tipologia = tipologia.strip().lower().rstrip(".")
    if codigo == "1.5.1":
        return [regla("Cruces del trazado o de las obras con receptores y áreas sensibles",
            "Contrastar el plano de emplazamiento con los receptores y áreas sensibles del entorno. Registrar el resultado de esa revisión.",
            "Determinar qué antecedentes se necesitan para revisar los efectos del artículo 11.", LEY, ds40)]
    if codigo == "1.7.1":
        alertas = [regla("Rutas y frecuencia de transporte asociadas a la construcción",
            "Revisar en los antecedentes los viajes, rutas, tipo de vehículos y frecuencia de los traslados asociados a las obras.",
            "Delimitar la actividad de transporte que se debe caracterizar.", TRANSPORTE, ds40)]
        if tipologia == "b.1" and "transmision" in descripcion:
            alertas.append(regla("Tramos de la línea que requieren revisión de aves y quirópteros",
                "Cruzar el trazado y las características de la línea con los antecedentes de fauna del corredor.",
                "Definir dónde corresponde profundizar el análisis de interacción de fauna con la línea.", AVES, LEY))
        if tipologia == "c" and re.search(r"hidroelectric", descripcion):
            alertas.append(regla("Ubicación de las obras respecto del cauce y alcance de la intervención",
                "Revisar en planos si las obras modifican el cauce y describir el alcance de esa intervención, si existe.",
                "Determinar si corresponde revisar la aplicabilidad del PAS 156 y qué obras evaluar.", AGUA, PAS_156))
        return alertas
    if codigo == "1.7.10":
        return [regla("Instalaciones propias para el manejo de residuos sólidos no peligrosos en construcción",
            "Verificar si el diseño contempla instalaciones propias de acumulación u otro manejo. Si existen, identificar su función, ubicación y capacidad.",
            "Determinar si corresponde revisar el PAS 140 para alguna instalación del proyecto.", PAS_140, ds40)]
    return []


def fragmentos_revision(alertas: list[Faltante]) -> list[dict]:
    return [
        {"fragmentoId": f"revision-{i}", "titulo": "Revisión técnica orientativa",
         "texto": f"{alerta.motivo} Se revisa para: {alerta.decisionDependiente} Referencias: "
                  + "; ".join(f.titulo for f in alerta.fuentes)}
        for i, alerta in enumerate(alertas, 1)
    ]
