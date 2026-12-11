import { after, before, describe, mock, test } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { once } from 'node:events';
import { BaiduClient } from '../src/baidu.js';
import { ApiError } from '../src/errors.js';
import { createGateway, loadConfig } from '../src/server.js';

const TOKEN = '32char-test-token'.repeat(2);
const NOW = 1_800_000_000_987;
const FAKE_AK = 'FAKE_SERVER_AK_NEVER_EXPOSE';
const VENDOR_MESSAGE = 'private-provider-diagnostic';
const point = (changes = {}) => ({
  latitude: 39.908823, longitude: 116.39747,
  speedMps: 12.9, bearingDeg: 89.9, accuracyM: 5.8, timestampMs: NOW, ...changes,
});
const cruiseBody = (sessionId = 'http-session', changes = {}) => ({ sessionId, coordType: 'wgs84', points: [point()], ...changes });
const fixture = (limit = 60) => ({
  status: 0,
  result: { routes: [{ data_version: '9223372036854775807', camera_list: [
    { type: 1, position: '116.4,39.91', speed_limit: limit, distance_to_pos: 100, linkid: '9223372036854775807' },
  ] }] },
});

// Local requests use node:http. Any accidental use of the real upstream fetch fails.
let networkGuard;
before(() => {
  networkGuard = mock.method(globalThis, 'fetch', () => assert.fail('A test attempted a real upstream request'));
});
after(() => {
  try { assert.equal(networkGuard.mock.callCount(), 0, 'No test may call real upstream fetch'); }
  finally { networkGuard.mock.restore(); }
});

async function startGateway(t, options = {}) {
  const calls = [];
  const gateway = createGateway({
    token: TOKEN, now: () => NOW,
    client: { get: async (path, params) => { calls.push({ path, params }); return fixture(); } },
    ...options,
  });
  let closing;
  const close = () => closing ??= gateway.close();
  t.after(close);
  gateway.server.listen(0, '127.0.0.1');
  await once(gateway.server, 'listening');
  return { ...gateway, close, calls, port: gateway.server.address().port };
}

function send(gateway, path, { method = 'GET', body, rawBody, headers = {}, authorized = true, chunked = false } = {}) {
  const payload = rawBody ?? (body === undefined ? undefined : JSON.stringify(body));
  const requestHeaders = {
    ...(authorized ? { Authorization: `Bearer ${TOKEN}` } : {}),
    ...(payload === undefined ? {} : { 'Content-Type': 'application/json' }),
    ...(payload === undefined || chunked ? {} : { 'Content-Length': Buffer.byteLength(payload) }),
    ...(chunked ? { 'Transfer-Encoding': 'chunked' } : {}),
    ...headers,
  };
  return new Promise((resolve, reject) => {
    const req = http.request({ hostname: '127.0.0.1', port: gateway.port, path, method, headers: requestHeaders, agent: false }, (res) => {
      const chunks = [];
      res.on('data', (chunk) => chunks.push(chunk));
      res.on('error', reject);
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json;
        try { json = JSON.parse(text); } catch { /* Assertions below require valid JSON where applicable. */ }
        resolve({ status: res.statusCode, headers: res.headers, text, json });
      });
    });
    req.on('error', reject);
    req.setTimeout(3000, () => req.destroy(new Error(`Local HTTP request timed out: ${method} ${path}`)));
    if (payload !== undefined) {
      if (chunked) {
        const bytes = Buffer.from(payload);
        for (let offset = 0; offset < bytes.length; offset += 8192) req.write(bytes.subarray(offset, offset + 8192));
      } else req.write(payload);
    }
    req.end();
  });
}

function assertError(response, status, code) {
  assert.equal(response.status, status, response.text);
  assert.match(response.headers['content-type'], /^application\/json/);
  assert.equal(response.headers['cache-control'], 'no-store');
  assert.equal(response.headers['x-content-type-options'], 'nosniff');
  assert.equal(response.json?.error?.code, code, response.text);
  assert.equal(typeof response.json.error.message, 'string');
  assert.ok(!response.text.includes(TOKEN));
  assert.ok(!response.text.includes(FAKE_AK));
  assert.ok(!response.text.includes(VENDOR_MESSAGE));
  assert.ok(!response.text.includes('"stack"'));
  assert.ok(!response.text.includes('api.map.baidu.com'));
}

