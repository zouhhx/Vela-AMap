import { ApiError } from './errors.js';

const PATHS = new Set([
  '/api_cruise/v1/detection', '/api_cruise/v1/refresh', '/place/v2/suggestion',
  '/place/v2/search', '/directionlite/v1/driving', '/geocoding/v3/', '/reverse_geocoding/v3/',
]);

export class BaiduClient {
  constructor({ ak, fetchImpl = fetch, timeoutMs = 8000 }) {
    this.ak = ak;
    this.fetchImpl = fetchImpl;
    this.timeoutMs = timeoutMs;
  }

  async get(path, params) {
    if (!this.ak) throw new ApiError(503, 'PROVIDER_NOT_CONFIGURED', 'Configure the server-side map credential');
    if (!PATHS.has(path)) throw new Error('Unsupported upstream path');
    const url = new URL(path, 'https://api.map.baidu.com');
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== null) url.searchParams.set(key, String(value));
    }
    url.searchParams.set('ak', this.ak);
    url.searchParams.set('output', 'json');
    const signal = AbortSignal.timeout(this.timeoutMs);
    try {
      const response = await this.fetchImpl(url, { signal, redirect: 'error', headers: { Accept: 'application/json' } });
      if (!response.ok) {
        await response.body?.cancel();
        throw new ApiError(502, 'UPSTREAM_HTTP_ERROR', 'Map provider HTTP request failed');
      }
      const reader = response.body?.getReader();
      if (!reader) throw new ApiError(502, 'UPSTREAM_INVALID_RESPONSE', 'Map provider returned an empty response');
      const chunks = [];
      let size = 0;
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        size += value.byteLength;
        if (size > 8 * 1024 * 1024) {
          await reader.cancel();
          throw new ApiError(502, 'UPSTREAM_RESPONSE_TOO_LARGE', 'Map provider response exceeded the size limit');
        }
        chunks.push(value);
      }
      const data = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      if (!data || typeof data !== 'object' || Array.isArray(data) || ![0, '0'].includes(data.status)) {
        throw new ApiError(502, 'UPSTREAM_REJECTED', 'Map provider rejected the request; check server credential, permissions and quota');
      }
      return data;
    } catch (error) {
      if (error instanceof ApiError) throw error;
      if (signal.aborted) throw new ApiError(504, 'UPSTREAM_TIMEOUT', 'Map provider request timed out');
      throw new ApiError(502, 'UPSTREAM_UNAVAILABLE', 'Map provider response could not be read');
    }
  }
}
