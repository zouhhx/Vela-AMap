import { coordinate, coordType, object } from './validation.js';
import { invalid } from './errors.js';

const PI = Math.PI;
const A = 6378245;
const EE = 0.00669342162296594323;
const X_PI = PI * 3000 / 180;
const outsideChina = ({ latitude: lat, longitude: lng }) => lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271;

function wgsToGcj(point) {
  if (outsideChina(point)) return { ...point };
  const { latitude: lat, longitude: lng } = point;
  const x = lng - 105;
  const y = lat - 35;
  const waves = (20 * Math.sin(6 * x * PI) + 20 * Math.sin(2 * x * PI)) * 2 / 3;
  let dLat = -100 + 2 * x + 3 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x)) + waves;
  dLat += (20 * Math.sin(y * PI) + 40 * Math.sin(y / 3 * PI)) * 2 / 3;
  dLat += (160 * Math.sin(y / 12 * PI) + 320 * Math.sin(y * PI / 30)) * 2 / 3;
  let dLng = 300 + x + 2 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x)) + waves;
  dLng += (20 * Math.sin(x * PI) + 40 * Math.sin(x / 3 * PI)) * 2 / 3;
  dLng += (150 * Math.sin(x / 12 * PI) + 300 * Math.sin(x / 30 * PI)) * 2 / 3;
  const rad = lat / 180 * PI;
  const magic = 1 - EE * Math.sin(rad) ** 2;
  return {
    latitude: lat + dLat * 180 / ((A * (1 - EE)) / (magic * Math.sqrt(magic)) * PI),
    longitude: lng + dLng * 180 / (A / Math.sqrt(magic) * Math.cos(rad) * PI),
  };
}

function gcjToWgs(point) {
  if (outsideChina(point)) return { ...point };
  let candidate = { ...point };
  for (let i = 0; i < 8; i++) {
    const actual = wgsToGcj(candidate);
    candidate.latitude -= actual.latitude - point.latitude;
    candidate.longitude -= actual.longitude - point.longitude;
  }
  return candidate;
}

function gcjToBd({ latitude: lat, longitude: lng }) {
  const z = Math.hypot(lng, lat) + 0.00002 * Math.sin(lat * X_PI);
  const theta = Math.atan2(lat, lng) + 0.000003 * Math.cos(lng * X_PI);
  return { latitude: z * Math.sin(theta) + 0.006, longitude: z * Math.cos(theta) + 0.0065 };
}

function bdToGcj({ latitude, longitude }) {
  const x = longitude - 0.0065;
  const y = latitude - 0.006;
  const z = Math.hypot(x, y) - 0.00002 * Math.sin(y * X_PI);
  const theta = Math.atan2(y, x) - 0.000003 * Math.cos(x * X_PI);
  return { latitude: z * Math.sin(theta), longitude: z * Math.cos(theta) };
}

export function convert(point, from, to) {
  if (from === to) return { latitude: point.latitude, longitude: point.longitude };
  const gcj = from === 'wgs84' ? wgsToGcj(point) : from === 'bd09' ? bdToGcj(point) : point;
  return to === 'wgs84' ? gcjToWgs(gcj) : to === 'bd09' ? gcjToBd(gcj) : { latitude: gcj.latitude, longitude: gcj.longitude };
}

export function convertCoordinates(body) {
  object(body);
  if (body.from === undefined || body.to === undefined) invalid('from and to coordinate types are required');
  const from = coordType(body.from);
  const to = coordType(body.to);
  if (!Array.isArray(body.points) || body.points.length < 1 || body.points.length > 100) invalid('points must contain 1-100 coordinates');
  return {
    coordType: to,
    method: from === to ? 'identity' : 'local-approximation',
    points: body.points.map((point) => convert(coordinate(point), from, to)),
  };
}

export function haversine(a, b) {
  const rad = PI / 180;
  const dLat = (b.latitude - a.latitude) * rad;
  const dLng = (b.longitude - a.longitude) * rad;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.latitude * rad) * Math.cos(b.latitude * rad) * Math.sin(dLng / 2) ** 2;
  return 6371000 * 2 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, h))));
}
