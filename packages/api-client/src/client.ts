/**
 * Thin fetch wrapper over the generated types (packages/api-client AGENTS.md): base URL, bearer access token,
 * one silent refresh on 401, X-Branch-Id, Idempotency-Key, and Problem Details → ApiError.
 *
 * The access token lives in memory only. The refresh token is the HttpOnly `meno_refresh` cookie scoped to
 * /api/v1/auth, so JavaScript never sees it (SECURITY.md). On a page reload the app calls refresh() to get a new
 * access token from that cookie. The phone app has no such cookie: it gives `getRefreshToken` and sends the token in the
 * body to /api/v1/auth/app, which refuses browsers.
 */
import type { paths as BuiltPaths } from "./generated/marunthagam-api";
import type { paths as ProposedPaths } from "./generated/proposed";
import type { ResponseOverrides } from "./overrides";

export type Paths = BuiltPaths & ProposedPaths;
type Method = "get" | "post" | "put" | "delete";

type Operation<P extends keyof Paths, M extends Method> = Paths[P] extends { [K in M]: infer O } ? (O extends undefined | never ? never : O) : never;
export type PathsWith<M extends Method> = { [P in keyof Paths]: Operation<P, M> extends never ? never : P }[keyof Paths];

type JsonContent<R> = R extends { content: { "application/json": infer B } } ? B : void;
type Responses<O> = O extends { responses: infer R } ? R : never;
export type SuccessBody<O> = Responses<O> extends infer R
  ? R extends { 200: infer S }
    ? JsonContent<S>
    : R extends { 201: infer S }
      ? JsonContent<S>
      : R extends { 202: infer S }
        ? JsonContent<S>
        : void
  : never;
export type RequestBody<O> = O extends { requestBody?: { content: { "application/json": infer B } } } ? B : undefined;
type PathParams<O> = O extends { parameters: { path: infer PP } } ? (PP extends Record<string, unknown> ? PP : undefined) : undefined;

export type Response<P extends keyof Paths, M extends Method> = `${M} ${P & string}` extends keyof ResponseOverrides
  ? ResponseOverrides[`${M} ${P & string}`]
  : SuccessBody<Operation<P, M>>;
export type Body<P extends keyof Paths, M extends Method> = RequestBody<Operation<P, M>>;

export type FieldError = { field: string; code: string; message?: string };

/** Problem Details (RFC 9457) as a typed error. `code` is MODULE_REASON; the UI maps it to friendly text. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly detail: string | undefined;
  readonly fieldErrors: FieldError[];
  readonly problem: Record<string, unknown>;

  constructor(status: number, problem: Record<string, unknown>) {
    const code = typeof problem.code === "string" ? problem.code : status === 0 ? "NETWORK_ERROR" : `HTTP_${status}`;
    super(code);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.detail = typeof problem.detail === "string" ? problem.detail : undefined;
    this.problem = problem;
    this.fieldErrors = Array.isArray(problem.errors)
      ? (problem.errors as unknown[]).flatMap((e) => {
          if (e && typeof e === "object" && "field" in e && typeof (e as FieldError).field === "string") {
            const fe = e as FieldError;
            return [{ field: fe.field, code: String(fe.code ?? "INVALID"), message: typeof fe.message === "string" ? fe.message : undefined }];
          }
          return [];
        })
      : [];
  }
}

export function isApiError(e: unknown): e is ApiError {
  return e instanceof ApiError;
}

/** No answer from the API itself: no network (0), or a proxy that could not reach it (the desktop app answers 502). */
export const isNoAnswerStatus = (status: number) => status === 0 || status === 502 || status === 503 || status === 504;

export type TokenResponse = Response<"/api/v1/auth/login", "post">;
/** What the phone app gets: the same, with the refresh token to keep in the phone's secure store. */
export type AppTokenResponse = Response<"/api/v1/auth/app/login", "post">;

/** A file answer: the bytes and the raw Content-Disposition header (null when the server sent none). */
export type DownloadedFile = { blob: Blob; contentDisposition: string | null };

