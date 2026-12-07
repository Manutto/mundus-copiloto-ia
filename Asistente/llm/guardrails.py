# Asistente/llm/guardrails.py

from .modelos import SeccionGenerada

def aplicar_guardrails(resultado: SeccionGenerada, fragmentos_disponibles: list[str]) -> SeccionGenerada:
    """
    Valida los guardrails posteriores a la generación del LLM:
    1. Verifica que los fragmentoIds citados existan realmente en el contexto entregado.
    2. Depura evidencias huérfanas o inventadas.
    3. Ajusta el estado de la sección si se detectan incongruencias de trazabilidad.
    """
    evidencias_limpias = []
    
    for evidencia in resultado.evidencias:
        # Filtrar solo los fragmentoIds que existan de verdad en los datos provistos
        fragmentos_validos = [
            f_id for f_id in evidencia.fragmentoIds 
            if f_id in fragmentos_disponibles
        ]
        
        if fragmentos_validos:
            evidencia.fragmentoIds = fragmentos_validos
            evidencias_limpias.append(evidencia)
    
    # Actualizar la lista de evidencias con las que pasaron el filtro
    resultado.evidencias = evidencias_limpias
    
    # Regla de consistencia: si el LLM marcó la sección como RESPALDADA pero 
    # no dejó evidencias válidas, se degrada a PARCIAL por seguridad
    if not resultado.evidencias and resultado.estado == "RESPALDADA":
        resultado.estado = "PARCIAL"
        
    return resultado