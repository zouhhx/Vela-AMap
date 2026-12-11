import test from 'node:test';
import assert from 'node:assert/strict';
import { CruiseGateway } from '../src/cruise.js';
import { MinuteQuota, ResponseCache } from '../src/cache.js';

const initial = 1_800_000_000_000;
const request = (timestampMs) => ({ sessionId: 'one-car', points: [{ latitude: 39.9, longitude: 116.3, speedMps: 10, bearingDeg: 0, accuracyM: 5, timestampMs }] });
const data = (version) => ({ status: 0, result: { routes: [{ data_version: version }] } });
const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
};

for (const firstFails of [false, true]) {
  test(`an older in-flight ${firstFails ? 'failure' : 'success'} cannot overwrite a newer road`, async () => {
    let time = initial;
    const now = () => time;
    const first = deferred();
    const started = deferred();
    const emitted = [];
    let calls = 0;
    const gateway = new CruiseGateway({
      now, cache: new ResponseCache({ now }), quota: new MinuteQuota(90, now),
      onRoad: (_, road) => emitted.push(road),
      client: { get: async () => { if (++calls === 1) { started.resolve(); return first.promise; } return data('new'); } },
    });
    const older = gateway.request('detect', request(time));
    const rejected = assert.rejects(older);
    await started.promise;
    time += 4000;
    const newer = await gateway.request('refresh', request(time));
    assert.equal(newer.road.dataVersion, 'new');
    if (firstFails) first.reject(new Error('old request failed'));
    else first.resolve(data('old'));
    await rejected;
    assert.equal(emitted.length, 1);
    assert.equal(emitted[0].road.dataVersion, 'new');
  });
}

test('a location that expires while upstream is running does not get a new lifetime', async () => {
  let time = initial;
  const now = () => time;
  const gateway = new CruiseGateway({
    now, cache: new ResponseCache({ now }), quota: new MinuteQuota(90, now),
    client: { get: async () => { time += 8000; return data('late'); } },
  });
  const observedAt = time - 14_000;
  const result = await gateway.request('detect', request(observedAt));
  assert.equal(result.road.isValid, false);
  assert.equal(result.road.timestampMs, observedAt);
  assert.equal(result.road.speedLimit, null);
  assert.deepEqual(result.road.cameras, []);
});