async function openStream(t, gateway, sessionId) {
  const stream = await new Promise((resolve, reject) => {
    const req = http.get({
      hostname: '127.0.0.1', port: gateway.port,
      path: `/stream/road?sessionId=${encodeURIComponent(sessionId)}`,
      headers: { Authorization: `Bearer ${TOKEN}`, Accept: 'text/event-stream' }, agent: false,
    });
    req.on('error', reject);
    req.setTimeout(3000, () => req.destroy(new Error('Local SSE handshake timed out')));
    req.once('response', (res) => {
      req.setTimeout(0);
      const events = [];
      const waiters = new Set();
      let buffer = '';
      let closed = false;
      const failWaiters = (error) => {
        for (const waiter of waiters) { clearTimeout(waiter.timer); waiter.reject(error); }
        waiters.clear();
      };
      res.setEncoding('utf8');
      res.on('data', (chunk) => {
        buffer += chunk;
        let boundary;
        while ((boundary = buffer.indexOf('\n\n')) !== -1) {
          const frame = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          if (frame.startsWith(':')) continue;
          const fields = Object.fromEntries(frame.split('\n').map((line) => {
            const colon = line.indexOf(':');
            return [line.slice(0, colon), line.slice(colon + 1).trimStart()];
          }));
          let data;
          try { data = JSON.parse(fields.data); }
          catch (error) { failWaiters(error); return; }
          const event = { id: Number(fields.id), event: fields.event, data };
          events.push(event);
          for (const waiter of waiters) {
            if (waiter.predicate(event)) {
              clearTimeout(waiter.timer);
              waiters.delete(waiter);
              waiter.resolve(event);
            }
          }
        }
      });
      res.on('error', failWaiters);
      res.on('close', () => { closed = true; failWaiters(new Error('SSE closed before the expected event')); });
      const close = () => {
        failWaiters(new Error('SSE client closed'));
        if (closed) return Promise.resolve();
        return new Promise((done) => { res.once('close', done); res.destroy(); req.destroy(); });
      };
      resolve({
        response: res, events, close,
        waitFor(predicate) {
          const existing = events.find(predicate);
          if (existing) return Promise.resolve(existing);
          if (closed) return Promise.reject(new Error('SSE is already closed'));
          return new Promise((resolveEvent, rejectEvent) => {
            const waiter = { predicate, resolve: resolveEvent, reject: rejectEvent };
            waiter.timer = setTimeout(() => { waiters.delete(waiter); rejectEvent(new Error('Expected SSE event was not received')); }, 2000);
            waiters.add(waiter);
          });
        },
      });
    });
  });
  t.after(() => stream.close());
  assert.equal(stream.response.statusCode, 200);
  assert.match(stream.response.headers['content-type'], /^text\/event-stream/);
  assert.equal(stream.response.headers['cache-control'], 'no-store');
  return stream;
}

