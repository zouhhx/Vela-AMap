import { describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { ApiError } from '../src/errors.js';
import { cruiseRequest } from '../src/validation.js';
import { convert, convertCoordinates, haversine } from '../src/coordinates.js';
import { BaiduClient } from '../src/baidu.js';
import { MinuteQuota, ResponseCache } from '../src/cache.js';
import { capabilities, CruiseGateway, cruiseParameters, normalizeCruise } from '../src/cruise.js';
import { RoadStreams } from '../src/stream.js';

const NOW = 1_800_000_000_987;
const sample = (changes = {}) => ({
  latitude: 39.908823, longitude: 116.39747,
  speedMps: 12.9, bearingDeg: 89.9, accuracyM: 5.8, timestampMs: NOW,
  ...changes,
});
const request = (changes = {}) => ({ sessionId: 'test-session', coordType: 'gcj02', points: [sample()], ...changes });
const camera = (changes = {}) => ({
  type: 1, position: '116.4,39.91', speed_limit: 60, distance_to_pos: 100, linkid: '123', ...changes,
});
const fixture = (route = {}) => ({ status: 0, result: { routes: [{ camera_list: [], lane_info: [], ...route }] } });
const apiError = (status, code) => (error) => {
  assert.ok(error instanceof ApiError);
  assert.equal(error.status, status);
  if (code) assert.equal(error.code, code);
  return true;
};
const invalid = (body) => assert.throws(() => cruiseRequest(body, NOW), apiError(400, 'INVALID_REQUEST'));
const deferred = () => Promise.withResolvers();

function gatewayHarness(options = {}) {
  let time = NOW;
  const calls = [];
  const events = [];
  const now = () => time;
  const client = {
    get: async (path, params) => {
      calls.push({ path, params });
      return options.get ? options.get(path, params) : fixture({ camera_list: [camera()] });
    },
  };
  const cache = new ResponseCache({ now });
  const quota = new MinuteQuota(options.quotaLimit ?? 90, now);
  const gateway = new CruiseGateway({
    client, cache, quota, now, minIntervalMs: options.minIntervalMs ?? 3000,
    onRoad: (id, result) => events.push({ id, result }),
  });
  return { gateway, cache, quota, calls, events, now, advance: (ms) => { time += ms; } };
}

describe('cruiseRequest: GPS input contract', () => {
  test('accepts boundary coordinates and telemetry without mutating the input', () => {
    const body = request({ points: [
      sample({ latitude: -90, longitude: -180, speedMps: 0, bearingDeg: 0, accuracyM: 0, timestampMs: NOW - 120_000 }),
      sample({ latitude: 90, longitude: 180, speedMps: 150, bearingDeg: 359.999999, accuracyM: 2000, timestampMs: NOW + 5000 }),
    ] });
    const original = structuredClone(body);
    assert.deepEqual(cruiseRequest(body, NOW), body);
    assert.deepEqual(body, original);
  });

  for (const [field, values] of Object.entries({
    latitude: [-90.000001, 90.000001, NaN, Infinity, '39', null, undefined],
    longitude: [-180.000001, 180.000001, -Infinity, '116', null],
    speedMps: [-0.01, 150.01, NaN, Infinity, '12', null],
    bearingDeg: [-0.01, 360, NaN, '90', null],
    accuracyM: [-0.01, 2000.01, Infinity, '5', null],
    timestampMs: [NOW - 120_001, NOW + 5001, NOW + 0.5, NaN, Infinity, String(NOW), null, undefined],
  })) {
    for (const value of values) {
      test(`rejects ${field}=${String(value)}`, () => invalid(request({ points: [sample({ [field]: value })] })));
    }
  }

  for (const coordType of ['wgs84', 'gcj02', 'bd09']) {
    test(`accepts coordinate type ${coordType}`, () => assert.equal(cruiseRequest(request({ coordType }), NOW).coordType, coordType));
  }
  test('defaults an omitted coordinate type to WGS84', () => {
    assert.equal(cruiseRequest(request({ coordType: undefined }), NOW).coordType, 'wgs84');
  });
  for (const coordType of ['bd09ll', 'WGS84', '', null, 1, {}, '__proto__']) {
    test(`rejects unsupported coordinate type ${JSON.stringify(coordType)}`, () => invalid(request({ coordType })));
  }
  test('requires an object and 1-25 complete GPS samples', () => {
    for (const body of [null, [], 'body', {}, request({ points: null }), request({ points: [] }), request({ points: [null] }), request({ points: [{}] })]) invalid(body);
    const points = Array.from({ length: 25 }, (_, i) => sample({ timestampMs: NOW - 24_000 + i * 1000 }));
    assert.equal(cruiseRequest(request({ points }), NOW).points.length, 25);
    invalid(request({ points: [...points, sample({ timestampMs: NOW + 1000 })] }));
  });
  test('requires strictly increasing timestamps and a latest sample no older than 15 seconds', () => {
    for (const timestamps of [[NOW, NOW], [NOW, NOW - 1], [NOW - 20_000, NOW - 15_001]]) {
      invalid(request({ points: timestamps.map((timestampMs) => sample({ timestampMs })) }));
    }
    assert.equal(cruiseRequest(request({ points: [sample({ timestampMs: NOW - 15_000 })] }), NOW).points.length, 1);
  });
  test('rejects missing, unsafe or unbounded session identifiers', () => {
    for (const sessionId of [undefined, '', 'a'.repeat(65), '../session', 'a b', 'a\n', '会话', 12, null]) invalid(request({ sessionId }));
    assert.equal(cruiseRequest(request({ sessionId: 'a_-9'.repeat(16) }), NOW).sessionId.length, 64);
  });
  test('does not forward caller-supplied upstream parameters or unrelated GPS properties', () => {
    const clean = cruiseRequest(request({ ak: 'fake-ak', url: 'https://invalid.example', points: [sample({ linkid: 'untrusted', ak: 'fake-ak' })] }), NOW);
    assert.deepEqual(clean, request());
  });
});

describe('cruiseParameters: Baidu wire contract', () => {
  test('uses lon,lat in 12-field chronological point_list, but lat,lon in origin; time is seconds', () => {
    const body = request({ points: [
      sample({ timestampMs: NOW - 1234 }),
      sample({ latitude: 31.230416, longitude: 121.473701, speedMps: 150, bearingDeg: 359.9, accuracyM: 2000 }),
    ] });
    const params = cruiseParameters(cruiseRequest(body, NOW));
    assert.equal(params.origin, '31.230416,121.473701');
    const points = params.point_list.split(';').map((point) => point.split(',').map(Number));
    assert.deepEqual(points, [
      [116.39747, 39.908823, 0, 0, 0, 12, 89, 5, 1, 2, 4, Math.floor((NOW - 1234) / 1000)],
      [121.473701, 31.230416, 0, 0, 0, 56, 359, 2000, 1, 2, 4, Math.floor(NOW / 1000)],
    ]);
    assert.ok(points.every((point) => point.length === 12));
    assert.equal(params.speed, 56);
    assert.equal(params.gps_direction, 359);
    assert.equal(params.ext_info, 0x14);
    assert.equal(params.ret_coordtype, 'gcj02');
    assert.ok(!('ak' in params));
  });
  for (const [coordType, wireType] of [['wgs84', 'wgs84'], ['gcj02', 'gcj02'], ['bd09', 'bd09ll']]) {
    test(`maps ${coordType} to ${wireType} without relabeling the supplied coordinates`, () => {
      const params = cruiseParameters(request({ coordType }));
      assert.equal(params.coord_type, wireType);
      assert.equal(params.origin, '39.908823,116.39747');
    });
  }
});

describe('normalizeCruise: unknown data stays unknown', () => {
  test('no route yields an invalid road and never fabricates a speed limit or interval', () => {
    const result = normalizeCruise({ status: 0, result: { routes: [] } }, request(), NOW);
    assert.equal(result.schemaVersion, 1);
    assert.equal(result.coordType, 'gcj02');
    assert.equal(result.road.isValid, false);
    assert.equal(result.road.speedLimit, null);
    assert.equal(result.road.speedLimitType, null);
    assert.equal(result.road.cameraAhead, false);
    assert.deepEqual(result.road.cameras, []);
    assert.deepEqual(result.road.lanes, []);
    assert.equal(result.road.interval.phase, 'NONE');
    assert.equal(result.road.timestampMs, NOW);
  });
  test('a route without cameras cannot invent continuous road limits, identifiers or confidence', () => {
    const { road } = normalizeCruise(fixture({ speed_limit: 120, road_name: 'unverified' }), request(), NOW);
    assert.equal(road.speedLimit, null);
    assert.equal(road.speedLimitType, null);
    assert.equal(road.roadId, null);
    assert.equal(road.pathId, null);
    assert.equal(road.roadName, null);
    assert.equal(road.confidence, 0);
    assert.equal(road.cameraAhead, false);
  });
  test('malformed result containers raise a typed upstream error', () => {
    for (const data of [{}, { result: null }, { result: {} }, { result: { routes: {} } }]) {
      assert.throws(() => normalizeCruise(data, request(), NOW), apiError(502, 'UPSTREAM_INVALID_RESPONSE'));
    }
  });
  test('a primitive or array route is not a valid road response', () => {
    for (const route of ['not-a-road', 1, []]) {
      assert.throws(() => normalizeCruise({ result: { routes: [route] } }, request(), NOW), apiError(502, 'UPSTREAM_INVALID_RESPONSE'));
    }
  });
  for (const [codes, type] of [ [[1, 40, 41, 58], 'SPEED'], [[26], 'MOBILE'], [[5, 9], 'INTERVAL'], [[2, 999, -1, null], 'OTHER'] ]) {
    test(`maps documented camera codes to ${type}, with no raw vendor enum leakage`, () => {
      const { road } = normalizeCruise(fixture({ camera_list: codes.flatMap((code) => [camera({ type: code }), camera({ type: String(code) })]) }), request(), NOW);
      assert.ok(road.cameras.length > 0);
      assert.ok(road.cameras.every((item) => item.type === type));
      assert.equal(road.cameraType, type);
      assert.equal(road.speedLimit, type === 'OTHER' ? null : 60);
      assert.equal(road.interval.phase, 'NONE');
    });
  }
  for (const speed_limit of [0, '0', -1, 301, 60.5, null, undefined, '', ' ', 'fast', NaN, Infinity, true]) {
    test(`speed limit ${String(speed_limit)} is unknown rather than unlimited`, () => {
      const { road } = normalizeCruise(fixture({ camera_list: [camera({ speed_limit })] }), request(), NOW);
      assert.equal(road.speedLimit, null);
      assert.equal(road.cameras[0].speedLimit, null);
    });
  }
  test('accepts integer numeric limits, excludes passed and non-enforcement cameras, and selects by distance', () => {
    const { road } = normalizeCruise(fixture({ camera_list: [
      camera({ distance_to_pos: -1, speed_limit: 20 }),
      camera({ type: 2, distance_to_pos: 1, speed_limit: 30 }),
      camera({ distance_to_pos: 500, speed_limit: 80 }),
      camera({ type: 26, distance_to_pos: '100', speed_limit: '60' }),
    ] }), request(), NOW);
    assert.equal(road.cameras.length, 3);
    assert.equal(road.speedLimit, 60);
    assert.equal(road.cameraType, 'MOBILE');
    assert.equal(road.distanceToCameraM, 100);
    assert.equal(road.cameraAhead, true);
  });
  test('discards invalid camera coordinates rather than coercing them to zero', () => {
    const badPositions = [null, {}, '', ',', ' , ', '116,', ',39', 'NaN,39', '116,Infinity', '181,39', '116,91', '116,39,0', '39,116'];
    const { road } = normalizeCruise(fixture({ camera_list: [null, false, ...badPositions.map((position) => camera({ position })), camera({ position: ' 116.4 , 39.91 ' })] }), request(), NOW);
    assert.equal(road.cameras.length, 1);
    assert.equal(road.cameras[0].longitude, 116.4);
    assert.equal(road.cameras[0].latitude, 39.91);
  });
  test('fallback distance converts current GPS into the response coordinate system', () => {
    const body = request({ coordType: 'wgs84' });
    const position = convert(body.points[0], 'wgs84', 'gcj02');
    const { road } = normalizeCruise(fixture({ camera_list: [camera({ position: `${position.longitude},${position.latitude}`, distance_to_pos: undefined })] }), body, NOW);
    assert.ok(road.distanceToCameraM < 0.01);
  });
  test('preserves string IDs exactly and rejects already-rounded numeric IDs', () => {
    const exact = '9223372036854775807';
    const { road } = normalizeCruise(fixture({ data_version: exact, camera_list: [
      camera({ linkid: exact }), camera({ linkid: Number.MAX_SAFE_INTEGER }),
      camera({ linkid: Number(exact) }), camera({ linkid: null }),
    ] }), request(), NOW);
    assert.equal(road.dataVersion, exact);
    assert.deepEqual(road.cameras.map((item) => item.linkId), [exact, String(Number.MAX_SAFE_INTEGER), null, null]);
    assert.equal(normalizeCruise(fixture({ data_version: Number(exact) }), request(), NOW).road.dataVersion, null);
  });
  test('reverses right-to-left upstream lanes into left-to-right UI order and normalizes directions', () => {
    const source = fixture({ lane_info: [{ lanes: [
      { direction: [5] }, { direction: [1, 4, 1] }, { direction: [6, 7, 8] }, { direction: [999] }, { direction: [] },
    ] }] });
    const before = structuredClone(source);
    const { road } = normalizeCruise(source, request(), NOW);
    assert.deepEqual(road.lanes.map((lane) => lane.directions), [ ['EMPTY'], ['EMPTY'], ['VARIABLE', 'HOV', 'TIDAL'], ['STRAIGHT', 'LEFT'], ['BUS'] ]);
    assert.deepEqual(source, before);
    assert.ok(road.lanes.every((lane) => lane.validityPeriod === null));
  });
  test('untrusted lane direction names cannot resolve Object.prototype members as enums', () => {
    const { road } = normalizeCruise(fixture({ lane_info: [{ lanes: [{ direction: ['__proto__', 'constructor', 'toString'] }] }] }), request(), NOW);
    assert.deepEqual(road.lanes[0].directions, ['EMPTY']);
  });
  test('bounds normalized camera and lane collection sizes', () => {
    const { road } = normalizeCruise(fixture({
      camera_list: Array.from({ length: 1001 }, () => camera()),
      lane_info: [{ lanes: Array.from({ length: 10 }, () => ({ direction: [1] })) }],
    }), request(), NOW);
    assert.ok(road.cameras.length <= 1000);
    assert.ok(road.lanes.length <= 9);
  });
  test('announces unavailable or permission-dependent capabilities honestly', () => {
    const result = normalizeCruise(fixture(), request(), NOW);
    assert.deepEqual(result.capabilities, capabilities);
    assert.equal(result.capabilities.provider, 'baidu');
    assert.equal(result.capabilities.cruise, 'http');
    assert.equal(result.capabilities.speedLimitSource, 'camera');
    assert.equal(result.capabilities.continuousSpeedLimit, false);
    assert.equal(result.capabilities.intervalTracking, false);
    assert.equal(result.capabilities.lanes, 'permission-dependent');
    assert.equal(result.capabilities.beyondVisualRange, 'awaiting-approval-and-official-protocol');
    assert.equal(result.capabilities.roadStream, 'sse-from-http');
    assert.equal(result.capabilities.navigation, 'route-planning-only');
  });
});

describe('coordinates: numerical and validation guarantees', () => {
  const beijing = { latitude: 39.908823, longitude: 116.39747 };
  const shanghai = { latitude: 31.230416, longitude: 121.473701 };
  test('matches an independent WGS84 to GCJ02 reference, rather than passing an identity roundtrip', () => {
    const point = convert(beijing, 'wgs84', 'gcj02');
    assert.ok(Math.abs(point.latitude - 39.91022649807321) < 1e-7);
    assert.ok(Math.abs(point.longitude - 116.4037135824225) < 1e-7);
  });
  for (const from of ['wgs84', 'gcj02', 'bd09']) {
    for (const to of ['wgs84', 'gcj02', 'bd09']) {
      test(`${from} -> ${to} -> ${from} stays within one metre`, () => {
        for (const point of [beijing, shanghai]) {
          const before = { ...point };
          const result = convert(convert(point, from, to), to, from);
          assert.ok(haversine(point, result) < 1, JSON.stringify({ from, to, point, result }));
          assert.deepEqual(point, before);
        }
      });
    }
  }
  test('does not apply GCJ offsets outside China', () => {
    for (const point of [{ latitude: 51.5074, longitude: -0.1278 }, { latitude: -33.8688, longitude: 151.2093 }, { latitude: 0, longitude: 0 }]) {
      assert.deepEqual(convert(point, 'wgs84', 'gcj02'), point);
      assert.deepEqual(convert(point, 'gcj02', 'wgs84'), point);
      assert.ok(haversine(point, convert(convert(point, 'wgs84', 'bd09'), 'bd09', 'wgs84')) < 1);
    }
  });
  test('labels conversions as local approximation and validates bounded batches', () => {
    const identity = convertCoordinates({ from: 'wgs84', to: 'wgs84', points: [beijing] });
    assert.deepEqual(identity, { coordType: 'wgs84', method: 'identity', points: [beijing] });
    assert.equal(convertCoordinates({ from: 'wgs84', to: 'bd09', points: Array(100).fill(beijing) }).method, 'local-approximation');
    for (const body of [null, {}, { from: 'unsupported', to: 'wgs84', points: [beijing] }, { points: [] }, { points: Array(101).fill(beijing) }, { points: [{ latitude: 91, longitude: 0 }] }]) {
      assert.throws(() => convertCoordinates(body), apiError(400, 'INVALID_REQUEST'));
    }
  });
  test('haversine uses metres and remains finite at antipodes and the date line', () => {
    assert.equal(haversine(beijing, beijing), 0);
    const origin = { latitude: 0, longitude: 0 };
    assert.ok(Math.abs(haversine(origin, { latitude: 0, longitude: 1 }) - 111_194.9266) < 0.1);
    assert.ok(Math.abs(haversine(origin, { latitude: 0, longitude: 180 }) - Math.PI * 6_371_000) < 0.1);
    assert.ok(haversine({ latitude: 0, longitude: 179.999 }, { latitude: 0, longitude: -179.999 }) < 223);
  });
});

describe('ResponseCache', () => {
  test('expires at the exact TTL boundary and starts TTL when loading completes', async () => {
    let time = NOW;
    const cache = new ResponseCache({ now: () => time });
    let loads = 0;
    const loader = () => { loads++; time += 50; return { loads }; };
    assert.deepEqual(await cache.load('a', 100, loader), { loads: 1 });
    time += 99;
    assert.deepEqual(await cache.load('a', 100, loader), { loads: 1 });
    time++;
    assert.deepEqual(await cache.load('a', 100, loader), { loads: 2 });
    assert.equal(loads, 2);
  });
  test('single-flights concurrent calls for the same key but not different keys', async () => {
    const cache = new ResponseCache();
    const gate = deferred();
    let loads = 0;
    const pending = Array.from({ length: 10 }, () => cache.load('shared', 1000, () => { loads++; return gate.promise; }));
    try {
      assert.equal(await cache.load('other', 1000, () => 'independent'), 'independent');
      assert.equal(loads, 1);
    } finally {
      gate.resolve('shared-result');
    }
    assert.deepEqual(await Promise.all(pending), Array(10).fill('shared-result'));
  });
  test('does not cache asynchronous failures or retain rejected pending loads', async () => {
    const cache = new ResponseCache();
    const gate = deferred();
    const failure = new Error('fake loader failure');
    let loads = 0;
    const loader = () => { loads++; return gate.promise; };
    const pending = [cache.load('key', 1000, loader), cache.load('key', 1000, loader)];
    const settled = Promise.allSettled(pending);
    gate.reject(failure);
    assert.ok((await settled).every((item) => item.status === 'rejected' && item.reason === failure));
    assert.equal(loads, 1);
    assert.equal(cache.get('key'), undefined);
    assert.equal(await cache.load('key', 1000, () => 'recovered'), 'recovered');
  });
  test('cleans pending entries after synchronous loader exceptions too', async () => {
    const cache = new ResponseCache();
    await assert.rejects(cache.load('key', 1000, () => { throw new Error('sync'); }), /sync/);
    assert.equal(await cache.load('key', 1000, () => 0), 0);
    assert.equal(await cache.load('key', 1000, () => assert.fail('zero should be cached')), 0);
  });
  test('bounds successful entries and removes expired or cleared values', async () => {
    let time = NOW;
    const cache = new ResponseCache({ maxEntries: 3, now: () => time });
    for (let i = 0; i < 100; i++) await cache.load(String(i), 100, () => i);
    const retained = Array.from({ length: 100 }, (_, i) => cache.get(String(i))).filter((value) => value !== undefined);
    assert.equal(retained.length, 3);
    assert.equal(cache.get('99'), 99);
    time += 100;
    cache.sweep();
    assert.equal(cache.get('99'), undefined);
    await cache.load('new', 100, () => 1);
    cache.clear();
    assert.equal(cache.get('new'), undefined);
  });
  test('bounds pending distinct keys without rejecting followers of an existing flight', async () => {
    const cache = new ResponseCache();
    const gate = deferred();
    const pending = Array.from({ length: 16 }, (_, i) => cache.load(String(i), 1000, () => gate.promise));
    const follower = cache.load('0', 1000, () => assert.fail('duplicate loader'));
    try {
      await assert.rejects(cache.load('overflow', 1000, () => assert.fail('overflow loader')), apiError(503, 'UPSTREAM_BUSY'));
    } finally {
      gate.resolve('done');
      await Promise.all([...pending, follower]);
    }
    assert.equal(await cache.load('overflow', 1000, () => 'now admitted'), 'now admitted');
  });
});

describe('MinuteQuota', () => {
  test('enforces the limit, reports remaining seconds, and resets only at a full minute', () => {
    let time = NOW;
    const quota = new MinuteQuota(2, () => time);
    quota.take();
    quota.take();
    assert.throws(() => quota.take(), (error) => { apiError(429, 'QUOTA_LIMIT')(error); assert.equal(error.retryAfter, 60); return true; });
    time += 59_999;
    assert.throws(() => quota.take(), (error) => { apiError(429, 'QUOTA_LIMIT')(error); assert.equal(error.retryAfter, 1); return true; });
    time++;
    quota.take();
    quota.take();
    assert.throws(() => quota.take(), apiError(429, 'QUOTA_LIMIT'));
  });
});

describe('BaiduClient: mocked transport only', () => {
  const ak = 'FAKE_AK_DO_NOT_LEAK';
  const secret = 'vendor-private-message';
  const safeFailure = async (fetchImpl, status, code) => {
    const client = new BaiduClient({ ak, fetchImpl });
    await assert.rejects(client.get('/api_cruise/v1/detection', {}), (error) => {
      apiError(status, code)(error);
      const exposed = `${String(error)} ${error.stack} ${JSON.stringify(error)}`;
      assert.ok(!exposed.includes(ak));
      assert.ok(!exposed.includes(secret));
      assert.ok(!exposed.includes('api.map.baidu.com'));
      return true;
    });
  };
  test('uses fixed HTTPS origin, allowlisted paths, server AK, JSON output, and refuses redirects', async () => {
    const paths = ['/api_cruise/v1/detection', '/api_cruise/v1/refresh', '/place/v2/suggestion', '/place/v2/search', '/directionlite/v1/driving', '/geocoding/v3/', '/reverse_geocoding/v3/'];
    let calls = 0;
    const client = new BaiduClient({ ak, fetchImpl: async (url, options) => {
      assert.equal(url.origin, 'https://api.map.baidu.com');
      assert.equal(url.pathname, paths[calls++]);
      assert.equal(url.username, '');
      assert.equal(url.password, '');
      assert.equal(url.searchParams.get('ak'), ak);
      assert.equal(url.searchParams.get('output'), 'json');
      assert.equal(url.searchParams.get('query'), 'a&ak=attacker /中文');
      assert.equal(url.searchParams.has('absent'), false);
      assert.equal(options.redirect, 'error');
      assert.equal(options.headers.Accept, 'application/json');
      assert.ok(options.signal instanceof AbortSignal);
      return Response.json({ status: 0, result: [] });
    } });
    for (const path of paths) assert.deepEqual(await client.get(path, { ak: 'attacker', output: 'xml', query: 'a&ak=attacker /中文', absent: null }), { status: 0, result: [] });
    assert.equal(calls, paths.length);
  });
  test('rejects arbitrary URLs, host-relative URLs and path traversal before transport', async () => {
    const client = new BaiduClient({ ak, fetchImpl: () => assert.fail('must not access the network') });
    for (const path of ['https://evil.example/', '//evil.example/', '/api_cruise/v1/../refresh', '/api_cruise/v1/detection?ak=x', '/unknown']) {
      await assert.rejects(client.get(path, {}));
    }
  });
  test('missing AK fails closed without a transport call', async () => {
    const client = new BaiduClient({ ak: '', fetchImpl: () => assert.fail('must not access the network') });
    await assert.rejects(client.get('/api_cruise/v1/detection', {}), apiError(503, 'PROVIDER_NOT_CONFIGURED'));
  });
  test('accepts only numeric or string zero provider status', async () => {
    for (const status of [0, '0']) {
      const data = { status, result: {} };
      const client = new BaiduClient({ ak, fetchImpl: async () => Response.json(data) });
      assert.deepEqual(await client.get('/api_cruise/v1/detection', {}), data);
    }
    for (const status of [1, '2', null, undefined, false, '00']) {
      await safeFailure(async () => Response.json({ status, message: `${secret} ${ak}` }), 502, 'UPSTREAM_REJECTED');
    }
  });
  test('rejects non-object JSON responses without exposing body content', async () => {
    for (const body of [null, [], 0, secret]) await safeFailure(async () => Response.json(body), 502, 'UPSTREAM_REJECTED');
  });
  test('sanitizes non-JSON and truncated JSON responses', async () => {
    for (const body of [`<html>${secret} ${ak}</html>`, `{"status":0,"message":"${secret} ${ak}`]) {
      await safeFailure(async () => new Response(body), 502);
    }
  });
  test('sanitizes upstream HTTP failures including redirects without reading their bodies', async () => {
    for (const status of [301, 302, 401, 429, 500]) {
      await safeFailure(async () => new Response(`${secret} ${ak}`, { status, headers: { Location: `https://evil.example/?ak=${ak}` } }), 502, 'UPSTREAM_HTTP_ERROR');
    }
  });
  test('does not expose URLs or credential text from transport exceptions', async () => {
    await safeFailure(async () => { throw new Error(`https://api.map.baidu.com/?ak=${ak} ${secret}`); }, 502, 'UPSTREAM_UNAVAILABLE');
  });
  test('rejects empty and oversized response bodies', async () => {
    await safeFailure(async () => new Response(null, { status: 204 }), 502, 'UPSTREAM_INVALID_RESPONSE');
    let cancelled = false;
    const body = new ReadableStream({
      start(controller) { controller.enqueue(new Uint8Array(8 * 1024 * 1024 + 1)); },
      cancel() { cancelled = true; },
    });
    await safeFailure(async () => new Response(body), 502, 'UPSTREAM_RESPONSE_TOO_LARGE');
    assert.equal(cancelled, true);
  });
  test('aborts stalled requests with a sanitized 504', { timeout: 2000 }, async () => {
    // AbortSignal.timeout is unref'ed; this bounded timer keeps the test process alive.
    const keepAlive = setTimeout(() => {}, 1000);
    let aborted = false;
    const client = new BaiduClient({ ak, timeoutMs: 20, fetchImpl: (_url, { signal }) => new Promise((_resolve, reject) => {
      const abort = () => { aborted = true; reject(new Error(`${ak} ${secret}`)); };
      if (signal.aborted) abort();
      else signal.addEventListener('abort', abort, { once: true });
    }) });
    try {
      await assert.rejects(client.get('/api_cruise/v1/detection', {}), (error) => {
        apiError(504, 'UPSTREAM_TIMEOUT')(error);
        assert.ok(!String(error).includes(ak));
        assert.ok(!String(error).includes(secret));
        return true;
      });
      assert.equal(aborted, true);
    } finally { clearTimeout(keepAlive); }
  });
});

describe('CruiseGateway: sequencing, caching and shared limits', () => {
  test('initial refresh detects, then newer samples refresh; explicit detect stays detection', async () => {
    const h = gatewayHarness();
    await h.gateway.request('refresh', request());
    h.advance(3000);
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    h.advance(3000);
    await h.gateway.request('detect', request({ points: [sample({ timestampMs: h.now() })] }));
    assert.deepEqual(h.calls.map((call) => call.path), ['/api_cruise/v1/detection', '/api_cruise/v1/refresh', '/api_cruise/v1/detection']);
    assert.equal(h.events.length, 3);
    assert.ok(h.events.every((event) => event.id === 'test-session' && event.result.road.isValid));
  });
  test('refresh failure invalidates road and forces detection on the next fresh sample', async () => {
    let count = 0;
    const h = gatewayHarness({ get: async () => {
      if (++count === 2) throw new ApiError(502, 'UPSTREAM_UNAVAILABLE', 'fake upstream failure');
      return fixture({ camera_list: [camera()] });
    } });
    await h.gateway.request('refresh', request());
    h.advance(3000);
    await assert.rejects(h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] })), apiError(502, 'UPSTREAM_UNAVAILABLE'));
    assert.equal(h.events.at(-1).result.road.isValid, false);
    assert.equal(h.events.at(-1).result.road.speedLimit, null);
    h.advance(3000);
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    assert.deepEqual(h.calls.map((call) => call.path), ['/api_cruise/v1/detection', '/api_cruise/v1/refresh', '/api_cruise/v1/detection']);
  });
  test('a response without a route does not establish a detected session', async () => {
    const h = gatewayHarness({ get: async () => ({ status: 0, result: { routes: [] } }) });
    await h.gateway.request('refresh', request());
    h.advance(3000);
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    assert.ok(h.calls.every((call) => call.path.endsWith('/detection')));
  });
  test('identical concurrent and cached requests use one upstream request and one quota unit', async () => {
    const gate = deferred();
    const h = gatewayHarness({ get: () => gate.promise });
    const pending = Array.from({ length: 5 }, () => h.gateway.request('detect', request()));
    gate.resolve(fixture({ camera_list: [camera()] }));
    const values = await Promise.all(pending);
    assert.equal(h.calls.length, 1);
    assert.ok(values.every((value) => value === values[0]));
    assert.deepEqual(await h.gateway.request('detect', request()), values[0]);
    assert.equal(h.calls.length, 1);
    assert.equal(h.quota.used, 1);
    assert.equal(h.events.length, 1);
  });
  test('a changed trajectory cannot reuse a cache hit or evade the three-second throttle', async () => {
    const h = gatewayHarness();
    await h.gateway.request('detect', request());
    h.advance(1);
    await assert.rejects(h.gateway.request('detect', request({ points: [sample({ longitude: 116.41, timestampMs: h.now() })] })), (error) => {
      apiError(429, 'CRUISE_THROTTLED')(error);
      assert.equal(error.retryAfter, 3);
      return true;
    });
    assert.equal(h.calls.length, 1);
    h.advance(2999);
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    assert.equal(h.calls.length, 2);
  });
  test('rotating session IDs cannot bypass the global throttle', async () => {
    const h = gatewayHarness();
    await h.gateway.request('detect', request());
    for (const sessionId of ['new-1', 'new-2', 'new-3']) {
      await assert.rejects(h.gateway.request('detect', request({ sessionId })), apiError(429, 'CRUISE_THROTTLED'));
    }
    assert.equal(h.calls.length, 1);
    assert.equal(h.quota.used, 1);
  });
  test('rotating session IDs cannot bypass the shared minute quota either', async () => {
    const h = gatewayHarness({ quotaLimit: 1 });
    await h.gateway.request('detect', request());
    h.advance(3000);
    await assert.rejects(h.gateway.request('detect', request({ sessionId: 'new-session', points: [sample({ timestampMs: h.now() })] })), apiError(429, 'QUOTA_LIMIT'));
    assert.equal(h.calls.length, 1);
  });
  test('rejects older or equally-timed changed locations after a newer sample', async () => {
    const h = gatewayHarness();
    await h.gateway.request('detect', request());
    h.advance(3000);
    for (const timestampMs of [NOW - 1, NOW]) {
      await assert.rejects(h.gateway.request('refresh', request({ points: [sample({ timestampMs, longitude: 116.42 })] })), apiError(409, 'OUT_OF_ORDER_LOCATION'));
    }
    assert.equal(h.calls.length, 1);
  });
  test('must reject a superseded sample even if its response remains cached after a slow load', async () => {
    let h;
    h = gatewayHarness({ get: async () => { if (h.calls.length === 1) h.advance(1000); return fixture(); } });
    const old = request();
    await h.gateway.request('detect', old); // Completes at t+1s; cached until t+4s.
    h.advance(2000); // Global throttle ends at t+3s, while the old response is cached.
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    await assert.rejects(h.gateway.request('detect', old), apiError(409, 'OUT_OF_ORDER_LOCATION'));
    assert.equal(h.calls.length, 2);
  });
  test('validates freshness before cache lookup and does not spend quota on invalid samples', async () => {
    const h = gatewayHarness();
    await assert.rejects(h.gateway.request('detect', request({ points: [sample({ timestampMs: NOW - 15_001 })] })), apiError(400, 'INVALID_REQUEST'));
    assert.equal(h.calls.length, 0);
    assert.equal(h.quota.used, 0);
    await h.gateway.request('detect', request());
    h.advance(15_001);
    await assert.rejects(h.gateway.request('detect', request()), apiError(400, 'INVALID_REQUEST'));
    assert.equal(h.calls.length, 1);
  });
  test('expired sessions restart with detection rather than trusting old detection state', async () => {
    const h = gatewayHarness();
    await h.gateway.request('refresh', request());
    h.advance(600_000);
    await h.gateway.request('refresh', request({ points: [sample({ timestampMs: h.now() })] }));
    assert.ok(h.calls.every((call) => call.path.endsWith('/detection')));
  });
});

