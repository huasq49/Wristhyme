// SPDX-License-Identifier: AGPL-3.0-or-later
(() => {
  const host = globalThis.__wristhymeHost;
  delete globalThis.__wristhymeHost;
  const runHost = (...args) => JSON.parse(host(JSON.stringify(args)));
  let handler;
  let initialized;
  let timerId = 0;
  const timers = new Set();
  const bytes = value => ArrayBuffer.isView(value) ? Array.from(value) : value;
  const buffer = {
    from: (value, encoding = 'utf8') => {
      const result = Uint8Array.from(runHost('from', bytes(value), encoding));
      Object.defineProperty(result, 'toString', { value: (format = 'utf8') => buffer.bufToString(result, format) });
      return result;
    },
    bufToString: (value, encoding = 'utf8') => runHost('string', Array.from(value), encoding),
  };
  globalThis.console = { log() {}, error() {}, warn() {}, info() {}, debug() {} };
  globalThis.Buffer = { from: buffer.from, isBuffer: value => value instanceof Uint8Array };
  globalThis.btoa = value => buffer.bufToString(buffer.from(value, 'latin1'), 'base64');
  globalThis.atob = value => buffer.bufToString(buffer.from(value, 'base64'), 'latin1');
  globalThis.setTimeout = (callback, _delay, ...args) => {
    const id = ++timerId;
    timers.add(id);
    Promise.resolve().then(() => { if (timers.delete(id)) callback(...args); });
    return id;
  };
  globalThis.clearTimeout = id => timers.delete(id);
  globalThis.fetch = (url, options = {}) => Promise.resolve().then(() => {
    const response = runHost('http', String(url), options);
    if (response.error) throw new Error(response.error);
    return {
      ok: response.statusCode >= 200 && response.statusCode < 300,
      status: response.statusCode,
      headers: { get: name => response.headers[String(name).toLowerCase()] ?? null },
      json: () => Promise.resolve(response.body),
      text: () => Promise.resolve(typeof response.body === 'string' ? response.body : JSON.stringify(response.body)),
    };
  });
  globalThis.lx = {
    env: 'mobile',
    version: '1.7.0',
    currentScriptInfo: {},
    EVENT_NAMES: { request: 'request', inited: 'inited', updateAlert: 'updateAlert' },
    utils: {
      buffer,
      crypto: {
        md5: value => runHost('md5', bytes(value)),
        sha256: value => runHost('sha256', bytes(value)),
        aesEncrypt: (value, mode, key, iv) => Uint8Array.from(runHost('aes', bytes(value), mode, bytes(key), bytes(iv))),
        randomBytes: length => Uint8Array.from(runHost('random', length)),
      },
    },
    on: (event, callback) => { if (event === 'request') handler = callback; },
    send: (event, data) => {
      if (event === 'inited') initialized = data;
      return Promise.resolve();
    },
    request: (url, options, callback) => {
      if (typeof options === 'function') { callback = options; options = {}; }
      let canceled = false;
      Promise.resolve().then(() => {
        if (canceled) return;
        const response = runHost('http', url, options || {});
        callback(response.error ? new Error(response.error) : null, response, response.body);
      });
      return () => { canceled = true; };
    },
  };
  globalThis.__wristhymeRun = (source, musicInfo) => {
    if (!initialized || initialized.status === false || typeof handler !== 'function') {
      globalThis.__wristhymeResult = '{"error":"initialization"}';
      return;
    }
    const sources = initialized.sources || {};
    if (!source) {
      globalThis.__wristhymeResult = JSON.stringify({ supported: Object.keys(sources) });
      return;
    }
    const provider = sources[source];
    if (!provider || !provider.actions || !provider.actions.includes('musicUrl')) {
      globalThis.__wristhymeResult = '{"error":"unsupported"}';
      return;
    }
    const qualities = provider.qualitys || [];
    const type = ['128k', '320k', 'flac', 'flac24bit'].find(value => qualities.includes(value))
      || qualities[0] || '128k';
    Promise.resolve().then(() => handler({ source, action: 'musicUrl', info: { type, musicInfo } }))
      .then(value => {
        const url = typeof value === 'string' ? value : value && value.url;
        globalThis.__wristhymeResult = JSON.stringify(url ? { url } : { error: 'empty' });
      })
      .catch(() => { globalThis.__wristhymeResult = '{"error":"request"}'; });
  };
})();
