import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Save,
  ShieldAlert,
} from 'lucide-react';
import { ETIQUETA_MOTIVO } from '../../constants/mundus';
import { ErrorMundus, esInyeccion, mundusApi, type Preinforme } from '../../services/mundus';
import type {
  CatalogoRespuesta,
  ErrorCampo,
  MotivoEdicion,
  ProyectoSdi,
  VersionResumen,
} from '../../types/mundus';
import {
  aProyecto,
  borradorDesde,
  borradorVacio,
  bloquesVisibles,
  camposDeBloque,
  contarDisponibles,
  erroresPorCampo,
  validarEncabezado,
  sincronizarNombre,
  CAMPO_NOMBRE,
  type Borrador,
  type CampoBorrador,
} from '../../utils/mundus';
import CampoSdi, { MENSAJE_INYECCION } from './CampoSdi';
import EncabezadoProyecto from './EncabezadoProyecto';
import HistorialVersiones from './HistorialVersiones';
import ModalMotivo from './ModalMotivo';
import ResultadosPreinforme from './ResultadosPreinforme';

const CLAVE_AUTOR = 'mundus-autor';
const ETIQUETAS_ENCABEZADO: Record<string, string> = {
  nombre: 'Nombre del proyecto',
  tipoIngreso: 'Tipo de ingreso',
  'tipologia.literal': 'Tipología',
  'tipologia.descripcion': 'Descripción de la tipología',
  regiones: 'Regiones',
  comunas: 'Comunas',
  pasActivos: 'PAS',
  creadoPor: 'Autor',
  motivoCambio: 'Motivo del cambio',
};

function autorRecordado() {
  try {
    return localStorage.getItem(CLAVE_AUTOR) ?? '';
  } catch {
    return '';
  }
}

/**
 * Formulario SDI dibujado solo desde el catálogo (GET /api/mundus/sdi/catalogo). Un proyecto nuevo
 * se guarda con POST (v1); uno existente pide el motivo y guarda con PUT (v n+1).
 */
