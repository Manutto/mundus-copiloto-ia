# Asistente/llm/cadena.py

import os
from langchain_core.prompts import ChatPromptTemplate
from langchain_anthropic import ChatAnthropic
from langchain_ollama import ChatOllama
from langchain_core.output_parsers import PydanticOutputParser
from .modelos import SeccionGenerada
from .prompts import SYSTEM_PROMPT, TEMPLATE_SECCION

def obtener_llm_principal():
    """Configura el modelo LLM principal en la nube según las variables de entorno."""
    modelo_nombre = os.getenv("LLM_PRINCIPAL", "claude-3-5-sonnet-20241022")
    return ChatAnthropic(model=modelo_nombre, temperature=0.2, max_tokens=1500)

def obtener_llm_respaldo():
    """Configura el modelo local de respaldo en Ollama."""
    modelo_local = os.getenv("LLM_RESPALDO", "qwen2.5:7b")
    return ChatOllama(model=modelo_local, temperature=0.2)

def crear_cadena_redaccion():
    """
    Crea la cadena LCEL con la estrategia de respaldo (fallback):
    Si falla la nube, entra automáticamente Ollama local.
    """
    try:
        principal = obtener_llm_principal()
    except Exception:
        principal = None
        
    respaldo = obtener_llm_respaldo()

    if principal:
        llm_con_respaldo = principal.with_fallbacks([respaldo])
    else:
        llm_con_respaldo = respaldo

    llm_estructurado = llm_con_respaldo.with_structured_output(
        SeccionGenerada, 
        include_raw=True
    )

    prompt = ChatPromptTemplate.from_messages([
        ("system", SYSTEM_PROMPT),
        ("human", TEMPLATE_SECCION)
    ])

    cadena = prompt | llm_estructurado
    
    return cadena