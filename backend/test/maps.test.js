import test from 'node:test';
import assert from 'node:assert/strict';
import { MapGateway } from '../src/maps.js';
import { ResponseCache, MinuteQuota } from '../src/cache.js';

function setup(response) {
  const calls = [];
  const maps = new MapGateway({
    client: { get: async (path, params) => { calls.push({ path, params }); return response; } },
    cache: new ResponseCache(), quota: new MinuteQuota(),
  });
  return { maps, calls };
}

const point = { latitude: 39.9, longitude: 116.3 };

test('suggestions are normalized with unknown location allowed and cached', async () => {
  const { maps, calls } = setup({ result: [{ uid: 'poi1', name: 'Station', city: 'Beijing', location: { lat: 39.9, lng: 116.3 } }, { name: 'City' }] });
  const result = await maps.tips({ kw: 'station', region: 'Beijing' });
  assert.equal(result.coordType, 'gcj02');
  assert.deepEqual(result.items[0].location, point);
  assert.equal(result.items[1].location, null);
  assert.equal(result.items[1].id, null);
  await maps.tips({ kw: 'station', region: 'Beijing' });
  assert.equal(calls.length, 1);
  assert.equal(calls[0].path, '/place/v2/suggestion');
  assert.equal(calls[0].params.ret_coordtype, 'gcj02');
});

test('POI paging and region are validated before upstream calls', async () => {
  const { maps, calls } = setup({ total: 1, results: [{ name: 'Museum', uid: 'm1', address: 'Road 1' }] });
  const result = await maps.search({ kw: 'museum', region: 'Beijing', page: '2', pageSize: '10' });
  assert.equal(result.page, 2);
  assert.equal(calls[0].params.page_num, 2);
  assert.equal(calls[0].params.page_size, 10);
  assert.equal(calls[0].params.city_limit, 'true');
  for (const query of [{ kw: 'x' }, { kw: 'x', region: 'y', page: '-1' }, { kw: 'x', region: 'y', pageSize: '21' }, { kw: 'x', region: 'y', page: '1.5' }]) {
    await assert.rejects(() => maps.search(query), { status: 400 });
  }
  assert.equal(calls.length, 1);
});

test('driving normalizes geometry, units and instructions without inventing speed limits', async () => {
  const { maps, calls } = setup({ result: { routes: [{ distance: 1200, duration: 180, origin: { lat: 39.9, lng: 116.3 }, destination: { lat: 39.91, lng: 116.31 }, steps: [
    { distance: 600, duration: 90, instruction: 'Turn <b>left</b>', path: '116.3,39.9;116.305,39.905', direction: 1, turn: 3 },
    { distance: 600, duration: 90, instruction: 'Arrive', path: '116.305,39.905;116.31,39.91' },
  ] }] } });
  const result = await maps.driving({ origin: point, destination: { latitude: 39.91, longitude: 116.31 }, coordType: 'wgs84', waypoints: [point] });
  assert.equal(calls[0].params.origin, '39.9,116.3');
  assert.equal(calls[0].params.waypoints, '39.9,116.3');
  assert.equal(calls[0].params.coord_type, 'wgs84');
  const route = result.routes[0];
  assert.equal(route.geometry.length, 3);
  assert.equal(route.steps[0].instruction, 'Turn left');
  assert.equal(route.steps[0].speedLimit, null);
  assert.equal(route.navigationReady, true);
  assert.equal(route.beyondVisualRangeReady, false);
  assert.equal(route.distanceM, 1200);
  assert.equal(route.durationS, 180);
  assert.match(route.routeId, /^[a-f0-9]{24}$/);
});

test('route geometry absent or malformed never reports navigation ready', async () => {
  const { maps } = setup({ result: { routes: [{ steps: [] }] } });
  assert.equal((await maps.driving({ origin: point, destination: point })).routes[0].navigationReady, false);
  const broken = setup({ result: { routes: [{ steps: [{ path: '116.3,bad' }] }] } });
  await assert.rejects(() => broken.maps.driving({ origin: point, destination: point }), { status: 502 });
});

test('route inputs are bounded and malformed provider responses rejected', async () => {
  const { maps, calls } = setup({});
  await assert.rejects(() => maps.driving({ origin: point, destination: point, waypoints: Array(6).fill(point) }), { status: 400 });
  await assert.rejects(() => maps.driving({ origin: { latitude: 100, longitude: 0 }, destination: point }), { status: 400 });
  assert.equal(calls.length, 0);
  await assert.rejects(() => maps.driving({ origin: point, destination: point }), { status: 502 });
});

test('forward and reverse geocoding return a provider-neutral payload', async () => {
  const forward = setup({ result: { location: { lat: 39.9, lng: 116.3 }, confidence: 80, precise: 1, level: 'building' } });
  const result = await forward.maps.geocode({ mode: 'forward', address: 'Museum', city: 'Beijing' });
  assert.deepEqual(result.location, point);
  assert.equal(result.precise, true);
  assert.equal(forward.calls[0].path, '/geocoding/v3/');
  const reverse = setup({ result: { location: { lat: 39.9, lng: 116.3 }, formatted_address: 'Road 1', addressComponent: { country: 'China', street_number: '1', adcode: '110000' } } });
  const address = await reverse.maps.geocode({ mode: 'reverse', location: point, coordType: 'bd09' });
  assert.equal(address.address, 'Road 1');
  assert.equal(address.components.streetNumber, '1');
  assert.equal(reverse.calls[0].params.coordtype, 'bd09ll');
  assert.equal(reverse.calls[0].params.location, '39.9,116.3');
});

test('geocode requires explicit mode, input and valid upstream location', async () => {
  const { maps, calls } = setup({ result: {} });
  await assert.rejects(() => maps.geocode({ mode: 'other' }), { status: 400 });
  await assert.rejects(() => maps.geocode({ mode: 'forward', address: '' }), { status: 400 });
  assert.equal(calls.length, 0);
  await assert.rejects(() => maps.geocode({ mode: 'forward', address: 'No result' }), { status: 502 });
});
