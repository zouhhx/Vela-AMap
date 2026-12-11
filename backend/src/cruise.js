import { createHash } from 'node:crypto';
import { ApiError } from './errors.js';
import { convert, haversine } from './coordinates.js';
import { cruiseRequest } from './validation.js';

export const capabilities = Object.freeze({
  provider: 'baidu',
  cruise: 'http',
  speedLimitSource: 'camera',
  continuousSpeedLimit: false,
  lanes: 'permission-dependent',
  intervalTracking: false,
  roadStream: 'sse-from-http',
  beyondVisualRange: 'awaiting-approval-and-official-protocol',
  navigation: 'route-planning-only',
});

const laneNames = { 0: 'EMPTY', 1: 'STRAIGHT', 4: 'LEFT', 5: 'BUS', 6: 'VARIABLE', 7: 'HOV', 8: 'TIDAL' };
const safeNumber = (value) => value !== null && value !== '' && ['number', 'string'].includes(typeof value) && Number.isFinite(Number(value)) ? Number(value) : null;
const identifier = (value) => typeof value === 'string' && value.length <= 256 ? value : Number.isSafeInteger(value) ? String(value) : null;
const positiveLimit = (value) => {
  const n = safeNumber(value);
  return Number.isInteger(n) && n > 0 && n <= 300 ? n : null;
};

function cameraType(code) {
  if ([1, 40, 41, 58].includes(code)) return 'SPEED';
  if (code === 26) return 'MOBILE';
  if ([5, 9].includes(code)) return 'INTERVAL';
  return 'OTHER';
}

