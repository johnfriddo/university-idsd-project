/**
 * The client side of the communication with the server: two classes, no framework.
 *
 * - SolarApi is the Remote Proxy (slides L2_Proxy, L4_RemoteProxy): the page calls its methods as if the server were
 *   local, and the proxy turns each call into an HTTP request, adds the token, retries when the network fails and
 *   turns the error answers into exceptions. It also keeps the session: the token (Client Session State, slide L6)
 *   is stored in the browser tab and carries the user's name and role.
 * - RequestSender is the client side of the Request Batch (slide L11): requests are collected with addRequest() and
 *   sent together with flush(); each requester receives its own answer.
 */

const TOKEN_KEY = 'solar.token';
const ROLE_ORDER = ['USER', 'ANALYST', 'ADMIN'];

/** An error answered by the server (status 400–503) or a failed network call (status 0). */
export function apiError(status, message) {
    const error = new Error(message);
    error.name = 'ApiError';
    error.status = status;
    return error;
}

export class SolarApi {
    /**
     * @param {object} [options]
     * @param {Function} [options.fetchFn]        the fetch function (replaced in the tests)
     * @param {Storage}  [options.storage]        where the token is kept: the storage of this browser tab
     * @param {Function} [options.newRequestId]   creates the Idempotency-Key of a write
     * @param {Function} [options.onUnauthorized] called when the server rejects the token (e.g. expired)
     * @param {number}   [options.retries]        new attempts when the network fails
     * @param {number}   [options.retryDelayMs]   wait before the first new attempt, doubled each time
     * @param {Function} [options.now]            the clock, in milliseconds
     */
    constructor({
        baseUrl = '', fetchFn = (...args) => fetch(...args), storage = globalThis.sessionStorage,
        newRequestId = () => crypto.randomUUID(), onUnauthorized = () => {}, retries = 2, retryDelayMs = 500,
        now = () => Date.now(),
    } = {}) {
        Object.assign(this, { baseUrl, fetchFn, storage, newRequestId, onUnauthorized, retries, retryDelayMs, now });
    }

    // ------------------------------------------------------------ session

