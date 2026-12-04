# Elección de base vectorial para la siguiente etapa

Recomendación: **mantener PostgreSQL 18 y agregar pgvector cuando se inicie RAG**.
La decisión responde al sistema actual: fichas, documentos, páginas, versiones,
permisos y evidencias ya están relacionados y almacenados en PostgreSQL/JSONB.

| Opción | Encaje con el proyecto | Coste operativo de incorporarla |
|---|---|---|
| PostgreSQL + pgvector | Vectores, metadatos y relaciones en la misma base; SQL, JOIN y transacciones. Uso local o administrado. | Instalar y mantener la extensión, crear índices y medir las consultas. Evita sincronizar otro almacén. |
| Chroma | Motor especializado en recuperación, con filtros y despliegue propio o administrado. Útil para un prototipo independiente. | Mantener otro servicio y sincronizar sus documentos con las versiones oficiales de PostgreSQL. |
| Pinecone | Servicio administrado con búsquedas y filtros por metadatos. Interesante si se prioriza delegar infraestructura cloud. | Depender de una cuenta y un servicio externo; controlar consumo, privacidad y sincronización con PostgreSQL. |

pgvector no es necesariamente el más rápido en cualquier escenario. Para nuestro
piloto, simplifica las relaciones entre cada vector y la cita, página, versión,
proyecto y reglamento que lo respaldan. Permite evaluar la recuperación sin añadir
otro sistema persistente. El precio de generar embeddings es un coste separado
de almacenar y consultar vectores, cualquiera sea la opción.

## Trabajo posterior

1. Respaldar la base actual y probar la extensión en una base aislada PG18. La
   imagen estándar `postgres:18` no debe suponerse equipada con pgvector.
2. Elegir el modelo de embeddings antes de fijar dimensión y tipo de vector.
3. Diseñar una tabla vinculada al fragmento y a su versión, con modelo, dimensión,
   fecha y huella del texto utilizado. Conservar las citas originales.
4. Empezar con búsqueda exacta y un conjunto de preguntas y respuestas de referencia.
   Medir relevancia, cobertura de evidencias, tiempos y filtros.
5. Incorporar un índice aproximado HNSW cuando las mediciones lo justifiquen.
   Evaluar los filtros de región, estado, tipo y vigencia: en búsquedas aproximadas
   los filtros pueden reducir el número de resultados y requerir ajustar el índice.

No se cambió la imagen ni el volumen PostgreSQL. No se ejecutó `CREATE EXTENSION`,
no se creó una tabla de vectores y no se generaron embeddings ni conexiones LLM.

## Fuentes oficiales

- [pgvector: instalación, Docker, búsqueda exacta y aproximada, filtros](https://github.com/pgvector/pgvector).
- [Chroma: documentación y opciones de despliegue](https://docs.trychroma.com/).
- [Pinecone: filtros por metadatos](https://docs.pinecone.io/guides/search/filter-by-metadata).
- [Pinecone: precios y consumo](https://www.pinecone.io/pricing/).

Documentación revisada para esta decisión en octubre de 2026. La disponibilidad,
los planes y las versiones deben verificarse nuevamente al implementar.