function parsePosition(value) {
  if (typeof value !== 'string') return null;
  const parts = value.split(',');
  if (parts.length !== 2) return null;
  const longitude = safeNumber(parts[0].trim());
  const latitude = safeNumber(parts[1].trim());
  if (latitude === null || longitude === null || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return null;
  return { latitude, longitude };
}

export function emptyRoad(timestampMs) {
  return {
    roadId: null, pathId: null, roadName: null,
    speedLimit: null, speedLimitType: null,
    cameras: [], lanes: [], cameraAhead: false, cameraType: 'OTHER', distanceToCameraM: 0,
    interval: { phase: 'NONE', distanceToStartM: 0, traveledM: 0, elapsedS: 0, avgKmh: 0, lengthM: 0 },
    confidence: 0, dataVersion: null, timestampMs, isValid: false,
  };
}

export function normalizeCruise(data, request, timestampMs) {
  if (!data.result || !Array.isArray(data.result.routes)) throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', 'Map provider returned an invalid cruise response');
  const road = emptyRoad(timestampMs);
  const route = data.result.routes[0];
  if (data.result.routes.length && (!route || typeof route !== 'object' || Array.isArray(route))) {
    throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', 'Map provider returned an invalid cruise route');
  }
  if (route) {
    const current = convert(request.points.at(-1), request.coordType, 'gcj02');
    road.isValid = true;
    road.dataVersion = identifier(route.data_version);
    road.cameras = (Array.isArray(route.camera_list) ? route.camera_list : []).slice(0, 1000).flatMap((camera) => {
      if (!camera || typeof camera !== 'object') return [];
      const location = parsePosition(camera.position);
      if (!location) return [];
      const signedDistance = safeNumber(camera.distance_to_pos);
      if (signedDistance !== null && signedDistance < 0) return [];
      const type = cameraType(safeNumber(camera.type));
      return [{
        type, speedLimit: type === 'OTHER' ? null : positiveLimit(camera.speed_limit),
        priority: safeNumber(camera.priority) ?? 0,
        ...location,
        linkId: identifier(camera.linkid),
        offsetM: safeNumber(camera.offset) ?? 0,
        distanceM: signedDistance ?? haversine(current, location),
      }];
    });
    const enforced = road.cameras.filter((camera) => camera.type !== 'OTHER').sort((a, b) => a.distanceM - b.distanceM);
    const nearest = enforced[0];
    road.speedLimit = enforced.find((camera) => camera.speedLimit !== null)?.speedLimit ?? null;
    road.cameraAhead = !!nearest;
    road.cameraType = nearest?.type ?? 'OTHER';
    road.distanceToCameraM = nearest?.distanceM ?? 0;
    const laneInfo = Array.isArray(route.lane_info) ? route.lane_info[0] : null;
    road.lanes = (Array.isArray(laneInfo?.lanes) ? laneInfo.lanes : []).slice(0, 9).toReversed().map((lane) => ({
      directions: [...new Set((Array.isArray(lane?.direction) && lane.direction.length ? lane.direction : [0]).map((code) => Object.hasOwn(laneNames, code) ? laneNames[code] : 'EMPTY'))],
      validityPeriod: null,
    }));
  }
  return { schemaVersion: 1, coordType: 'gcj02', road, capabilities };
}

export function cruiseParameters(request) {
  const latest = request.points.at(-1);
  const type = request.coordType === 'bd09' ? 'bd09ll' : request.coordType;
  return {
    origin: `${latest.latitude},${latest.longitude}`,
    gps_direction: Math.floor(latest.bearingDeg),
    speed: Math.min(56, Math.floor(latest.speedMps)),
    point_list: request.points.map((point) => [
      point.longitude, point.latitude, 0, 0, 0,
      Math.min(56, Math.floor(point.speedMps)), Math.floor(point.bearingDeg), Math.floor(point.accuracyM),
      1, 2, 4, Math.floor(point.timestampMs / 1000),
    ].join(',')).join(';'),
    ext_info: 20,
    coord_type: type,
    ret_coordtype: 'gcj02',
  };
}

export class CruiseGateway {
  constructor({ client, cache, quota, now = Date.now, minIntervalMs = 3000, onRoad = () => {} }) {
    Object.assign(this, { client, cache, quota, now, minIntervalMs, onRoad });
    this.sessions = new Map();
    this.nextRequestAt = 0;
  }

  async request(mode, body) {
    const request = cruiseRequest(body, this.now());
    if ((this.sessions.get(request.sessionId)?.timestampMs ?? 0) > request.points.at(-1).timestampMs) {
      throw new ApiError(409, 'OUT_OF_ORDER_LOCATION', 'A newer location has already been submitted');
    }
    const key = createHash('sha256').update(JSON.stringify({ mode, request })).digest('hex');
    return this.cache.load(`cruise:${key}`, 3000, async () => {
      const now = this.now();
      this.sweep();
      const previous = this.sessions.get(request.sessionId);
      if (previous && request.points.at(-1).timestampMs <= previous.timestampMs) {
        throw new ApiError(409, 'OUT_OF_ORDER_LOCATION', 'A newer location has already been submitted');
      }
      if (!previous && this.sessions.size >= 128) throw new ApiError(503, 'SESSION_LIMIT', 'Gateway session limit reached', 60);
      if (now < this.nextRequestAt) throw new ApiError(429, 'CRUISE_THROTTLED', 'Cruise requests must be spaced at least three seconds apart', Math.max(1, Math.ceil((this.nextRequestAt - now) / 1000)));
      this.quota.take();
      this.nextRequestAt = now + this.minIntervalMs;
      const state = { timestampMs: request.points.at(-1).timestampMs, until: now + 600_000, detected: false };
      this.sessions.set(request.sessionId, state);
      const endpoint = mode === 'refresh' && previous?.detected ? 'refresh' : 'detection';
      try {
        const data = await this.client.get(`/api_cruise/v1/${endpoint}`, cruiseParameters(request));
        if (this.sessions.get(request.sessionId) !== state) throw new ApiError(409, 'OUT_OF_ORDER_LOCATION', 'A newer location has already been submitted');
        const observedAt = Math.min(this.now(), request.points.at(-1).timestampMs);
        const result = normalizeCruise(data, request, observedAt);
        if (this.now() - observedAt > 15_000) result.road = emptyRoad(observedAt);
        state.detected = result.road.isValid;
        this.onRoad(request.sessionId, result);
        return result;
      } catch (error) {
        if (this.sessions.get(request.sessionId) === state) {
          this.onRoad(request.sessionId, { schemaVersion: 1, coordType: 'gcj02', road: emptyRoad(this.now()), capabilities });
        }
        throw error;
      }
    });
  }

  sweep() {
    const now = this.now();
    for (const [id, session] of this.sessions) if (session.until <= now) this.sessions.delete(id);
  }
}
