import type { SiteContent } from "./siteContent";

export type LoginPayload = {
  username: string;
  password: string;
};

export type LoginResponse = {
  accessToken: string;
  username: string;
  displayName: string;
  role: "ADMIN" | "DIRECTOR" | "TEACHER" | "STUDENT" | "PARENT";
  studentId?: number | null;
  studentCode?: string | null;
  classCode?: string | null;
  className?: string | null;
  featurePermissions?: string[];
  disciplineSubscribeTemplateId?: string | null;
  gradeSubscribeTemplateId?: string | null;
  expiresInMinutes: number;
};

type RequestOptions = RequestInit & {
  token?: string | null;
};

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "/api";
const UNAUTHORIZED_EVENT = "seven-dg:unauthorized";
const AUTH_FREE_PATHS = ["/site-content", "/auth/login"];
let unauthorizedDispatched = false;

function isAuthFreePath(path: string) {
  return AUTH_FREE_PATHS.some((item) => path === item || path.startsWith(`${item}?`));
}

function dispatchUnauthorized(path: string) {
  if (isAuthFreePath(path) || typeof window === "undefined" || unauthorizedDispatched) {
    return;
  }
  unauthorizedDispatched = true;
  window.dispatchEvent(new CustomEvent(UNAUTHORIZED_EVENT));
  window.setTimeout(() => {
    unauthorizedDispatched = false;
  }, 1500);
}

function statusFallback(status: number, statusText: string) {
  if (status === 401) {
    return "登录已过期，请重新登录。";
  }
  if (status === 403) {
    return "当前账号无权执行此操作。";
  }
  if (status >= 500) {
    return "服务器处理失败，请稍后重试或查看操作日志。";
  }
  return statusText || `请求失败（${status}）`;
}

async function responseMessage(response: Response) {
  const text = await response.text();
  if (!text) {
    return statusFallback(response.status, response.statusText);
  }
  try {
    const parsed = JSON.parse(text) as { message?: string; error?: string };
    return parsed.message || parsed.error || statusFallback(response.status, response.statusText);
  } catch {
    return text;
  }
}

function fetchFailureMessage(error: unknown) {
  if (error instanceof DOMException && error.name === "AbortError") {
    return "请求已取消或超时，请稍后重试。";
  }
  if (error instanceof TypeError) {
    return "网络连接失败，请检查网络或站点服务状态。";
  }
  return error instanceof Error ? error.message : "网络请求失败，请稍后重试。";
}

async function parseSuccessResponse<T>(response: Response): Promise<T> {
  if (response.status === 204) {
    return undefined as T;
  }
  const text = await response.text();
  if (!text) {
    return undefined as T;
  }
  const contentType = response.headers.get("Content-Type") || "";
  if (contentType.includes("application/json")) {
    return JSON.parse(text) as T;
  }
  try {
    return JSON.parse(text) as T;
  } catch {
    return text as T;
  }
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers = new Headers(options.headers ?? {});
  if (!(options.body instanceof FormData)) headers.set("Content-Type", "application/json");
  if (options.token) {
    headers.set("Authorization", `Bearer ${options.token}`);
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      ...options,
      headers,
    });
  } catch (error) {
    throw new Error(fetchFailureMessage(error));
  }

  if (!response.ok) {
    const message = await responseMessage(response);
    if (response.status === 401) {
      dispatchUnauthorized(path);
    }
    throw new Error(message);
  }

  return parseSuccessResponse<T>(response);
}

export function login(payload: LoginPayload) {
  return apiFetch<LoginResponse>("/auth/login", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function publicAssetUrl(path?: string | null) {
  if (!path) return "";
  return path.startsWith("/api/") ? `${API_BASE}${path.slice(4)}` : path;
}

export async function apiDownload(path: string, body: unknown, token?: string | null) {
  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      body: JSON.stringify(body),
    });
  } catch (error) { throw new Error(fetchFailureMessage(error)); }
  if (!response.ok) {
    if (response.status === 401) dispatchUnauthorized(path);
    throw new Error(await responseMessage(response));
  }
  return response.blob();
}

export function apiPost<T>(path: string, body: unknown, token?: string | null) {
  return apiFetch<T>(path, {
    method: "POST",
    token,
    body: JSON.stringify(body),
  });
}

export function apiGet<T>(path: string, token?: string | null) {
  return apiFetch<T>(path, { token });
}

export function apiPut<T>(path: string, body: unknown, token?: string | null) {
  return apiFetch<T>(path, {
    method: "PUT",
    token,
    body: JSON.stringify(body),
  });
}

export function apiPatch<T>(path: string, body: unknown, token?: string | null) {
  return apiFetch<T>(path, {
    method: "PATCH",
    token,
    body: JSON.stringify(body),
  });
}

export function apiDelete<T>(path: string, token?: string | null) {
  return apiFetch<T>(path, {
    method: "DELETE",
    token,
  });
}

export async function fetchPublicSiteContent() {
  const content = await apiFetch<unknown>("/site-content");
  if (!content || typeof content !== "object" || !("brandNameZh" in content) || !("brandNameEn" in content)) {
    throw new Error("站点内容接口返回格式不正确");
  }
  return content as SiteContent;
}