export type ApiClientConfig = {
  /** "" for same origin (Nginx in production, Next dev rewrites locally). */
  baseUrl: string;
  getAccessToken: () => string | null;
  /** Called after a refresh with the new tokens, or null when it failed; `error` then says why (no answer is not "signed out"). */
  onSession: (tokens: TokenResponse | null, error?: unknown) => void;
  /**
   * The phone app only: the refresh token from its secure store, sent in the body instead of a cookie. Null = signed out or locked, and
   * nothing is sent. Never give this in a browser.
   */
  getRefreshToken?: () => string | null;
  getBranchId?: () => string | null;
  /** The id of the registered counter device the app runs on (the desktop app); sent as X-Meno-Device. */
  getDeviceId?: () => string | null;
  /** What the phone app calls itself in the person's list of sign-ins. A browser says it by itself. */
  userAgent?: string;
  fetch?: typeof fetch;
  /**
   * false for the platform (Marunthagam staff) client: its tokens have no refresh cookie, and a tenant refresh must never
   * swap a tenant token into it (ADR-0020). A 401 then calls onUnauthorized instead.
   */
  refreshOnUnauthorized?: boolean;
  onUnauthorized?: () => void;
  /**
   * Someone is signed in although there is no access token yet (the desktop app opens before the server has answered). A call made
   * while the session is being renewed then waits for its token, instead of going out without one and being refused.
   */
  isSignedIn?: () => boolean;
  /** Runs on every renewed session before it is used: practice mode swaps it for the practice company's token. Throwing ends the session. */
  afterRefresh?: (tokens: TokenResponse) => Promise<TokenResponse>;
};

type RequestOptions<O> = {
  params?: PathParams<O>;
  /** A list is sent comma-separated, which the API reads back as a list. */
  query?: Record<string, string | number | boolean | readonly string[] | undefined>;
  body?: RequestBody<O>;
  formData?: FormData;
  /** "text" for endpoints that answer a file (CSV): the body comes back as a string instead of parsed JSON. */
  responseType?: "text" | "file";
  idempotencyKey?: string;
  /** Replaces the Accept header, for endpoints that pick their answer by it (a list that also answers `text/csv`). */
  accept?: string;
  /** Optimistic concurrency: the version you loaded, sent as `If-Match: "3"` (API_GUIDELINES.md, ETag = version). */
  ifMatch?: number;
  signal?: AbortSignal;
};

const NO_REFRESH = new Set(["/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout", "/api/v1/auth/signup", "/api/v1/auth/app/login", "/api/v1/auth/app/refresh", "/api/v1/auth/app/logout"]);

