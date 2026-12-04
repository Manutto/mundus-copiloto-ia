import json
import faiss
from sentence_transformers import SentenceTransformer

class BuscadorAmbiental:
    def __init__(self, ruta_indice, ruta_textos):
        self.modelo = SentenceTransformer('intfloat/multilingual-e5-base')
        self.indice = faiss.read_index(ruta_indice)
        self.textos = []
        with open(ruta_textos, 'r', encoding='utf-8') as f:
            for linea in f:
                self.textos.append(str(json.loads(linea)))

    def buscar(self, consulta, top_k=3):
        vector_consulta = self.modelo.encode([consulta])
        distancias, indices = self.indice.search(vector_consulta, top_k)
        return [self.textos[idx] for idx in indices[0]]