describe('HTTP authentication and input boundary', { timeout: 10_000 }, () => {
  test('health is public but exposes no provider credentials or capability claims', async (t) => {
    const gateway = await startGateway(t);
    const response = await send(gateway, '/health', { authorized: false });
    assert.equal(response.status, 200);
    assert.deepEqual(response.json, { status: 'ok' });
    assert.equal(response.headers['cache-control'], 'no-store');
    assert.equal(response.headers['x-content-type-options'], 'nosniff');
    assert.equal(gateway.calls.length, 0);
  });
  test('every protected endpoint authenticates before body parsing or upstream work', async (t) => {
    const gateway = await startGateway(t);
    for (const [method, path] of [
      ['GET', '/capabilities'], ['GET', '/stream/road?sessionId=a'],
      ['GET', '/poi/tips?kw=test'], ['GET', '/poi/search?kw=test&region=test'],
      ['POST', '/cruise/detect'], ['POST', '/cruise/refresh'], ['POST', '/route/driving'],
      ['POST', '/geocode'], ['POST', '/coord/convert'], ['GET', '/not-found'],
    ]) {
      const response = await send(gateway, path, { method, authorized: false, ...(method === 'POST' ? { rawBody: '{' } : {}) });
      assertError(response, 401, 'UNAUTHORIZED');
      assert.equal(response.headers['www-authenticate'], 'Bearer');
    }
    assert.equal(gateway.calls.length, 0);
  });
  test('rejects incorrect schemes, wrong tokens and tokens passed in the query string', async (t) => {
    const gateway = await startGateway(t);
    for (const authorization of ['', `Basic ${TOKEN}`, 'Bearer wrong', `Bearer ${TOKEN}extra`]) {
      assertError(await send(gateway, '/capabilities', { headers: { Authorization: authorization } }), 401, 'UNAUTHORIZED');
    }
    assertError(await send(gateway, `/capabilities?token=${TOKEN}`, { authorized: false }), 401, 'UNAUTHORIZED');
    assertError(await send(gateway, `/stream/road?sessionId=a&token=${TOKEN}`, { authorized: false }), 401, 'UNAUTHORIZED');
    assert.equal(gateway.calls.length, 0);
  });
  test('capabilities explicitly distinguish HTTP/SSE fallback from unapproved BVR', async (t) => {
    const gateway = await startGateway(t);
    const response = await send(gateway, '/capabilities');
    assert.equal(response.status, 200);
    assert.equal(response.json.schemaVersion, 1);
    assert.equal(response.json.capabilities.continuousSpeedLimit, false);
    assert.equal(response.json.capabilities.intervalTracking, false);
    assert.equal(response.json.capabilities.beyondVisualRange, 'awaiting-approval-and-official-protocol');
    assert.equal(response.json.capabilities.roadStream, 'sse-from-http');
    assert.equal(gateway.calls.length, 0);
  });
  test('malformed and empty JSON return 400 without touching the provider', async (t) => {
    const gateway = await startGateway(t);
    for (const rawBody of ['', '{', '{"points":]', '{"a":1} trailing']) {
      assertError(await send(gateway, '/cruise/detect', { method: 'POST', rawBody }), 400, 'INVALID_JSON');
    }
    for (const body of [null, [], {}, 'text', { ...cruiseBody(), points: [point({ timestampMs: NOW - 15_001 })] }]) {
      assertError(await send(gateway, '/cruise/detect', { method: 'POST', body }), 400, 'INVALID_REQUEST');
    }
    assert.equal(gateway.calls.length, 0);
  });
  test('wrong media types and compressed bodies receive 415', async (t) => {
    const gateway = await startGateway(t);
    for (const headers of [
      { 'Content-Type': 'text/plain' }, { 'Content-Type': 'application/x-www-form-urlencoded' },
      { 'Content-Type': '' }, { 'Content-Encoding': 'gzip' }, { 'Content-Encoding': 'br' },
    ]) {
      const response = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody(), headers });
      assertError(response, 415, headers['Content-Encoding'] ? 'UNSUPPORTED_ENCODING' : 'JSON_REQUIRED');
    }
    assert.equal(gateway.calls.length, 0);
  });
  test('accepts JSON content-type charset parameters and identity encoding', async (t) => {
    const gateway = await startGateway(t);
    const response = await send(gateway, '/cruise/detect', {
      method: 'POST', body: cruiseBody(), headers: { 'Content-Type': 'Application/JSON; charset=utf-8', 'Content-Encoding': 'identity' },
    });
    assert.equal(response.status, 200, response.text);
    assert.equal(gateway.calls.length, 1);
  });
  test('limits a declared request body to 64 KiB in bytes, not characters', async (t) => {
    const gateway = await startGateway(t);
    const rawBody = JSON.stringify({ padding: '界'.repeat(22_000) });
    assert.ok(rawBody.length < 65_536);
    assert.ok(Buffer.byteLength(rawBody) > 65_536);
    assertError(await send(gateway, '/cruise/detect', { method: 'POST', rawBody }), 413, 'BODY_TOO_LARGE');
    assert.equal(gateway.calls.length, 0);
  });
  test('enforces 64 KiB while reading chunked bodies without Content-Length', async (t) => {
    const gateway = await startGateway(t);
    assertError(await send(gateway, '/cruise/detect', {
      method: 'POST', rawBody: JSON.stringify({ padding: 'x'.repeat(70_000) }), chunked: true,
    }), 413, 'BODY_TOO_LARGE');
    assert.equal(gateway.calls.length, 0);
  });
  test('accepts exactly 64 KiB of valid JSON and rejects the next byte', async (t) => {
    const gateway = await startGateway(t);
    const body = { ...cruiseBody(), padding: '' };
    body.padding = 'x'.repeat(65_536 - Buffer.byteLength(JSON.stringify(body)));
    const rawBody = JSON.stringify(body);
    assert.equal(Buffer.byteLength(rawBody), 65_536);
    const response = await send(gateway, '/cruise/detect', { method: 'POST', rawBody });
    assert.equal(response.status, 200, response.text);
    assertError(await send(gateway, '/cruise/detect', { method: 'POST', rawBody: `${rawBody} ` }), 413, 'BODY_TOO_LARGE');
    assert.equal(gateway.calls.length, 1);
  });
  test('rejects duplicate query parameters and invalid stream session identifiers', async (t) => {
    const gateway = await startGateway(t);
    for (const path of ['/poi/tips?kw=a&kw=b', '/stream/road?sessionId=a&sessionId=b', '/capabilities?x=1&x=2']) {
      assertError(await send(gateway, path), 400, 'DUPLICATE_PARAMETER');
    }
    for (const path of ['/stream/road', '/stream/road?sessionId=', '/stream/road?sessionId=..%2Fsecret', `/stream/road?sessionId=${'a'.repeat(65)}`]) {
      assertError(await send(gateway, path), 400, 'INVALID_REQUEST');
    }
    assert.equal(gateway.calls.length, 0);
  });
  test('rejects overlong URLs without echoing request contents', async (t) => {
    const gateway = await startGateway(t);
    assertError(await send(gateway, `/poi/tips?kw=${'x'.repeat(4100)}`), 414, 'URI_TOO_LONG');
    assert.equal(gateway.calls.length, 0);
  });
  test('unknown paths and wrong methods do not proxy or perform upstream work', async (t) => {
    const gateway = await startGateway(t);
    for (const [method, path] of [
      ['GET', '/unknown'], ['GET', '/cruise/detect'], ['POST', '/capabilities'],
      ['POST', '/health'], ['DELETE', '/geocode'], ['GET', '/api_cruise/v1/detection'],
      ['GET', '/proxy?url=https://evil.example/'],
    ]) {
      assertError(await send(gateway, path, { method, ...(method === 'POST' ? { body: {} } : {}) }), 404, 'NOT_FOUND');
    }
    assert.equal(gateway.calls.length, 0);
  });
});

