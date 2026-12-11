import { invalid } from './errors.js';

export function object(value, name = 'body') {
  if (!value || typeof value !== 'object' || Array.isArray(value)) invalid(`${name} must be an object`);
  return value;
}

export function text(value, name, max = 128) {
  if (typeof value !== 'string' || !value.trim() || value.length > max || /[\u0000-\u001f\u007f]/.test(value)) {
    invalid(`${name} must be a non-empty string of at most ${max} characters`);
  }
  return value.trim();
}

export function number(value, name, min, max) {
  if (typeof value !== 'number' || !Number.isFinite(value) || value < min || value > max) {
    invalid(`${name} must be a number between ${min} and ${max}`);
  }
  return value;
}

export function integer(value, name, min, max) {
  number(value, name, min, max);
  if (!Number.isSafeInteger(value)) invalid(`${name} must be an integer`);
  return value;
}

export function coordType(value = 'wgs84') {
  if (!['wgs84', 'gcj02', 'bd09'].includes(value)) invalid('coordType must be wgs84, gcj02 or bd09');
  return value;
}

export function coordinate(value, name = 'point') {
  object(value, name);
  return {
    latitude: number(value.latitude, `${name}.latitude`, -90, 90),
    longitude: number(value.longitude, `${name}.longitude`, -180, 180),
  };
}

export function sessionId(value) {
  if (typeof value !== 'string' || !/^[a-zA-Z0-9_-]{1,64}$/.test(value)) invalid('sessionId must contain 1-64 letters, digits, underscores or hyphens');
  return value;
}

export function cruiseRequest(body, now) {
  object(body);
  const id = sessionId(body.sessionId);
  const type = coordType(body.coordType);
  if (!Array.isArray(body.points) || body.points.length < 1 || body.points.length > 25) invalid('points must contain 1-25 GPS samples');
  let previous = 0;
  const points = body.points.map((point) => {
    const location = coordinate(point);
    const timestampMs = integer(point.timestampMs, 'timestampMs', now - 120_000, now + 5000);
    if (timestampMs <= previous) invalid('points must have strictly increasing timestamps');
    previous = timestampMs;
    return {
      ...location,
      speedMps: number(point.speedMps, 'speedMps', 0, 150),
      bearingDeg: number(point.bearingDeg, 'bearingDeg', 0, 359.999999),
      accuracyM: number(point.accuracyM, 'accuracyM', 0, 2000),
      timestampMs,
    };
  });
  if (now - points.at(-1).timestampMs > 15_000) invalid('latest GPS sample is stale');
  return { sessionId: id, coordType: type, points };
}
