const base = new URL(process.env.GATEWAY_URL || 'http://127.0.0.1:8787');
const token = process.env.GATEWAY_TOKEN;
if (!token) throw new Error('Set GATEWAY_TOKEN or configure backend/.env');
if (base.protocol !== 'https:' && !['127.0.0.1', 'localhost', '[::1]'].includes(base.hostname)) throw new Error('Use HTTPS except for a loopback test server');
if (base.username || base.password || base.search || base.hash) throw new Error('GATEWAY_URL must not contain credentials, query or fragment');

async function call(path, body) {
  const response = await fetch(new URL(path, base), {
    method: body ? 'POST' : 'GET',
    headers: { Authorization: `Bearer ${token}`, ...(body ? { 'Content-Type': 'application/json' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(12_000), redirect: 'error',
  });
  const data = await response.json();
  if (!response.ok) throw new Error(`${path}: HTTP ${response.status} (${data.error?.code ?? 'UNKNOWN'})`);
  return data;
}

try {
  const health = await call('/health');
  const capabilities = await call('/capabilities');
  const tips = await call('/poi/tips?kw=' + encodeURIComponent('南京南站') + '&region=' + encodeURIComponent('南京'));
  const pois = await call('/poi/search?kw=' + encodeURIComponent('南京博物院') + '&region=' + encodeURIComponent('南京'));
  const origin = tips.items.find((item) => item.location)?.location;
  const destination = pois.items.find((item) => item.location)?.location;
  if (!origin || !destination) throw new Error('POI response did not include routable coordinates');
  const route = await call('/route/driving', { origin, destination, coordType: 'gcj02' });
  if (!route.routes.some((item) => item.navigationReady)) throw new Error('No route geometry was returned');
  const geocode = await call('/geocode', { mode: 'forward', address: '南京南站', city: '南京' });
  const reverse = await call('/geocode', { mode: 'reverse', location: origin, coordType: 'gcj02' });
  const converted = await call('/coord/convert', { from: 'gcj02', to: 'wgs84', points: [origin] });
  const cruise = await call('/cruise/detect', {
    sessionId: crypto.randomUUID(), coordType: 'gcj02',
    points: [{ ...origin, speedMps: 10, bearingDeg: 90, accuracyM: 5, timestampMs: Date.now() }],
  });
  console.log(JSON.stringify({
    health: health.status, capabilities: capabilities.capabilities,
    tips: tips.items.length, pois: pois.items.length, routes: route.routes.length,
    routeSteps: route.routes[0].steps.length,
    geocode: !!geocode.location, reverseGeocode: !!reverse.address, converted: converted.points.length,
    cruiseValid: cruise.road.isValid, cameras: cruise.road.cameras.length,
    lanes: cruise.road.lanes.length,
    note: 'Synthetic public-place coordinates: connectivity test, not an on-road acceptance test',
  }, null, 2));
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