describe('HTTP routing, normalization and failure safety', { timeout: 10_000 }, () => {
  test('detect and refresh use injected client only, with no raw vendor message or credential leakage', async (t) => {
    let time = NOW;
    const calls = [];
    const gateway = await startGateway(t, { now: () => time, client: { get: async (path, params) => {
      calls.push({ path, params });
      return { ...fixture(), message: `${FAKE_AK} ${VENDOR_MESSAGE}`, ak: FAKE_AK };
    } } });
    const detected = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() });
    assert.equal(detected.status, 200, detected.text);
    assert.equal(detected.json.schemaVersion, 1);
    assert.equal(detected.json.coordType, 'gcj02');
    assert.equal(detected.json.road.speedLimit, 60);
    assert.equal(detected.json.road.cameras[0].linkId, '9223372036854775807');
    assert.ok(!detected.text.includes(FAKE_AK));
    assert.ok(!detected.text.includes(VENDOR_MESSAGE));
    time += 3000;
    const refreshed = await send(gateway, '/cruise/refresh', { method: 'POST', body: cruiseBody('http-session', { points: [point({ timestampMs: time })] }) });
    assert.equal(refreshed.status, 200, refreshed.text);
    assert.deepEqual(calls.map((call) => call.path), ['/api_cruise/v1/detection', '/api_cruise/v1/refresh']);
    assert.equal(calls[0].params.origin, '39.908823,116.39747');
    assert.equal(calls[0].params.point_list.split(',').length, 12);
  });
  test('identical HTTP retries are cached, but a new session is globally throttled with Retry-After', async (t) => {
    const gateway = await startGateway(t);
    const first = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() });
    const second = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() });
    assert.equal(first.status, 200);
    assert.equal(second.status, 200);
    assert.deepEqual(second.json, first.json);
    const rejected = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody('rotated-session') });
    assertError(rejected, 429, 'CRUISE_THROTTLED');
    assert.equal(rejected.headers['retry-after'], '3');
    assert.equal(gateway.calls.length, 1);
  });
  test('generic internal exceptions are sanitized rather than serialized', async (t) => {
    const gateway = await startGateway(t, { client: { get: async () => {
      throw new Error(`https://api.map.baidu.com/?ak=${FAKE_AK} ${TOKEN} ${VENDOR_MESSAGE}`);
    } } });
    const response = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() });
    assertError(response, 500, 'INTERNAL_ERROR');
  });
  test('provider rejection through BaiduClient remains sanitized at the HTTP boundary', async (t) => {
    let calls = 0;
    const client = new BaiduClient({ ak: FAKE_AK, fetchImpl: async () => {
      calls++;
      return Response.json({ status: 101, message: `${VENDOR_MESSAGE} ${FAKE_AK}`, ak: FAKE_AK });
    } });
    const gateway = await startGateway(t, { client });
    assertError(await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() }), 502, 'UPSTREAM_REJECTED');
    assert.equal(calls, 1);
  });
  test('missing configured AK fails closed without any real transport call', async (t) => {
    const gateway = await startGateway(t, { client: undefined, ak: '' });
    assertError(await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody() }), 503, 'PROVIDER_NOT_CONFIGURED');
  });
  test('coordinate conversion is local and never consumes an upstream call', async (t) => {
    const gateway = await startGateway(t);
    const response = await send(gateway, '/coord/convert', { method: 'POST', body: {
      from: 'wgs84', to: 'gcj02', points: [{ latitude: 51.5074, longitude: -0.1278 }],
    } });
    assert.equal(response.status, 200, response.text);
    assert.deepEqual(response.json, { coordType: 'gcj02', method: 'local-approximation', points: [{ latitude: 51.5074, longitude: -0.1278 }] });
    assert.equal(gateway.calls.length, 0);
  });
  test('POI, route and geocode routes dispatch only to the fixed intended paths', async (t) => {
    const calls = [];
    const location = { lat: 39.9, lng: 116.4 };
    const place = { uid: 'poi-1', name: 'Test POI', location };
    const gateway = await startGateway(t, { client: { get: async (path, params) => {
      calls.push({ path, params });
      if (path === '/place/v2/suggestion') return { status: 0, result: [place] };
      if (path === '/place/v2/search') return { status: 0, total: 1, results: [place] };
      if (path === '/geocoding/v3/') return { status: 0, result: { location, confidence: 80, precise: 1, level: 'road' } };
      if (path === '/reverse_geocoding/v3/') return { status: 0, result: { location, formatted_address: 'Test address', addressComponent: { city: 'Test city' } } };
      if (path === '/directionlite/v1/driving') return { status: 0, result: { routes: [{
        distance: 100, duration: 10, origin: location, destination: { lat: 39.91, lng: 116.41 },
        steps: [{ instruction: '<b>Go straight</b>', path: '116.4,39.9;116.41,39.91', distance: 100, duration: 10 }],
      }] } };
      assert.fail(`Unexpected upstream path: ${path}`);
    } } });
    const tips = await send(gateway, '/poi/tips?kw=test&region=Beijing');
    assert.equal(tips.status, 200, tips.text);
    assert.equal(tips.json.items[0].id, 'poi-1');
    const search = await send(gateway, '/poi/search?kw=test&region=Beijing&page=0&pageSize=10');
    assert.equal(search.status, 200, search.text);
    assert.deepEqual(search.json.items[0].location, { latitude: 39.9, longitude: 116.4 });
    const route = await send(gateway, '/route/driving', { method: 'POST', body: {
      origin: { latitude: 39.9, longitude: 116.4 }, destination: { latitude: 39.91, longitude: 116.41 }, coordType: 'gcj02',
    } });
    assert.equal(route.status, 200, route.text);
    assert.equal(route.json.routes[0].navigationReady, true);
    assert.equal(route.json.routes[0].beyondVisualRangeReady, false);
    assert.equal(route.json.routes[0].steps[0].instruction, 'Go straight');
    assert.equal(route.json.routes[0].steps[0].speedLimit, null);
    assert.equal(route.json.capabilities.continuousSpeedLimit, false);
    const forward = await send(gateway, '/geocode', { method: 'POST', body: { mode: 'forward', address: 'Test address' } });
    assert.equal(forward.status, 200, forward.text);
    assert.deepEqual(forward.json.location, { latitude: 39.9, longitude: 116.4 });
    const reverse = await send(gateway, '/geocode', { method: 'POST', body: { mode: 'reverse', location: { latitude: 39.9, longitude: 116.4 }, coordType: 'bd09' } });
    assert.equal(reverse.status, 200, reverse.text);
    assert.equal(reverse.json.address, 'Test address');
    assert.deepEqual(calls.map((call) => call.path), ['/place/v2/suggestion', '/place/v2/search', '/directionlite/v1/driving', '/geocoding/v3/', '/reverse_geocoding/v3/']);
    assert.equal(calls[2].params.origin, '39.9,116.4');
    assert.equal(calls[2].params.destination, '39.91,116.41');
    assert.equal(calls[4].params.location, '39.9,116.4');
    assert.equal(calls[4].params.coordtype, 'bd09ll');
  });
  test('invalid map inputs never reach the provider', async (t) => {
    const gateway = await startGateway(t);
    for (const path of ['/poi/tips', '/poi/search?kw=a', '/poi/search?kw=a&region=b&page=-1', '/poi/search?kw=a&region=b&pageSize=21']) {
      assertError(await send(gateway, path), 400, 'INVALID_REQUEST');
    }
    for (const [path, body] of [['/route/driving', {}], ['/geocode', { mode: 'unknown' }], ['/geocode', { mode: 'reverse', location: { latitude: 91, longitude: 1 } }], ['/coord/convert', { from: 'bad', to: 'gcj02', points: [] }]]) {
      assertError(await send(gateway, path, { method: 'POST', body }), 400, 'INVALID_REQUEST');
    }
    assert.equal(gateway.calls.length, 0);
  });
});

