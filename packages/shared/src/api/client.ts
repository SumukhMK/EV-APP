/**
 * The seam between the UI and the backend.
 *
 * `request` is how every module talks to the API. `delay` and `paginate` are
 * kept for the fixture doubles the test suite swaps in (src/test/setup.ts);
 * the app itself never resolves from fixtures.
 */

export interface TokenStore {
  getAccessToken(): string | null;
  getRefreshToken(): string | null;
  setTokens(access: string, refresh: string): void | Promise<void>;
  clearTokens(): void | Promise<void>;
  currentSessionVersion(): number;
}

/** Network-ish latency, so loading and empty states are real, not theoretical. */
const LATENCY_MS = 220;

export function delay<T>(value: T, ms = LATENCY_MS): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(value), ms));
}

/**
 * What to print when the response carries no message of its own. These
 * statuses come from the host in front of the API (Render's edge), not from
 * the backend, so the body is never ApiErrorResponse.
 */
export function statusMessage(status: number): string {
  if (status === 429) return 'Too many requests reached the server. Wait a minute and try again.';
  if (status === 502 || status === 503 || status === 504) {
    return 'The server is starting up. Wait a minute and try again.';
  }
  return `Request failed (${status})`;
}

export class ApiError extends Error {
  status: number;
  /** Set when the failure belongs to one form field, so RHF can attach it. */
  field?: string;
  /**
   * Structured facts behind the message, when the server has them — the
   * columns a spreadsheet was missing, say. The message always stands on its
   * own; a screen that ignores this loses layout, not information.
   */
  details?: Record<string, unknown>;

  constructor(message: string, status: number, field?: string, details?: Record<string, unknown>) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.field = field;
    this.details = details;
  }
}

/** Shared paging over an in-memory array, matching Spring's Page shape. */
export function paginate<T>(all: T[], page = 0, size = 12) {
  const start = page * size;
  return {
    content: all.slice(start, start + size),
    page,
    size,
    totalElements: all.length,
    totalPages: Math.max(1, Math.ceil(all.length / size)),
  };
}

// ---------------------------------------------------------------------------
// The live half
// ---------------------------------------------------------------------------

export interface RequestOptions {
  responseType?: 'blob';
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE';
  body?: unknown;
  /** Sent as multipart. Used by the CSV import, which posts a file, not JSON. */
  file?: File;
  /**
   * Extra text parts sent beside `file` in the same multipart body — the
   * Aadhaar PDF password, say. Undefined values are skipped. Ignored without a file.
   */
  fields?: Record<string, string | undefined>;
  query?: Record<string, string | number | boolean | undefined | null>;
  /** Auth calls that must not try to refresh — refreshing is what they do. */
  anonymous?: boolean;
  /**
   * Abort the request after this long. Defaults to 15s, 30s for a file
   * upload. A request that hangs — a dead server that still accepts
   * connections — must fail rather than leave a screen stuck on "pending".
   */
  timeoutMs?: number;
}

