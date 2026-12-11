import { ApiError } from './errors.js';
import { capabilities, emptyRoad } from './cruise.js';

export class RoadStreams {
  constructor(now = Date.now) {
    this.now = now;
    this.clients = new Set();
    this.sequence = 0;
    this.timer = setInterval(() => this.heartbeat(), 5000);
    this.timer.unref();
  }

  send(client, event, data) {
    if (client.response.destroyed || client.response.writableLength > 64 * 1024) {
      client.response.destroy();
      this.clients.delete(client);
      return;
    }
    client.response.write(`id: ${++this.sequence}\nevent: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
  }

  connect(response, sessionId) {
    if (this.clients.size >= 8) throw new ApiError(503, 'STREAM_LIMIT', 'Gateway stream limit reached', 30);
    response.writeHead(200, {
      'Content-Type': 'text/event-stream; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Accel-Buffering': 'no',
    });
    const client = { response, sessionId, lastRoadAt: 0 };
    this.clients.add(client);
    response.on('close', () => this.clients.delete(client));
    response.on('error', () => this.clients.delete(client));
    this.send(client, 'status', { connection: 'CONNECTING', capabilities });
  }

  publish(sessionId, envelope) {
    for (const client of this.clients) {
      if (client.sessionId !== sessionId) continue;
      client.lastRoadAt = envelope.road.isValid ? envelope.road.timestampMs : 0;
      this.send(client, 'road', envelope);
      this.send(client, 'status', { connection: envelope.road.isValid ? 'ONLINE' : 'OFFLINE' });
    }
  }

  heartbeat() {
    for (const client of this.clients) {
      if (client.lastRoadAt && this.now() - client.lastRoadAt >= 15_000) {
        client.lastRoadAt = 0;
        this.send(client, 'road', { schemaVersion: 1, coordType: 'gcj02', road: emptyRoad(this.now()), capabilities });
        this.send(client, 'status', { connection: 'OFFLINE' });
      }
      if (client.response.writableLength > 64 * 1024) client.response.destroy();
      else client.response.write(': heartbeat\n\n');
    }
  }

  close() {
    clearInterval(this.timer);
    for (const client of this.clients) client.response.end();
    this.clients.clear();
  }
}