    /** Logs in with HTTP Basic and keeps the token received. */
    async login(username, password) {
        const credentials = btoa(String.fromCodePoint(...new TextEncoder().encode(`${username}:${password}`)));
        const token = await this.#send('POST', '/api/auth/login',
            { headers: { Authorization: `Basic ${credentials}` }, text: true, authenticated: false });
        this.storage.setItem(TOKEN_KEY, token);
        return this.session();
    }

    logout() {
        this.storage.removeItem(TOKEN_KEY);
    }

    /**
     * The session carried by the token: { username, role, expiresAt }, or null if there is no token or it has
     * expired. The client only reads the token; the server checks its signature at every request.
     */
    session() {
        const token = this.storage.getItem(TOKEN_KEY);
        if (!token) {
            return null;
        }
        try {
            const payload = JSON.parse(base64UrlDecode(token.split('.')[1]));
            const expiresAt = payload.exp * 1000;
            if (!payload.sub || !ROLE_ORDER.includes(payload.role) || !(expiresAt > this.now())) {
                this.logout();
                return null;
            }
            return { username: payload.sub, role: payload.role, expiresAt };
        } catch {
            this.logout();
            return null;
        }
    }

    /** Whether the role of the session includes {@code role} (user ⊂ analyst ⊂ admin), to hide useless buttons. */
    can(role) {
        const session = this.session();
        return session !== null && ROLE_ORDER.indexOf(session.role) >= ROLE_ORDER.indexOf(role);
    }

    // ------------------------------------------------------------ the remote interface

    getPeriods() {
        return this.#send('GET', '/api/periods');
    }

    getReport(period) {
        return this.#send('GET', `/api/reports/${encodeURIComponent(period)}`);
    }

    getWeather(period) {
        return this.#send('GET', `/api/reports/${encodeURIComponent(period)}/weather`);
    }

    /** One call with every request of a batch: [{ requestId, type, params }]. */
    sendBatch(requests) {
        return this.#send('POST', '/api/batch', { body: requests });
    }

    getDayReadings(day) {
        return this.#send('GET', `/api/readings?day=${encodeURIComponent(day)}`);
    }

    getHistory(id) {
        return this.#send('GET', `/api/readings/${encodeURIComponent(id)}/history`);
    }

    /** reading: { time, energyWh, ghi, temperature, sun, weatherType } */
    createReading(reading) {
        return this.#write('POST', '/api/readings', reading);
    }

    correctReading(id, values) {
        return this.#write('PUT', `/api/readings/${encodeURIComponent(id)}`, values);
    }

    undoCorrection(id) {
        return this.#write('POST', `/api/readings/${encodeURIComponent(id)}/undo`);
    }

    verifyDay(day) {
        return this.#send('GET', `/api/anchors/${encodeURIComponent(day)}`);
    }

    // ------------------------------------------------------------ communication

    /** A write carries a new Idempotency-Key, kept for its retries: the server applies it only once. */
    #write(method, path, body) {
        return this.#send(method, path, { body, headers: { 'Idempotency-Key': this.newRequestId() } });
    }

    async #send(method, path, { body, headers = {}, text = false, authenticated = true } = {}) {
        const token = authenticated ? this.storage.getItem(TOKEN_KEY) : null;
        const request = {
            method,
            headers: {
                Accept: text ? 'text/plain' : 'application/json',
                ...(token ? { Authorization: `Bearer ${token}` } : {}),
                ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
                ...headers,
            },
            ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
        };
        let response;
        for (let attempt = 0; ; attempt++) {
            try {
                response = await this.fetchFn(this.baseUrl + path, request);
                break;
            } catch (failure) {
                // fetch fails with a TypeError when the server cannot be reached: try again with the same request
                if (!(failure instanceof TypeError) || attempt >= this.retries) {
                    throw apiError(0, 'Il server non risponde: controlla che sia acceso.');
                }
                await new Promise(resolve => setTimeout(resolve, this.retryDelayMs * 2 ** attempt));
            }
        }
        if (!response.ok) {
            let detail = '';
            try {
                detail = (await response.json()).detail ?? '';
            } catch {
                // not a ProblemDetail: the status is enough
            }
            if (response.status === 401 && token) {
                this.logout();
                this.onUnauthorized();
            }
            throw apiError(response.status, detail);
        }
        return text ? response.text() : response.json();
    }
}

function base64UrlDecode(text) {
    const base64 = text.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(text.length / 4) * 4, '=');
    return new TextDecoder().decode(Uint8Array.from(atob(base64), char => char.codePointAt(0)));
}

/** Requests accepted by the server in one batch. */
export const MAX_BATCH_SIZE = 20;

export class RequestSender {
    #pending = [];
    #counter = 0;

    /** @param {SolarApi} api the proxy that sends the batch */
    constructor(api, maxRequests = MAX_BATCH_SIZE) {
        this.api = api;
        this.maxRequests = maxRequests;
    }

    /**
     * Adds a request to the next batch and returns the promise of its answer (the result, or an ApiError with the
     * status of that single request). The batch leaves by itself when full.
     */
    addRequest(type, params = {}) {
        return new Promise((resolve, reject) => {
            const textParams = Object.fromEntries(Object.entries(params)
                .filter(([, value]) => value !== undefined && value !== null)
                .map(([name, value]) => [name, String(value)]));
            this.#pending.push({ request: { requestId: `r${++this.#counter}`, type, params: textParams }, resolve, reject });
            if (this.#pending.length >= this.maxRequests) {
                this.flush();
            }
        });
    }

    /** Sends the collected requests in one call and hands each answer to its requester. Never throws. */
    async flush() {
        const batch = this.#pending;
        this.#pending = [];
        if (batch.length === 0) {
            return;
        }
        let responses;
        try {
            responses = await this.api.sendBatch(batch.map(entry => entry.request));
        } catch (failure) {
            batch.forEach(entry => entry.reject(failure));
            return;
        }
        const byId = new Map(responses.map(response => [response.requestId, response]));
        for (const { request, resolve, reject } of batch) {
            const response = byId.get(request.requestId);
            if (!response) {
                reject(apiError(0, `Nessuna risposta per la richiesta ${request.requestId}`));
            } else if (response.status === 200) {
                resolve(response.result);
            } else {
                reject(apiError(response.status, response.error ?? ''));
            }
        }
    }
}
