import http from 'node:http';
import { createHash, timingSafeEqual } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { ApiError } from './errors.js';
import { BaiduClient } from './baidu.js';
import { MinuteQuota, ResponseCache } from './cache.js';
import { CruiseGateway, capabilities } from './cruise.js';
import { convertCoordinates } from './coordinates.js';
import { MapGateway } from './maps.js';
import { RoadStreams } from './stream.js';
import { synthesizeSpeech } from './tts.js';
import { sessionId } from './validation.js';

function readConfigInteger(value, fallback, min, max, name) {
  const parsed = value === undefined || value === '' ? fallback : Number(value);
  if (!Number.isInteger(parsed) || parsed < min || parsed > max) throw new Error(`${name} must be between ${min} and ${max}`);
  return parsed;
}

export function loadConfig(env = process.env) {
  if (!env.GATEWAY_TOKEN || env.GATEWAY_TOKEN.length < 32 || env.GATEWAY_TOKEN.length > 256 || /\s/.test(env.GATEWAY_TOKEN)) {
    throw new Error('GATEWAY_TOKEN must be a private token of 32-256 non-whitespace characters');
  }
  return {
    token: env.GATEWAY_TOKEN,
    ak: env.BAIDU_AK || '',
    host: env.HOST || '127.0.0.1',
    port: readConfigInteger(env.PORT, 8787, 1, 65535, 'PORT'),
    quotaPerMinute: readConfigInteger(env.UPSTREAM_REQUESTS_PER_MINUTE, 90, 1, 1000, 'UPSTREAM_REQUESTS_PER_MINUTE'),
    timeoutMs: readConfigInteger(env.UPSTREAM_TIMEOUT_MS, 8000, 100, 30000, 'UPSTREAM_TIMEOUT_MS'),
    mimoKey: env.MIMO_API_KEY || '',
  };
}

async function readJson(request) {
  if (request.headers['content-encoding'] && request.headers['content-encoding'] !== 'identity') throw new ApiError(415, 'UNSUPPORTED_ENCODING', 'Compressed request bodies are not supported');
  if (request.headers['content-type']?.split(';')[0].trim().toLowerCase() !== 'application/json') throw new ApiError(415, 'JSON_REQUIRED', 'Content-Type must be application/json');
  if (Number(request.headers['content-length']) > 65_536) throw new ApiError(413, 'BODY_TOO_LARGE', 'Request body exceeds 64 KiB');
  const chunks = [];
  let size = 0;
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > 65_536) throw new ApiError(413, 'BODY_TOO_LARGE', 'Request body exceeds 64 KiB');
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    throw new ApiError(400, 'INVALID_JSON', 'Request body is not valid JSON');
  }
}

function json(response, status, body, extraHeaders = {}) {
  if (response.destroyed) return;
  const data = JSON.stringify(body);
  response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Content-Length': Buffer.byteLength(data), ...extraHeaders });
  response.end(data);
}