describe('RoadStreams: resource and freshness guarantees', () => {
  function response() {
    const value = new EventEmitter();
    Object.assign(value, { destroyed: false, writableLength: 0, chunks: [] });
    value.writeHead = (status, headers) => { value.status = status; value.headers = headers; };
    value.write = (chunk) => { value.chunks.push(chunk); return true; };
    value.destroy = () => { value.destroyed = true; value.emit('close'); };
    value.end = () => value.destroy();
    return value;
  }
  test('heartbeat invalidates data at 15 seconds without requiring another POST', (t) => {
    let time = NOW;
    const streams = new RoadStreams(() => time);
    t.after(() => streams.close());
    const peer = response();
    streams.connect(peer, 'a');
    streams.publish('a', normalizeCruise(fixture({ camera_list: [camera()] }), request(), NOW));
    peer.chunks.length = 0;
    time += 14_999;
    streams.heartbeat();
    assert.equal(peer.chunks.join(''), ': heartbeat\n\n');
    time++;
    streams.heartbeat();
    const output = peer.chunks.join('');
    assert.match(output, /event: road/);
    assert.match(output, /"isValid":false/);
    assert.match(output, /"speedLimit":null/);
    assert.match(output, /"connection":"OFFLINE"/);
  });
  test('isolates sessions, bounds clients, drops slow consumers and releases closed peers', (t) => {
    const streams = new RoadStreams(() => NOW);
    t.after(() => streams.close());
    const peers = Array.from({ length: 8 }, () => response());
    peers.forEach((peer, i) => streams.connect(peer, String(i)));
    assert.throws(() => streams.connect(response(), 'overflow'), apiError(503, 'STREAM_LIMIT'));
    peers.forEach((peer) => { peer.chunks.length = 0; });
    streams.publish('0', normalizeCruise(fixture(), request(), NOW));
    assert.match(peers[0].chunks.join(''), /event: road/);
    assert.ok(peers.slice(1).every((peer) => peer.chunks.length === 0));
    peers[0].writableLength = 65_537;
    streams.publish('0', normalizeCruise(fixture(), request(), NOW));
    assert.equal(peers[0].destroyed, true);
    assert.equal(streams.clients.size, 7);
    peers[1].destroy();
    assert.equal(streams.clients.size, 6);
    streams.connect(response(), 'replacement');
    streams.close();
    assert.equal(streams.clients.size, 0);
    assert.ok(peers.every((peer) => peer.destroyed));
  });
});