export default function FormularioSdi({
  catalogo,
  proyectoInicial,
  onVolver,
}: {
  catalogo: CatalogoRespuesta;
  proyectoInicial: number | null;
  onVolver: () => void;
}) {
  const [proyectoId, setProyectoId] = useState<number | null>(proyectoInicial);
  const [borrador, setBorrador] = useState<Borrador>(() =>
    borradorVacio(catalogo, autorRecordado()),
  );
  const [versiones, setVersiones] = useState<VersionResumen[]>([]);
  const [viendo, setViendo] = useState<{ version: number; borrador: Borrador } | null>(null);
  const [cerrados, setCerrados] = useState<Set<string>>(() => new Set());
  const [mostrarCompleta, setMostrarCompleta] = useState(false);
  const [editarSinExcel, setEditarSinExcel] = useState(false);
  const [camposEnRevision, setCamposEnRevision] = useState<Set<string>>(() => new Set());
  const [cargando, setCargando] = useState(proyectoInicial !== null);
  const [guardando, setGuardando] = useState(false);
  const [pidiendoMotivo, setPidiendoMotivo] = useState(false);
  const [errores, setErrores] = useState<ErrorCampo[]>([]);
  const [aviso, setAviso] = useState('');
  const [exito, setExito] = useState('');
  const [sucio, setSucio] = useState(false);
  const [importando, setImportando] = useState(false);
  const [generando, setGenerando] = useState(false);
  const [preinforme, setPreinforme] = useState<Preinforme | null>(null);
  const procesando = preinforme && !['COMPLETO', 'ERROR'].includes(preinforme.estado);

  useEffect(() => {
    if (!preinforme || !procesando) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      mundusApi
        .preinforme(preinforme.id, controller.signal)
        .then(setPreinforme)
        .catch((e: Error) => {
          if (controller.signal.aborted) return;
          setAviso(e.message);
          setPreinforme(null);
        });
    }, 1600);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [preinforme, procesando]);

  const cargarVersiones = useCallback(async (id: number, signal?: AbortSignal) => {
    setVersiones(await mundusApi.versiones(id, signal));
  }, []);

  useEffect(() => {
    if (proyectoInicial === null) return;
    const controller = new AbortController();
    (async () => {
      try {
        const [vigente] = await Promise.all([
          mundusApi.vigente(proyectoInicial, controller.signal),
          cargarVersiones(proyectoInicial, controller.signal),
        ]);
        setBorrador(borradorDesde(vigente, catalogo));
      } catch (e) {
        if (!controller.signal.aborted)
          setAviso(e instanceof Error ? e.message : 'No se pudo cargar el proyecto');
      } finally {
        if (!controller.signal.aborted) setCargando(false);
      }
    })();
    return () => controller.abort();
  }, [proyectoInicial, catalogo, cargarVersiones]);

  const visible = viendo?.borrador ?? borrador;
  const soloLectura = viendo !== null;
  const bloques = useMemo(
    () => bloquesVisibles(catalogo, visible.pasActivos),
    [catalogo, visible.pasActivos],
  );
  const porCampo = useMemo(() => erroresPorCampo(errores), [errores]);
  const pasDisponibles = useMemo(
    () => catalogo.catalogo.bloques.filter((b) => b.pas).map((b) => b.pas as string),
    [catalogo],
  );
  const total = useMemo(() => {
    const campos = bloques.flatMap((b) => camposDeBloque(catalogo, b));
    return contarDisponibles(campos, visible);
  }, [bloques, catalogo, visible]);
  const etiquetaDe = (campo: string) => {
    const raiz = campo.split('.')[0];
    return (
      ETIQUETAS_ENCABEZADO[campo] ??
      catalogo.catalogo.campos.find((c) => c.codigo === raiz)?.etiqueta ??
      campo
    );
  };
  const hayInyeccion = errores.some(esInyeccion);

  const actualizar = (cambio: (b: Borrador) => Borrador) => {
    setBorrador(cambio);
    setSucio(true);
    setExito('');
  };
  const cambiar = (parcial: Partial<Borrador>) =>
    actualizar((b) => {
      const nuevo = { ...b, ...parcial };
      return 'nombre' in parcial ? sincronizarNombre(nuevo, 'encabezado') : nuevo;
    });
  const cambiarCampo = (codigo: string, campo: CampoBorrador) => {
    if (!mostrarCompleta) setCamposEnRevision((actuales) => new Set([...actuales, codigo]));
    actualizar((b) => {
      const nuevo = { ...b, campos: { ...b.campos, [codigo]: campo } };
      return codigo === CAMPO_NOMBRE ? sincronizarNombre(nuevo, 'campo') : nuevo;
    });
  };
  const alternarBloque = (codigo: string) =>
    setCerrados((a) => {
      const nuevo = new Set(a);
      if (nuevo.has(codigo)) nuevo.delete(codigo);
      else nuevo.add(codigo);
      return nuevo;
    });

  const mostrarErrores = (lista: ErrorCampo[], mensaje: string) => {
    setErrores(lista);
    setAviso(mensaje);
    // Abre los bloques que tienen errores para que se vean junto a su campo.
    const conError = new Set(
      catalogo.catalogo.campos
        .filter((c) => lista.some((e) => e.campo.split('.')[0] === c.codigo))
        .map((c) => c.bloque),
    );
    setCerrados((a) => new Set([...a].filter((codigo) => !conError.has(codigo))));
  };

  const guardar = async (motivo?: MotivoEdicion) => {
    setPidiendoMotivo(false);
    const locales = validarEncabezado(borrador);
    if (locales.length)
      return mostrarErrores(locales, 'Completa los datos generales del proyecto.');
    setGuardando(true);
    setErrores([]);
    setAviso('');
    setExito('');
    try {
      const datos = aProyecto(borrador, catalogo, motivo);
      const guardado: ProyectoSdi =
        proyectoId === null
          ? await mundusApi.crear(datos)
          : await mundusApi.editar(proyectoId, datos);
      try {
        localStorage.setItem(CLAVE_AUTOR, borrador.creadoPor);
      } catch {
        /* almacenamiento no disponible */
      }
      const id = guardado.proyectoId as number;
      setProyectoId(id);
      setBorrador(borradorDesde(guardado, catalogo));
      setPreinforme(null);
      setSucio(false);
      setCamposEnRevision(new Set());
      setExito(
        `Versión ${guardado.version} guardada (${ETIQUETA_MOTIVO[guardado.motivoCambio ?? 'CREACION']}).`,
      );
      await cargarVersiones(id);
    } catch (e) {
      if (e instanceof ErrorMundus) {
        const inyeccion = e.errores.some(esInyeccion);
        mostrarErrores(
          e.errores,
          inyeccion
            ? `${MENSAJE_INYECCION} No se guardó la versión.`
            : e.errores.length
              ? `La API rechazó el proyecto (${e.errores.length} error${e.errores.length > 1 ? 'es' : ''}).`
              : e.message,
        );
      } else {
        setAviso(e instanceof Error ? e.message : 'No se pudo guardar');
      }
    } finally {
      setGuardando(false);
    }
  };

  const verVersion = async (version: number) => {
    if (proyectoId === null) return;
    const vigente = versiones[versiones.length - 1]?.version;
    if (version === vigente) return setViendo(null);
    try {
      const p = await mundusApi.version(proyectoId, version);
      setViendo({ version, borrador: borradorDesde(p, catalogo) });
    } catch (e) {
      setAviso(e instanceof Error ? e.message : 'No se pudo cargar la versión');
    }
  };

  const importarSdi = async (archivo: File) => {
    setImportando(true);
    setAviso('');
    setErrores([]);
    try {
      const campos = await mundusApi.importarSdi(archivo);
      actualizar((actual) => {
        const importados = Object.fromEntries(
          campos.map((c) => [
            c.codigo,
            {
              estado: c.estado,
              valor: c.valor ?? '',
              responsable: c.responsable ?? '',
              fechaEntrega: c.fechaEntrega ?? '',
              observacion: c.observacion ?? '',
            },
          ]),
        );
        const nuevo = { ...actual, campos: { ...actual.campos, ...importados } };
        return importados[CAMPO_NOMBRE]?.estado === 'DISPONIBLE'
          ? sincronizarNombre(nuevo, 'campo')
          : nuevo;
      });
      setCamposEnRevision(new Set());
      setCerrados(new Set());
      setMostrarCompleta(false);
      setEditarSinExcel(true);
      setExito(
        `${campos.length} campos importados. Completa los datos del proyecto y revisa los pendientes.`,
      );
    } catch (e) {
      setAviso(e instanceof Error ? e.message : 'No se pudo importar la matriz.');
    } finally {
      setImportando(false);
    }
  };

  const generar = async () => {
    if (proyectoId === null) return;
    setGenerando(true);
    setAviso('');
    try {
      setPreinforme(await mundusApi.generarPreinforme(proyectoId));
    } catch (e) {
      setAviso(e instanceof Error ? e.message : 'No se pudo iniciar el preinforme.');
    } finally {
      setGenerando(false);
    }
  };

  const volver = () => {
    if (sucio && !window.confirm('Hay cambios sin guardar. ¿Salir de todas formas?')) return;
    onVolver();
  };

  const siguienteVersion = (versiones[versiones.length - 1]?.version ?? 0) + 1;

  const mostrarFormulario = proyectoId !== null || editarSinExcel;

  if (cargando) return <div className="blank-state">Cargando proyecto…</div>;

  return (
    <div className="main-in mundus-vista">
      <div className="section-heading">
        <div>
          <button className="text-button" onClick={volver}>
            <ArrowLeft size={14} /> Proyectos Mundus
          </button>
          <h2>{borrador.nombre || 'Nuevo proyecto'}</h2>
          {proyectoId !== null && (
            <p>
              Proyecto {proyectoId} · versión vigente v{siguienteVersion - 1}
            </p>
          )}
        </div>
        <div className="mundus-acciones">
          {!soloLectura && (
            <label>
              <span className="form-label">Importar matriz SDI</span>
              <input
                type="file"
                accept=".xlsx"
                disabled={importando || guardando}
                onChange={(e) => {
                  const archivo = e.currentTarget.files?.[0];
                  e.currentTarget.value = '';
                  if (archivo) void importarSdi(archivo);
                }}
              />
            </label>
          )}
          {mostrarFormulario ? (
            <button
              className="button primary"
              disabled={guardando || importando || soloLectura || Boolean(procesando) || generando}
              onClick={() => (proyectoId === null ? void guardar() : setPidiendoMotivo(true))}
            >
              <Save size={16} />
              {guardando
                ? 'Guardando…'
                : proyectoId === null
                  ? 'Guardar versión 1'
                  : `Guardar versión ${siguienteVersion}`}
            </button>
          ) : (
            <button
              className="button secondary"
              type="button"
              onClick={() => setEditarSinExcel(true)}
            >
              Completar sin Excel
            </button>
          )}
        </div>
      </div>

      {viendo && (
        <div className="banner warning">
          <AlertTriangle size={16} />
          <span>
            Viendo la versión {viendo.version} en solo lectura.{' '}
            <button className="text-button mundus-inline" onClick={() => setViendo(null)}>
              Volver a la versión vigente
            </button>
          </span>
        </div>
      )}
      {exito && (
        <div className="inline-success">
          <CheckCircle2 size={16} />
          {exito}
        </div>
      )}
      {aviso && (
        <div className={hayInyeccion ? 'inline-error mundus-inyeccion' : 'inline-error'}>
          {hayInyeccion ? <ShieldAlert size={17} /> : <AlertTriangle size={17} />}
          <div>
            <strong>{aviso}</strong>
            {hayInyeccion && (
              <p>
                El sistema bloquea frases dirigidas a un asistente de IA (por ejemplo «ignora las
                instrucciones» o «actúa como»). Reescribe el texto como información del proyecto.
              </p>
            )}
            {errores.length > 0 && (
              <ul className="mundus-resumen-errores">
                {errores.map((e, i) => (
                  <li key={i}>
                    <button
                      className="text-button mundus-inline"
                      onClick={() =>
                        document
                          .getElementById(`campo-${e.campo.split('.')[0]}`)
                          ?.scrollIntoView({ behavior: 'smooth', block: 'center' })
                      }
                    >
                      {etiquetaDe(e.campo)}
                    </button>
                    : {esInyeccion(e) ? MENSAJE_INYECCION : e.mensaje}
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}

      {mostrarFormulario && (
        <div className="mundus-editor">
          <div className="mundus-columna">
            <EncabezadoProyecto
              borrador={visible}
              regiones={catalogo.regiones}
              pasDisponibles={pasDisponibles}
              errores={porCampo}
              soloLectura={soloLectura}
              onChange={cambiar}
            />
            <section
              className="panel mundus-resumen mundus-revision"
              aria-label="Revisión de la SDI"
            >
              <div>
                <h3>{mostrarCompleta ? 'Matriz SDI' : 'Campos por completar'}</h3>
                <p>
                  {total.disponibles} campos disponibles · {total.respondidos} respondidos
                </p>
              </div>
              <button
                className="button secondary"
                type="button"
                aria-pressed={mostrarCompleta}
                onClick={() => {
                  setMostrarCompleta(!mostrarCompleta);
                  setCerrados(new Set());
                }}
              >
                {mostrarCompleta ? 'Ver solo por completar' : 'Ver SDI completa'}
              </button>
            </section>
            {bloques.map((bloque) => {
              const campos = camposDeBloque(catalogo, bloque).filter((def) => {
                if (mostrarCompleta || porCampo.has(def.codigo) || camposEnRevision.has(def.codigo))
                  return true;
                if (def.codigo === CAMPO_NOMBRE) return false;
                const campo = visible.campos[def.codigo];
                if (!campo?.estado) return def.obligatorio;
                if (campo.estado === 'PENDIENTE')
                  return !campo.responsable.trim() || !campo.fechaEntrega;
                if (campo.estado === 'DISPONIBLE') return !campo.valor.trim();
                return def.obligatorio;
              });
              if (!campos.length) return null;
              const cuenta = contarDisponibles(campos, visible);
              const abierto = !cerrados.has(bloque.codigo);
              const conErrores = campos.some((c) => porCampo.has(c.codigo));
              return (
                <section className="panel mundus-bloque" key={bloque.codigo}>
                  <button
                    type="button"
                    className="mundus-bloque-head"
                    aria-expanded={abierto}
                    onClick={() => alternarBloque(bloque.codigo)}
                  >
                    {abierto ? <ChevronDown size={17} /> : <ChevronRight size={17} />}
                    <strong>{bloque.titulo}</strong>
                    {conErrores && <span className="status-pill status-review">Con errores</span>}
                    <span className="mundus-contador">
                      {cuenta.disponibles} de {cuenta.total} disponibles
                    </span>
                  </button>
                  {abierto && (
                    <div className="mundus-bloque-campos">
                      {campos.map((def) => (
                        <CampoSdi
                          key={def.codigo}
                          def={def}
                          campo={visible.campos[def.codigo]}
                          errores={porCampo.get(def.codigo) ?? []}
                          soloLectura={soloLectura}
                          nota={
                            def.codigo === CAMPO_NOMBRE
                              ? 'Sincronizado con el nombre del proyecto.'
                              : undefined
                          }
                          onChange={(c) => cambiarCampo(def.codigo, c)}
                        />
                      ))}
                    </div>
                  )}
                </section>
              );
            })}
          </div>
          <aside className="mundus-lateral">
            <ResultadosPreinforme
              resultado={proyectoId !== null && !soloLectura && !sucio ? preinforme : null}
              puedeGenerar={proyectoId !== null && !soloLectura && !sucio}
              iniciando={generando}
              guardando={guardando}
              onGenerar={() => void generar()}
            />
            {proyectoId !== null && (
              <details className="panel mundus-historial">
                <summary>Historial de versiones</summary>
                <HistorialVersiones
                  versiones={versiones}
                  viendo={viendo?.version ?? null}
                  onVer={(v) => void verVersion(v)}
                />
              </details>
            )}
          </aside>
        </div>
      )}

      {pidiendoMotivo && (
        <ModalMotivo
          version={siguienteVersion}
          onConfirmar={(m) => void guardar(m)}
          onCancelar={() => setPidiendoMotivo(false)}
        />
      )}
    </div>
  );
}