export function createApiClient(config: { baseUrl: string; tokens: TokenStore }) {
  const API_BASE = config.baseUrl.trim().replace(/\/+$/, '');
  const { getAccessToken, getRefreshToken, setTokens, clearTokens, currentSessionVersion } = config.tokens;
  /** Called when a refresh fails, so the app can send the user back to login. */
  type ExpiryListener = () => void;
  let onExpired: ExpiryListener | null = null;

  function setSessionExpiredHandler(handler: ExpiryListener | null) {
    onExpired = handler;
  }


  function buildUrl(path: string, query: RequestOptions['query']): string {
    const url = `${API_BASE}${path}`;
    if (!query) return url;
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query)) {
      // A blank filter means "do not filter", and the server reads a missing
      // parameter exactly that way. Sending `state=` instead would be a value.
      if (value === undefined || value === null || value === '') continue;
      params.set(key, String(value));
    }
    const qs = params.toString();
    return qs ? `${url}?${qs}` : url;
  }

  /**
   * Turns a failed response into an ApiError, preserving `field`.
   *
   * The backend answers every error as ApiErrorResponse { message, status,
   * field }, and the forms already read `field` to attach a message to the right
   * input. A body that is not that shape — a proxy's HTML 502, say — must still
   * produce something a screen can print.
   */
  async function toApiError(response: Response): Promise<ApiError> {
    let message = statusMessage(response.status);
    let field: string | undefined;
    let details: Record<string, unknown> | undefined;
    try {
      const body = await response.json();
      if (body && typeof body.message === 'string') message = body.message;
      if (body && typeof body.field === 'string') field = body.field;
      if (body && typeof body.details === 'object' && body.details !== null) details = body.details;
    } catch {
      // Not JSON. Keep the status-based message.
    }
    return new ApiError(message, response.status, field, details);
  }

  /**
   * One shared refresh, however many callers hit a 401 at once.
   *
   * Refresh tokens rotate: using one burns it. A dashboard fires several queries
   * together, so on an expired access token each would start its own refresh,
   * and every one after the first would present a token the first had already
   * consumed — the user gets thrown to the login screen mid-session. Holding the
   * in-flight promise means the second, third and fourth callers await the same
   * refresh instead of racing it.
   */
  let refreshInFlight: Promise<boolean> | null = null;

  function refreshSession(): Promise<boolean> {
    if (refreshInFlight) return refreshInFlight;

    const attempt = (async () => {
      const token = getRefreshToken();
      if (!token) return false;
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 15_000);
      try {
        const response = await fetch(`${API_BASE}/auth/refresh`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refreshToken: token }),
          signal: controller.signal,
        });
        if (!response.ok) return false;
        const body = await response.json();
        if (getRefreshToken() !== token) return false;
        await setTokens(body.accessToken, body.refreshToken);
        return true;
      } catch {
        return false;
      } finally {
        clearTimeout(timer);
      }
    })();

    // Cleared however it settles, so the next 401 starts a fresh attempt rather
    // than awaiting a promise that resolved to false minutes ago.
    refreshInFlight = attempt.finally(() => {
      refreshInFlight = null;
    });

    return refreshInFlight;
  }

  /**
   * A file download, as a Blob rather than parsed JSON.
   *
   * A plain `<a href>` cannot carry the Authorization header, and these
   * endpoints are signed-in only, so the fetch happens here and the caller
   * hands the Blob to the browser. Deliberately not routed through `request`:
   * that function parses every response as JSON, which would corrupt a
   * workbook.
   */
  async function downloadFile(path: string): Promise<Blob> {
    const headers: Record<string, string> = {};
    const token = getAccessToken();
    if (token) headers.Authorization = `Bearer ${token}`;

    const response = await fetch(buildUrl(path, undefined), { method: 'GET', headers });
    if (!response.ok) {
      throw new ApiError('Could not download the file', response.status);
    }
    return response.blob();
  }

  async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
    const { method = 'GET', body, file, fields, query, anonymous = false, timeoutMs } = options;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs ?? (file ? 30_000 : 15_000));

    const version = currentSessionVersion();
    const send = async (): Promise<Response> => {
      const headers: Record<string, string> = {};
      const token = getAccessToken();
      if (token && !anonymous) headers.Authorization = `Bearer ${token}`;

      let payload: BodyInit | undefined;
      if (file) {
        // No Content-Type: the browser must set it so the multipart boundary is
        // included. Setting it by hand is the classic way to break an upload.
        const form = new FormData();
        form.append('file', file);
        for (const [name, value] of Object.entries(fields ?? {})) {
          if (value !== undefined) form.append(name, value);
        }
        payload = form;
      } else if (body !== undefined) {
        headers['Content-Type'] = 'application/json';
        payload = JSON.stringify(body);
      }

      return fetch(buildUrl(path, query), { method, headers, body: payload, signal: controller.signal });
    };

    try {
      let response = await send();

      if (response.status === 401 && !anonymous) {
        if (version !== currentSessionVersion()) throw await toApiError(response);
        const refreshed = await refreshSession();
        if (version !== currentSessionVersion()) throw await toApiError(response);
        if (refreshed) {
          response = await send();
        }
        if (version !== currentSessionVersion()) throw await toApiError(response);
        if (!refreshed || response.status === 401) {
          const clearing = clearTokens();
          const clearedVersion = currentSessionVersion();
          await clearing;
          if (clearedVersion === currentSessionVersion()) onExpired?.();
          throw await toApiError(response);
        }
      }

      if (!response.ok) throw await toApiError(response);

      if (options.responseType === 'blob') return await response.blob() as T;

      // 204, and any other body-less success.
      if (response.status === 204 || response.headers.get('content-length') === '0') {
        return undefined as T;
      }
      return (await response.json()) as T;
    } finally {
      clearTimeout(timer);
    }
  }

  return { request, downloadFile, setSessionExpiredHandler };
}
export type ApiClient = ReturnType<typeof createApiClient>;
