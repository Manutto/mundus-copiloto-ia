import type L from 'leaflet';
import type { Bounds } from '../types/projects';

export const SANTIAGO: Bounds = { minLon: -70.75, minLat: -33.55, maxLon: -70.55, maxLat: -33.35 };
export const CLINICA: Bounds = {
  minLon: -70.6391,
  minLat: -33.4416,
  maxLon: -70.6175,
  maxLat: -33.4236,
};
export function normalized(a: L.LatLng, b: L.LatLng): Bounds {
  const rnd = (n: number) => Number(n.toFixed(6));
  return {
    minLon: rnd(Math.min(a.lng, b.lng)),
    maxLon: rnd(Math.max(a.lng, b.lng)),
    minLat: rnd(Math.min(a.lat, b.lat)),
    maxLat: rnd(Math.max(a.lat, b.lat)),
  };
}
export function valid(b: Bounds) {
  return (
    b.minLat >= -90 &&
    b.maxLat <= 90 &&
    b.minLon >= -180 &&
    b.maxLon <= 180 &&
    b.minLat < b.maxLat &&
    b.minLon < b.maxLon
  );
}
export const fitBounds = (b: Bounds): L.LatLngBoundsExpression => [
  [b.minLat, b.minLon],
  [b.maxLat, b.maxLon],
];
