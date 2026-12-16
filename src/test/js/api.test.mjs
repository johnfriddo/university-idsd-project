// Tests of the client side of the communication (api.js), with Node's runner and no dependency:
//   node --test 'src/test/js/*.test.mjs'
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { RequestSender, SolarApi } from '../../main/resources/static/js/api.js';

/** The storage of a browser tab, in memory. */
function memoryStorage() {
    const values = new Map();
    return {
        getItem: key => values.get(key) ?? null,
        setItem: (key, value) => values.set(key, String(value)),
        removeItem: key => values.delete(key),
    };
}

/** A fake fetch that records the calls and plays the given outcomes in order. */
function fakeFetch(...outcomes) {
    const calls = [];
    const fetchFn = async (url, init) => {
        calls.push({ url, init });
        const outcome = outcomes[Math.min(calls.length, outcomes.length) - 1];
        if (outcome instanceof Error) {
            throw outcome;
        }
        return outcome;
    };
    return { fetchFn, calls };
}

function answer(status, body) {
    return {
        ok: status >= 200 && status < 300,
        status,
        json: async () => (typeof body === 'string' ? JSON.parse(body) : body),
        text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
    };
}

/** A token as the server makes it (the signature is not checked by the client). */
function token(payload) {
    const part = object => Buffer.from(JSON.stringify(object)).toString('base64url');
    return `${part({ alg: 'HS256', typ: 'JWT' })}.${part(payload)}.signature`;
}

const NOW = 1_800_000_000_000;
const ANALYST = token({ sub: 'analyst', role: 'ANALYST', exp: NOW / 1000 + 3600 });

function api(fetchFn, storage = memoryStorage(), options = {}) {
    let ids = 0;
    return new SolarApi({ fetchFn, storage, retryDelayMs: 0, now: () => NOW, newRequestId: () => `id-${++ids}`,
        ...options });
}

// ---------------------------------------------------------------- session (Client Session State)

test('the login sends the credentials with HTTP Basic and keeps the token as the session', async () => {
    const { fetchFn, calls } = fakeFetch(answer(200, ANALYST));
    const client = api(fetchFn);

    const session = await client.login('analyst', 'analyst-pass');

    assert.equal(calls[0].url, '/api/auth/login');
    assert.equal(calls[0].init.headers.Authorization, `Basic ${btoa('analyst:analyst-pass')}`);
    assert.deepEqual(session, { username: 'analyst', role: 'ANALYST', expiresAt: NOW + 3_600_000 });
    assert.ok(client.can('USER'));
    assert.ok(client.can('ANALYST'));
    assert.ok(!client.can('ADMIN'));
});

test('an expired or corrupt token is not a session', () => {
    const storage = memoryStorage();
    storage.setItem('solar.token', token({ sub: 'user', role: 'USER', exp: NOW / 1000 - 1 }));
    assert.equal(api(null, storage).session(), null);
    storage.setItem('solar.token', 'not a token');
    assert.equal(api(null, storage).session(), null);
    assert.equal(storage.getItem('solar.token'), null);
});

// ---------------------------------------------------------------- Remote Proxy

test('every call carries the token and returns the parsed answer', async () => {
    const storage = memoryStorage();
    storage.setItem('solar.token', ANALYST);
    const { fetchFn, calls } = fakeFetch(answer(200, { totalWh: 50453 }));

    const report = await api(fetchFn, storage).getReport('2017-06');

    assert.deepEqual(report, { totalWh: 50453 });
    assert.equal(calls[0].url, '/api/reports/2017-06');
    assert.equal(calls[0].init.headers.Authorization, `Bearer ${ANALYST}`);
});

test('an error answer becomes an exception with the status and the detail of the server', async () => {
    const { fetchFn } = fakeFetch(answer(403, { status: 403, detail: 'Role ANALYST required' }));

    await assert.rejects(api(fetchFn).getWeather('all'), { status: 403, message: 'Role ANALYST required' });
});