export function createApiClient(config: ApiClientConfig) {
  const doFetch = config.fetch ?? ((...args: Parameters<typeof fetch>) => fetch(...args));
  let refreshing: Promise<TokenResponse | null> | null = null;
  let unreachable = false;

  function buildUrl(path: string, params?: Record<string, unknown>, query?: RequestOptions<unknown>["query"]) {
    let url = path.replace(/\{(\w+)\}/g, (_, k: string) => encodeURIComponent(String(params?.[k] ?? "")));
    if (query) {
      const qs = new URLSearchParams();
      for (const [k, v] of Object.entries(query)) if (v !== undefined) qs.set(k, String(v));
      const s = qs.toString();
      if (s) url += `?${s}`;
    }
    return config.baseUrl + url;
  }

  async function send(method: Method, path: string, opts: RequestOptions<unknown>, retried: boolean): Promise<unknown> {
    if (refreshing && !NO_REFRESH.has(path) && !config.getAccessToken() && config.isSignedIn?.()) await refreshing;
    const headers = new Headers({ Accept: opts.accept ?? "application/json, application/problem+json" });
    if (config.userAgent) headers.set("User-Agent", config.userAgent);
    const token = config.getAccessToken();
    if (token) headers.set("Authorization", `Bearer ${token}`);
    // The registered counter device this app runs on (PLT-35 device binding); the server only asks for it when the business switched binding on.
    const device = config.getDeviceId?.();
    if (device) headers.set("X-Meno-Device", device);
    const branch = config.getBranchId?.();
    if (branch) headers.set("X-Branch-Id", branch);
    if (opts.idempotencyKey) headers.set("Idempotency-Key", opts.idempotencyKey);
    if (opts.ifMatch !== undefined) headers.set("If-Match", `"${opts.ifMatch}"`);
    let body: BodyInit | undefined;
    if (opts.formData) body = opts.formData;
    else if (opts.body !== undefined) {
      headers.set("Content-Type", "application/json");
      body = JSON.stringify(opts.body);
    }

    let res: globalThis.Response;
    try {
      res = await doFetch(buildUrl(path, opts.params as Record<string, unknown> | undefined, opts.query), {
        method: method.toUpperCase(),
        headers,
        body,
        // The refresh cookie is path-scoped to /api/v1/auth; "include" also covers a separate API origin in dev.
        credentials: config.getRefreshToken ? "omit" : "include",
        signal: opts.signal,
      });
    } catch (e) {
      // By name, not `instanceof DOMException`: React Native may not have that class, and the check itself would then throw.
      if (e && typeof e === "object" && "name" in e && e.name === "AbortError") throw e;
      throw new ApiError(0, { title: "Network error" });
    }

    if (res.status === 401 && token && config.refreshOnUnauthorized === false) {
      config.onUnauthorized?.();
    } else if (res.status === 401 && !retried && !NO_REFRESH.has(path) && config.refreshOnUnauthorized !== false && (token || config.isSignedIn?.())) {
      // Signed in without a token yet (restarted with no connection): the first calls after it returns go out without one. If
      // another call has renewed the session meanwhile, its token is used.
      if ((!token && config.getAccessToken()) || (await refresh())) return send(method, path, opts, true);
    }
    if (res.status === 204 || (res.status === 202 && res.headers.get("content-length") === "0")) return undefined;
    // A file keeps its bytes (and the server's file name) instead of becoming a string.
    if (res.ok && opts.responseType === "file") return { blob: await res.blob(), contentDisposition: res.headers.get("content-disposition") } satisfies DownloadedFile;
    const text = await res.text();
    if (res.ok && opts.responseType === "text") return text;
    const json: unknown = text ? safeJson(text) : undefined;
    if (!res.ok) throw new ApiError(res.status, (json && typeof json === "object" ? json : { title: res.statusText }) as Record<string, unknown>);
    return json;
  }

  /** Single-flight: parallel 401s share one refresh call (a second call would trip reuse detection). */
  function refresh(): Promise<TokenResponse | null> {
    if (refreshing) return refreshing;
    const own = config.getRefreshToken?.();
    if (config.getRefreshToken && !own) return Promise.resolve(null);
    refreshing = (async () => {
      try {
        const renewed = (await (own ? send("post", "/api/v1/auth/app/refresh", { body: { refreshToken: own } as never }, true) : send("post", "/api/v1/auth/refresh", {}, true))) as TokenResponse;
        const tokens = config.afterRefresh ? await config.afterRefresh(renewed) : renewed;
        unreachable = false;
        config.onSession(tokens);
        return tokens;
      } catch (e) {
        unreachable = e instanceof ApiError && isNoAnswerStatus(e.status);
        config.onSession(null, e);
        return null;
      } finally {
        refreshing = null;
      }
    })();
    return refreshing;
  }

  return {
    get<P extends PathsWith<"get">>(path: P, opts: RequestOptions<Operation<P, "get">> = {}) {
      return send("get", path as string, opts as RequestOptions<unknown>, false) as Promise<Response<P, "get">>;
    },
    post<P extends PathsWith<"post">>(path: P, opts: RequestOptions<Operation<P, "post">> = {}) {
      return send("post", path as string, opts as RequestOptions<unknown>, false) as Promise<Response<P, "post">>;
    },
    put<P extends PathsWith<"put">>(path: P, opts: RequestOptions<Operation<P, "put">> = {}) {
      return send("put", path as string, opts as RequestOptions<unknown>, false) as Promise<Response<P, "put">>;
    },
    delete<P extends PathsWith<"delete">>(path: P, opts: RequestOptions<Operation<P, "delete">> = {}) {
      return send("delete", path as string, opts as RequestOptions<unknown>, false) as Promise<Response<P, "delete">>;
    },
    /** GET an endpoint that answers a file (CSV export): signed in like every call, errors are ApiErrors. */
    download<P extends PathsWith<"get">>(path: P, opts: Omit<RequestOptions<Operation<P, "get">>, "responseType"> = {}) {
      return send("get", path as string, { ...opts, responseType: "file" } as RequestOptions<unknown>, false) as Promise<DownloadedFile>;
    },
    refresh,
    /** The last refresh got no answer at all, so whether there is a session is unknown (not "signed out"). */
    isUnreachable: () => unreachable,
  };
}

export type ApiClient = ReturnType<typeof createApiClient>;

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}
