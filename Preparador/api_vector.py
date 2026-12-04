from fastapi import FastAPI
from pydantic import BaseModel
from sentence_transformers import SentenceTransformer
import uvicorn

app = FastAPI(title="Embedding API para Spring Boot")

print("Cargando modelo e5-base...")
modelo = SentenceTransformer('intfloat/multilingual-e5-base')
print("Modelo cargado. API lista para recibir consultas.")

class PeticionVector(BaseModel):
    texto: str

@app.post("/vectorizar")
def vectorizar_texto(peticion: PeticionVector):
    vector = modelo.encode(peticion.texto).tolist()
    return str(vector)

if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=8000)