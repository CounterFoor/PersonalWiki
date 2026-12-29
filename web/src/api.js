// Protocol HTTP client (Plume Cloud Sync Protocol v1 §3–§5).
// Works in browsers and in Node (fetch injected for tests).

export class ApiError extends Error {
  constructor(status, code, message, payload) {
    super(message || '请求失败');
    this.name = 'ApiError';
    this.status = status;
    this.code = code || 'http_error';
    this.payload = payload;
  }

  get isNetwork() {
    return this.status === 0;
  }

  get isAuth() {
    return this.status === 401;
  }
}

/**
 * Normalize a user-entered server URL. Empty string means "same origin".
 * Trims whitespace and trailing slashes; adds http:// when no scheme is given.
 * Throws a user-readable Error on malformed input.
 */
export function normalizeServerUrl(input) {
  let s = String(input ?? '').trim();
  if (!s) return '';
  if (!/^[a-zA-Z][a-zA-Z0-9+.-]*:\/\//.test(s)) {
    // "localhost:8787" or "192.168.1.5:8787" — assume http.
    s = 'http://' + s;
  }
  let u;
  try {
    u = new URL(s);
  } catch {
    throw new Error('服务器地址无效，请填写如 http://192.168.1.5:8787 的地址');
  }
  if (u.protocol !== 'http:' && u.protocol !== 'https:') {
    throw new Error('服务器地址只支持 http:// 或 https://');
  }
  let path = u.pathname.replace(/\/+$/, '');
  return u.origin + path;
}

/**
 * Canonical server URL stored in meta: '' when the URL is the page's own
 * origin (so requests stay relative and all same-origin hosts share one bucket).
 */
export function canonicalServerUrl(input, origin) {
  const normalized = normalizeServerUrl(input);
  const base = origin || (typeof location !== 'undefined' ? location.origin : undefined);
  if (normalized === '' || (base && normalized === String(base).replace(/\/+$/, ''))) return '';
  return normalized;
}

export class ApiClient {
  constructor({ serverUrl = '', fetchImpl } = {}) {
    this.serverUrl = normalizeServerUrl(serverUrl);
    this._fetchImpl = fetchImpl || null;
  }

  get fetchImpl() {
    if (this._fetchImpl) return this._fetchImpl;
    if (typeof globalThis.fetch !== 'function') throw new Error('当前环境不支持 fetch');
    return globalThis.fetch.bind(globalThis);
  }

  get base() {
    const s = this.serverUrl;
    if (s === '') return '';
    const origin = typeof location !== 'undefined' ? location.origin : null;
    if (origin && s === origin) return '';
    return s;
  }

  url(path) {
    return `${this.base}/api/v1${path}`;
  }

  async request(method, path, { token, body } = {}) {
    const headers = { Accept: 'application/json' };
    const init = { method, headers, cache: 'no-store' };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json; charset=utf-8';
      init.body = JSON.stringify(body);
    }
    if (token) headers.Authorization = `Bearer ${token}`;

    let res;
    try {
      res = await this.fetchImpl(this.url(path), init);
    } catch (err) {
      throw new ApiError(0, 'network_error', '无法连接服务器，请检查网络或服务器地址', { cause: String(err && err.message ? err.message : err) });
    }

    let data = null;
    let text = '';
    try {
      text = await res.text();
    } catch {
      text = '';
    }
    if (text) {
      try {
        data = JSON.parse(text);
      } catch {
        data = null;
      }
    }
    if (!res.ok) {
      const err = data && typeof data === 'object' && data.error ? data.error : {};
      throw new ApiError(res.status, err.code || 'http_error', err.message || `服务器返回错误 (${res.status})`, data);
    }
    if (data === null) {
      throw new ApiError(res.status, 'invalid_response', '服务器返回了无法解析的数据');
    }
    return data;
  }

  health() {
    return this.request('GET', '/health');
  }

  register(username, password) {
    return this.request('POST', '/auth/register', { body: { username, password } });
  }

  login(username, password) {
    return this.request('POST', '/auth/login', { body: { username, password } });
  }

  logout(token) {
    return this.request('POST', '/auth/logout', { token, body: {} });
  }

  me(token) {
    return this.request('GET', '/auth/me', { token });
  }

  pull(token, since = 0, limit = 500) {
    return this.request('GET', `/sync/pull?since=${encodeURIComponent(since)}&limit=${encodeURIComponent(limit)}`, { token });
  }

  push(token, changes) {
    return this.request('POST', '/sync/push', { token, body: { changes } });
  }
}

/** Validate credentials locally with the same rules the server enforces (§3). */
export function validateCredentials(username, password, { forRegister = false } = {}) {
  const u = String(username ?? '');
  const p = String(password ?? '');
  if (u.length < 3 || u.length > 64 || !/^[A-Za-z0-9_.-]+$/.test(u)) {
    return '用户名需为 3–64 位，只能包含字母、数字、下划线 _、点 . 或短横线 -';
  }
  if (p.length < 8 || p.length > 256) {
    return '密码长度需为 8–256 位';
  }
  if (forRegister && !p.trim()) return '密码不能全是空白';
  return null;
}

/** Map an ApiError from login/register to a clear user-facing message. */
export function authErrorMessage(err) {
  if (!err) return '操作失败，请重试';
  if (err instanceof ApiError) {
    if (err.isNetwork) return '无法连接服务器，请检查服务器地址和网络后重试';
    if (err.status === 409 || err.code === 'username_taken') return '用户名已被占用，请换一个';
    if (err.status === 401 || err.code === 'invalid_credentials') return '用户名或密码错误';
    if (err.status === 429 || err.code === 'too_many_attempts') return '尝试次数过多，请稍等一会儿再试';
    if (err.status === 400) return '输入不符合要求：用户名 3–64 位（字母、数字、_ . -），密码 8–256 位';
    return err.message || `请求失败 (${err.status})`;
  }
  return err.message || '操作失败，请重试';
}

/** Human-readable message for a failed sync (non-auth errors). */
export function syncErrorMessage(err) {
  if (!err) return '同步失败';
  if (err instanceof ApiError) {
    if (err.isNetwork) return '网络不可用，稍后会自动重试';
    if (err.code === 'invalid_record') return `本地记录未通过服务器校验：${err.message || ''}`.trim();
    if (err.code === 'payload_too_large' || err.code === 'too_many_changes') return '本次同步内容过大，请稍后重试';
    if (err.status === 500) return '服务器内部错误，请稍后重试';
    return err.message || `同步失败 (${err.status})`;
  }
  return err.message || '同步失败';
}
