/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** "true" muestra "Cargar ejemplo LAT" en un build de demo (D22). Build arg en Docker. */
  readonly VITE_DEMO?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
