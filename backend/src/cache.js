import { ApiError } from './errors.js';

export class ResponseCache {
  constructor({ maxEntries = 256, now = Date.now } = {}) {
    this.entries = new Map();
    this.pending = new Map();
    this.maxEntries = maxEntries;
    this.now = now;
  }

  get(key) {
    const entry = this.entries.get(key);
    if (!entry) return undefined;
    if (entry.until <= this.now()) {
      this.entries.delete(key);
      return undefined;
    }
    return entry.value;
  }

  async load(key, ttlMs, load) {
    const cached = this.get(key);
    if (cached !== undefined) return cached;
    if (this.pending.has(key)) return this.pending.get(key);
    if (this.pending.size >= 16) throw new ApiError(503, 'UPSTREAM_BUSY', 'Too many map requests are in progress', 1);
    const promise = Promise.resolve().then(load).then((value) => {
      this.entries.delete(key);
      this.entries.set(key, { value, until: this.now() + ttlMs });
      while (this.entries.size > this.maxEntries) this.entries.delete(this.entries.keys().next().value);
      return value;
    }).finally(() => this.pending.delete(key));
    this.pending.set(key, promise);
    return promise;
  }

  sweep() {
    for (const [key, entry] of this.entries) if (entry.until <= this.now()) this.entries.delete(key);
  }

  clear() {
    this.entries.clear();
  }
}

export class MinuteQuota {
  constructor(limit = 90, now = Date.now) {
    this.limit = limit;
    this.now = now;
    this.start = now();
    this.used = 0;
  }

  take() {
    const now = this.now();
    if (now - this.start >= 60_000) {
      this.start = now;
      this.used = 0;
    }
    if (this.used >= this.limit) throw new ApiError(429, 'QUOTA_LIMIT', 'Gateway upstream request quota exceeded', Math.max(1, Math.ceil((this.start + 60_000 - now) / 1000)));
    this.used++;
  }
}