export function createGateway({ token, ak = '', client, now = Date.now, quotaPerMinute = 90, timeoutMs = 8000, minIntervalMs = 3000, mimoKey = '' }) {
  if (!token || token.length < 32) throw new Error('A private gateway token of at least 32 characters is required');
  const expected = createHash('sha256').update(`Bearer ${token}`).digest();
  const upstream = client ?? new BaiduClient({ ak, timeoutMs });
  const cache = new ResponseCache({ now });
  const quota = new MinuteQuota(quotaPerMinute, now);
  const streams = new RoadStreams(now);
  const cruise = new CruiseGateway({ client: upstream, cache, quota, now, minIntervalMs, onRoad: (id, data) => streams.publish(id, data) });
  const maps = new MapGateway({ client: upstream, cache, quota });
  const sweep = setInterval(() => { cache.sweep(); cruise.sweep(); }, 30_000);
  sweep.unref();
  const server = http.createServer({ maxHeaderSize: 16_384 }, async (request, response) => {
    response.setHeader('Cache-Control', 'no-store');
    response.setHeader('X-Content-Type-Options', 'nosniff');
    try {
      if (request.url.length > 4096) throw new ApiError(414, 'URI_TOO_LONG', 'Request URL is too long');
      const url = new URL(request.url, 'http://localhost');
      if (request.method === 'GET' && url.pathname === '/health') {
        json(response, 200, { status: 'ok' });
        return;
      }
      const auth = typeof request.headers.authorization === 'string' ? request.headers.authorization : '';
      if (!timingSafeEqual(expected, createHash('sha256').update(auth).digest())) throw new ApiError(401, 'UNAUTHORIZED', 'A valid gateway bearer token is required');
      for (const key of url.searchParams.keys()) if (url.searchParams.getAll(key).length !== 1) throw new ApiError(400, 'DUPLICATE_PARAMETER', 'Query parameters must not be duplicated');
      let result;
      if (request.method === 'GET' && url.pathname === '/capabilities') {
        result = { schemaVersion: 1, capabilities };
      } else if (request.method === 'GET' && url.pathname === '/stream/road') {
        streams.connect(response, sessionId(url.searchParams.get('sessionId')));
        return;
      } else if (request.method === 'POST' && ['/cruise/detect', '/cruise/refresh'].includes(url.pathname)) {
        result = await cruise.request(url.pathname.endsWith('detect') ? 'detect' : 'refresh', await readJson(request));
      } else if (request.method === 'GET' && url.pathname === '/poi/tips') {
        result = await maps.tips(Object.fromEntries(url.searchParams));
      } else if (request.method === 'GET' && url.pathname === '/poi/search') {
        result = await maps.search(Object.fromEntries(url.searchParams));
      } else if (request.method === 'POST' && url.pathname === '/route/driving') {
        result = await maps.driving(await readJson(request));
      } else if (request.method === 'POST' && url.pathname === '/geocode') {
        result = await maps.geocode(await readJson(request));
      } else if (request.method === 'POST' && url.pathname === '/coord/convert') {
        result = convertCoordinates(await readJson(request));
      } else if (request.method === 'POST' && url.pathname === '/tts') {
        const { text } = await readJson(request);
        const wav = await synthesizeSpeech(text, { apiKey: mimoKey, timeoutMs });
        response.writeHead(200, { 'Content-Type': 'audio/wav', 'Content-Length': wav.length });
        response.end(wav);
        return;
      } else {
        throw new ApiError(404, 'NOT_FOUND', 'Endpoint not found');
      }
      json(response, 200, result);
    } catch (error) {
      if (response.headersSent) { response.destroy(); return; }
      const safe = error instanceof ApiError ? error : new ApiError(500, 'INTERNAL_ERROR', 'The gateway could not complete the request');
      const headers = {};
      if (safe.retryAfter) headers['Retry-After'] = String(safe.retryAfter);
      if (safe.status === 401) headers['WWW-Authenticate'] = 'Bearer';
      if ([400, 401, 413, 415].includes(safe.status)) headers.Connection = 'close';
      json(response, safe.status, { error: { code: safe.code, message: safe.message } }, headers);
      request.resume();
    }
  });
  server.requestTimeout = 15_000;
  server.headersTimeout = 10_000;
  server.keepAliveTimeout = 5000;
  server.maxRequestsPerSocket = 100;
  server.on('close', () => { clearInterval(sweep); streams.close(); cache.clear(); });
  return {
    server,
    close: () => new Promise((resolve, reject) => {
      streams.close();
      server.close((error) => error ? reject(error) : resolve());
      server.closeAllConnections();
    }),
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const config = loadConfig();
    const gateway = createGateway(config);
    gateway.server.on('error', () => { console.error('Gateway could not listen; check HOST and PORT'); process.exitCode = 1; });
    gateway.server.listen(config.port, config.host, () => console.log(`Velora gateway listening on ${config.host}:${config.port}`));
    for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => { void gateway.close(); });
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