describe('SSE handshake, publication and cleanup', { timeout: 10_000 }, () => {
  test('handshake is honest; POST sends road and ONLINE events only to its own session', async (t) => {
    let calls = 0;
    const gateway = await startGateway(t, { minIntervalMs: 0, client: { get: async () => fixture(++calls === 1 ? 60 : 80) } });
    const a = await openStream(t, gateway, 'session-a');
    const b = await openStream(t, gateway, 'session-b');
    for (const peer of [a, b]) {
      const handshake = await peer.waitFor((event) => event.event === 'status');
      assert.equal(handshake.data.connection, 'CONNECTING');
      assert.equal(handshake.data.capabilities.beyondVisualRange, 'awaiting-approval-and-official-protocol');
      assert.equal(handshake.data.capabilities.continuousSpeedLimit, false);
      assert.equal(peer.events.filter((event) => event.event === 'road').length, 0);
    }
    assert.equal(calls, 0, 'Opening SSE must not start upstream polling');
    const postA = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody('session-a') });
    assert.equal(postA.status, 200, postA.text);
    const roadA = await a.waitFor((event) => event.event === 'road');
    assert.deepEqual(roadA.data, postA.json);
    await a.waitFor((event) => event.event === 'status' && event.data.connection === 'ONLINE');
    const postB = await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody('session-b') });
    assert.equal(postB.status, 200, postB.text);
    await b.waitFor((event) => event.event === 'road' && event.data.road.speedLimit === 80);
    await b.waitFor((event) => event.event === 'status' && event.data.connection === 'ONLINE');
    assert.deepEqual(a.events.filter((event) => event.event === 'road').map((event) => event.data.road.speedLimit), [60]);
    assert.deepEqual(b.events.filter((event) => event.event === 'road').map((event) => event.data.road.speedLimit), [80]);
    for (const peer of [a, b]) {
      assert.ok(peer.events.every((event, index, events) => Number.isSafeInteger(event.id) && event.id > 0 && (!index || event.id > events[index - 1].id)));
    }
    assert.equal(calls, 2);
  });
  test('upstream failures publish unknown road plus OFFLINE, never secrets or a stale speed limit', async (t) => {
    let time = NOW;
    let calls = 0;
    const gateway = await startGateway(t, { now: () => time, client: { get: async () => {
      if (++calls > 1) throw new ApiError(502, 'UPSTREAM_UNAVAILABLE', 'Map provider unavailable');
      return fixture();
    } } });
    const peer = await openStream(t, gateway, 'failing-session');
    await peer.waitFor((event) => event.event === 'status');
    assert.equal((await send(gateway, '/cruise/detect', { method: 'POST', body: cruiseBody('failing-session') })).status, 200);
    await peer.waitFor((event) => event.event === 'road' && event.data.road.isValid);
    time += 3000;
    assertError(await send(gateway, '/cruise/refresh', { method: 'POST', body: cruiseBody('failing-session', { points: [point({ timestampMs: time })] }) }), 502, 'UPSTREAM_UNAVAILABLE');
    const unknown = await peer.waitFor((event) => event.event === 'road' && !event.data.road.isValid);
    assert.equal(unknown.data.road.speedLimit, null);
    assert.deepEqual(unknown.data.road.cameras, []);
    await peer.waitFor((event) => event.event === 'status' && event.data.connection === 'OFFLINE');
    assert.ok(!JSON.stringify(peer.events).includes(FAKE_AK));
  });
  test('disconnect releases the eight-client limit, and gateway close terminates open SSE connections', async (t) => {
    const gateway = await startGateway(t);
    const serverConnection = once(gateway.server, 'connection');
    const first = await openStream(t, gateway, 'stream-0');
    const [serverSocket] = await serverConnection;
    await first.waitFor((event) => event.event === 'status');
    const peers = [first];
    for (let i = 1; i < 8; i++) {
      const peer = await openStream(t, gateway, `stream-${i}`);
      await peer.waitFor((event) => event.event === 'status');
      peers.push(peer);
    }
    const full = await send(gateway, '/stream/road?sessionId=overflow');
    assertError(full, 503, 'STREAM_LIMIT');
    assert.equal(full.headers['retry-after'], '30');
    const disconnected = once(serverSocket, 'close');
    await first.close();
    await disconnected;
    const replacement = await openStream(t, gateway, 'replacement');
    await replacement.waitFor((event) => event.event === 'status');
    assert.equal(gateway.calls.length, 0);
    const remaining = [...peers.slice(1), replacement];
    const closed = remaining.map((peer) => new Promise((resolve) => peer.response.once('close', resolve)));
    await gateway.close();
    await Promise.all(closed);
    assert.ok(remaining.every((peer) => peer.response.destroyed));
  });
});

describe('configuration uses explicit test values, never .env', () => {
  test('requires a private token and bounded numeric configuration', () => {
    for (const token of [undefined, '', 'x'.repeat(31), 'x'.repeat(257), `${'x'.repeat(32)} `, `${'x'.repeat(32)}\n`]) {
      assert.throws(() => loadConfig({ GATEWAY_TOKEN: token }));
    }
    for (const [name, values] of Object.entries({ PORT: ['0', '65536', 'NaN'], UPSTREAM_REQUESTS_PER_MINUTE: ['0', '1001', '1.5'], UPSTREAM_TIMEOUT_MS: ['99', '30001', 'bad'] })) {
      for (const value of values) assert.throws(() => loadConfig({ GATEWAY_TOKEN: TOKEN, [name]: value }));
    }
    const config = loadConfig({ GATEWAY_TOKEN: TOKEN });
    assert.equal(config.host, '127.0.0.1');
    assert.equal(config.ak, '');
    assert.equal(config.token, TOKEN);
  });
});