test('a rejected token ends the session', async () => {
    const storage = memoryStorage();
    storage.setItem('solar.token', ANALYST);
    let notified = false;
    const { fetchFn } = fakeFetch(answer(401, { detail: 'Token expired' }));

    await assert.rejects(api(fetchFn, storage, { onUnauthorized: () => { notified = true; } }).getPeriods(),
        { status: 401 });
    assert.ok(notified);
    assert.equal(storage.getItem('solar.token'), null);
});

test('when the network fails a write is sent again with the same Idempotency-Key', async () => {
    const { fetchFn, calls } = fakeFetch(new TypeError('network down'), new TypeError('network down'),
        answer(200, { id: 7, revision: 1 }));

    const result = await api(fetchFn).correctReading(7, { energyWh: 1000 });

    assert.deepEqual(result, { id: 7, revision: 1 });
    assert.equal(calls.length, 3);
    assert.deepEqual(calls.map(call => call.init.headers['Idempotency-Key']), ['id-1', 'id-1', 'id-1']);
    assert.ok(calls.every(call => call.init.body === '{"energyWh":1000}'));
});

test('after the last retry the network failure is reported with status 0', async () => {
    const { fetchFn, calls } = fakeFetch(new TypeError('network down'));

    await assert.rejects(api(fetchFn).getPeriods(), { status: 0 });
    assert.equal(calls.length, 3);
});

// ---------------------------------------------------------------- Request Batch

/** A fake proxy: records each batch and answers with the given function. */
function batchServer(respond) {
    const batches = [];
    return { batches, sendBatch: async requests => { batches.push(requests); return respond(requests); } };
}

test('the requests are collected and sent with one call, each answer goes to its requester', async () => {
    const server = batchServer(requests => requests.map(request =>
        ({ requestId: request.requestId, status: 200, result: { [request.type]: 1 }, error: null })).reverse());
    const sender = new RequestSender(server);

    const days = sender.addRequest('BEST_DAYS', { period: '2019', limit: 5, missing: undefined });
    const month = sender.addRequest('BEST_MONTH', { period: 'all' });
    assert.equal(server.batches.length, 0, 'nothing leaves before flush');
    await sender.flush();

    assert.deepEqual(server.batches, [[
        { requestId: 'r1', type: 'BEST_DAYS', params: { period: '2019', limit: '5' } },
        { requestId: 'r2', type: 'BEST_MONTH', params: { period: 'all' } },
    ]]);
    assert.deepEqual(await days, { BEST_DAYS: 1 });
    assert.deepEqual(await month, { BEST_MONTH: 1 });
});

test('a failed request stays in its own answer, a failed batch rejects every request', async () => {
    const sender = new RequestSender(batchServer(([good, bad]) => [
        { requestId: good.requestId, status: 200, result: { '3': 3798.5 }, error: null },
        { requestId: bad.requestId, status: 403, result: null, error: 'Role ANALYST required' },
    ]));
    const good = sender.addRequest('BEST_MONTH', { period: 'all' });
    const bad = sender.addRequest('BEST_WEATHER', { period: 'all' });
    await sender.flush();
    assert.deepEqual(await good, { '3': 3798.5 });
    await assert.rejects(bad, { status: 403, message: 'Role ANALYST required' });

    const broken = new RequestSender({ sendBatch: async () => { throw Object.assign(new Error('down'), { status: 0 }); } });
    const lost = broken.addRequest('BEST_MONTH', { period: 'all' });
    await broken.flush();
    await assert.rejects(lost, { status: 0 });
});

test('a full batch leaves by itself', async () => {
    const server = batchServer(requests => requests.map(request =>
        ({ requestId: request.requestId, status: 200, result: {}, error: null })));
    const sender = new RequestSender(server, 2);

    const answers = [sender.addRequest('BEST_MONTH'), sender.addRequest('BEST_MONTH')];
    await Promise.all(answers);

    assert.equal(server.batches.length, 1);
    assert.equal(server.batches[0].length, 2);
});
