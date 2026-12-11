import { createHash } from 'node:crypto';
import { ApiError, invalid } from './errors.js';
import { coordinate, coordType, integer, object, text } from './validation.js';

const upstreamType = (value) => value === 'bd09' ? 'bd09ll' : value;
const latLng = ({ latitude, longitude }) => `${latitude},${longitude}`;
const numeric = (value) => typeof value === 'number' && Number.isFinite(value) ? value : null;
const string = (value) => typeof value === 'string' ? value : '';

function outputPoint(value) {
  if (!value || numeric(value.lat) === null || numeric(value.lng) === null || Math.abs(value.lat) > 90 || Math.abs(value.lng) > 180) return null;
  return { latitude: value.lat, longitude: value.lng };
}

function poi(item) {
  return {
    id: string(item.uid) || null,
    name: string(item.name),
    address: string(item.address),
    province: string(item.province),
    city: string(item.city),
    district: string(item.district) || string(item.area),
    location: outputPoint(item.location),
  };
}

function parsePath(value) {
  if (typeof value !== 'string' || !value) return [];
  return value.split(';').map((pair) => {
    const parts = pair.split(',');
    if (parts.length !== 2 || parts.some((part) => !part.trim())) throw new ApiError(502, 'UPSTREAM_INVALID_ROUTE', 'Map provider returned an invalid route geometry');
    const location = outputPoint({ lng: Number(parts[0]), lat: Number(parts[1]) });
    if (!location) throw new ApiError(502, 'UPSTREAM_INVALID_ROUTE', 'Map provider returned an invalid route geometry');
    return location;
  });
}

function queryInteger(value, fallback, name, min, max) {
  if (value === undefined) return fallback;
  if (typeof value !== 'string' || !/^\d+$/.test(value)) invalid(`${name} must be an integer`);
  return integer(Number(value), name, min, max);
}

function arrayResult(value, name) {
  if (!Array.isArray(value)) throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', `Map provider returned an invalid ${name} response`);
  return value;
}

export class MapGateway {
  constructor({ client, cache, quota }) {
    Object.assign(this, { client, cache, quota });
  }

  get(path, params, ttlMs) {
    const key = createHash('sha256').update(JSON.stringify([path, params])).digest('hex');
    return this.cache.load(`map:${key}`, ttlMs, () => {
      this.quota.take();
      return this.client.get(path, params);
    });
  }

  async tips(query) {
    const kw = text(query.kw, 'kw');
    const region = text(query.region ?? '全国', 'region', 64);
    const data = await this.get('/place/v2/suggestion', { query: kw, region, ret_coordtype: 'gcj02' }, 30_000);
    return { coordType: 'gcj02', items: arrayResult(data.result, 'suggestion').map(poi) };
  }

  async search(query) {
    const kw = text(query.kw, 'kw');
    const region = text(query.region, 'region', 64);
    const page = queryInteger(query.page, 0, 'page', 0, 50);
    const pageSize = queryInteger(query.pageSize, 20, 'pageSize', 1, 20);
    const data = await this.get('/place/v2/search', {
      query: kw, region, city_limit: 'true', scope: 1,
      page_num: page, page_size: pageSize, ret_coordtype: 'gcj02',
    }, 30_000);
    return { coordType: 'gcj02', total: numeric(data.total) ?? 0, page, pageSize, items: arrayResult(data.results, 'POI').map(poi) };
  }

  async driving(body) {
    object(body);
    const origin = coordinate(body.origin, 'origin');
    const destination = coordinate(body.destination, 'destination');
    const type = coordType(body.coordType);
    const waypoints = body.waypoints ?? [];
    if (!Array.isArray(waypoints) || waypoints.length > 5) invalid('waypoints must contain at most 5 coordinates');
    const via = waypoints.map((point) => coordinate(point, 'waypoint'));
    const data = await this.get('/directionlite/v1/driving', {
      origin: latLng(origin), destination: latLng(destination),
      waypoints: via.length ? via.map(latLng).join('|') : undefined,
      coord_type: upstreamType(type), ret_coordtype: 'gcj02',
    }, 5000);
    const routes = arrayResult(data.result?.routes, 'route').map((route) => {
      const steps = arrayResult(route.steps, 'route steps').map((step, index) => ({
        index,
        instruction: string(step.instruction).replace(/<[^>]*>/g, ''),
        distanceM: numeric(step.distance),
        durationS: numeric(step.duration),
        direction: numeric(step.direction),
        turn: numeric(step.turn),
        start: outputPoint(step.start_location),
        end: outputPoint(step.end_location),
        geometry: parsePath(step.path),
        speedLimit: null,
      }));
      const geometry = steps.flatMap((step) => step.geometry).filter((point, i, all) => !i || point.latitude !== all[i - 1].latitude || point.longitude !== all[i - 1].longitude);
      const routeId = createHash('sha256').update(JSON.stringify([geometry, route.distance, route.duration])).digest('hex').slice(0, 24);
      return {
        routeId, distanceM: numeric(route.distance), durationS: numeric(route.duration),
        origin: outputPoint(route.origin), destination: outputPoint(route.destination),
        steps, geometry,
        navigationReady: geometry.length > 1 && steps.length > 0,
        beyondVisualRangeReady: false,
      };
    });
    return {
      schemaVersion: 1, coordType: 'gcj02', routes,
      capabilities: { turnByTurnGeometry: true, liveNavigation: false, continuousSpeedLimit: false, beyondVisualRangeRoute: false },
    };
  }

  async geocode(body) {
    object(body);
    if (body.mode === 'forward') {
      const address = text(body.address, 'address', 256);
      const city = body.city === undefined ? undefined : text(body.city, 'city', 64);
      const data = await this.get('/geocoding/v3/', { address, city, ret_coordtype: 'gcj02' }, 60_000);
      const result = data.result;
      const location = outputPoint(result?.location);
      if (!location) throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', 'Map provider returned an invalid geocoding response');
      return { coordType: 'gcj02', location, confidence: numeric(result.confidence), precise: result.precise === 1, level: string(result.level) };
    }
    if (body.mode === 'reverse') {
      const location = coordinate(body.location, 'location');
      const type = coordType(body.coordType);
      const data = await this.get('/reverse_geocoding/v3/', { location: latLng(location), coordtype: upstreamType(type), ret_coordtype: 'gcj02' }, 60_000);
      const result = data.result;
      if (!result || typeof result.formatted_address !== 'string') throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', 'Map provider returned an invalid reverse geocoding response');
      const part = result.addressComponent ?? {};
      return {
        coordType: 'gcj02', location: outputPoint(result.location), address: result.formatted_address,
        components: { country: string(part.country), province: string(part.province), city: string(part.city), district: string(part.district), street: string(part.street), streetNumber: string(part.street_number), adcode: string(part.adcode) },
      };
    }
    invalid('mode must be forward or reverse');
  }
}
