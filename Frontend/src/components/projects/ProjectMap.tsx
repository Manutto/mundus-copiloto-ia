import { useEffect, useLayoutEffect, useRef } from 'react';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { safeExternalUrl, type Bounds, type Project } from '../../api';
import { fitBounds, normalized, SANTIAGO, valid } from '../../utils/projectMap';

export default function ProjectMap({
  bounds,
  results,
  drawing,
  onBoundsChange,
  onDrawingChange,
  focusedProject,
  restrictArea,
}: {
  bounds: Bounds;
  results: Project[];
  drawing: boolean;
  onBoundsChange: (b: Bounds) => void;
  onDrawingChange: (d: boolean) => void;
  focusedProject: number | null;
  restrictArea: boolean;
}) {
  const container = useRef<HTMLDivElement>(null);
  const map = useRef<L.Map | null>(null);
  const rect = useRef<L.Rectangle | null>(null);
  const markers = useRef<L.LayerGroup | null>(null);
  const pointRef = useRef<L.LatLng | null>(null);
  const drawingRef = useRef(false);
  const boundsFn = useRef(onBoundsChange);
  const drawingFn = useRef(onDrawingChange);
  const markerList = useRef<L.CircleMarker[]>([]);
  // Los callbacks más recientes se guardan después de cada render, no durante el render.
  useLayoutEffect(() => {
    boundsFn.current = onBoundsChange;
    drawingFn.current = onDrawingChange;
  });
  useEffect(() => {
    if (!container.current) return;
    const m = L.map(container.current, { zoomControl: false }).setView([-33.45, -70.65], 11);
    map.current = m;
    L.control.zoom({ position: 'bottomright' }).addTo(m);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors',
    }).addTo(m);
    markers.current = L.layerGroup().addTo(m);
    rect.current = L.rectangle(fitBounds(SANTIAGO), {
      color: '#007e73',
      weight: 2,
      dashArray: '6 6',
      fillColor: '#0b8b7a',
      fillOpacity: 0.08,
    }).addTo(m);
    m.fitBounds(fitBounds(SANTIAGO), { padding: [40, 40] });
    m.on('click', (e: L.LeafletMouseEvent) => {
      if (!drawingRef.current) return;
      if (!pointRef.current) {
        pointRef.current = e.latlng;
        m.getContainer().style.cursor = 'crosshair';
      } else {
        const b = normalized(pointRef.current, e.latlng);
        pointRef.current = null;
        drawingRef.current = false;
        m.getContainer().style.cursor = '';
        if (valid(b)) {
          boundsFn.current(b);
          m.fitBounds(fitBounds(b), { padding: [32, 32] });
        }
        drawingFn.current(false);
      }
    });
    m.on('mousemove', (e: L.LeafletMouseEvent) => {
      if (!drawingRef.current || !pointRef.current || !rect.current) return;
      const b = normalized(pointRef.current, e.latlng);
      if (valid(b)) rect.current.setBounds(fitBounds(b));
    });
    return () => {
      m.remove();
      map.current = null;
      rect.current = null;
      markers.current = null;
    };
  }, []);
  useEffect(() => {
    drawingRef.current = drawing;
    if (map.current) map.current.getContainer().style.cursor = drawing ? 'crosshair' : '';
    if (!drawing) {
      pointRef.current = null;
      rect.current?.setBounds(fitBounds(bounds));
    }
  }, [drawing, bounds]);
  useEffect(() => {
    rect.current?.setStyle({ opacity: restrictArea ? 1 : 0, fillOpacity: restrictArea ? 0.08 : 0 });
    if (rect.current) rect.current.setBounds(fitBounds(bounds));
    if (restrictArea)
      map.current?.fitBounds(fitBounds(bounds), { padding: [32, 32], animate: false });
  }, [bounds, restrictArea]);
  useEffect(() => {
    markers.current?.clearLayers();
    markerList.current = [];
    if (!markers.current) return;
    results.forEach((p, i) => {
      if (!p.geometry || !Number.isFinite(p.geometry.x) || !Number.isFinite(p.geometry.y)) return;
      const attrs = p.attributes || {};
      const marker = L.circleMarker([p.geometry.y, p.geometry.x], {
        radius: 8,
        color: '#ffffff',
        weight: 2,
        fillColor: p.tipo === 'DIA' ? '#178778' : '#275a94',
        fillOpacity: 0.95,
      });
      const div = document.createElement('div');
      div.className = 'project-popup';
      const title = document.createElement('strong');
      title.textContent = String(attrs.NOMBRE_PROYECTO ?? 'Proyecto sin nombre');
      div.appendChild(title);
      const info = document.createElement('p');
      info.textContent = `${p.tipo} · ${attrs.ESTADO_EVALUACION || 'Estado no indicado'} · ${attrs.COMUNAS || attrs.REGION || ''}`;
      div.appendChild(info);
      const url = safeExternalUrl(attrs.URL_EXPEDIENTE);
      if (url) {
        const a = document.createElement('a');
        a.href = url;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        a.textContent = 'Abrir expediente SEA ↗';
        div.appendChild(a);
      }
      marker.bindPopup(div);
      marker.addTo(markers.current!);
      markerList.current[i] = marker;
    });
    if (!restrictArea && markerList.current.length) {
      const points = markerList.current.filter(Boolean).map((marker) => marker.getLatLng());
      if (points.length)
        map.current?.fitBounds(L.latLngBounds(points), {
          padding: [35, 35],
          maxZoom: 13,
          animate: false,
        });
    }
  }, [results, restrictArea]);
  useEffect(() => {
    if (focusedProject === null) return;
    const p = results[focusedProject];
    const marker = markerList.current[focusedProject];
    if (p?.geometry && marker && map.current) {
      map.current.setView([p.geometry.y, p.geometry.x], Math.max(13, map.current.getZoom()), {
        animate: true,
      });
      marker.openPopup();
    }
  }, [focusedProject, results]);
  return (
    <div
      ref={container}
      className="geo-map"
      role="application"
      aria-label="Mapa interactivo para seleccionar un área y visualizar proyectos del SEA"
    />
  );
}
