from Preparador.RAG.retriever import BuscadorAmbiental

print("Cargando el motor de búsqueda...")
buscador = BuscadorAmbiental(
    ruta_indice="Preparador/base_ambiental.index",
    ruta_textos="output/curacion/2026-10-20-final/permisos_revisados.jsonl"
)

consulta = "Construcción de parque eólico cerca de zona protegida"
print(f"\nBuscando información para: '{consulta}'\n")

resultados = buscador.buscar(consulta, top_k=3)

for i, texto in enumerate(resultados):
    print(f"--- Resultado {i+1} ---")
    print(texto, "\n")