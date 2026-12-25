const env = import.meta.env;
export const mockMode = (env.VITE_DATA_MODE || 'mock') === 'mock';
export const apiBase = mockMode ? '/api' : (env.VITE_API_URL || '/api').replace(/\/$/, '');
export const socketUrl = mockMode
  ? new URL('/ws', location.origin.replace(/^http/, 'ws')).href
  : env.VITE_WS_URL || new URL('/ws', location.origin.replace(/^http/, 'ws')).href;

const tokenKey = 'zaglotus-session';
export const getToken = () => sessionStorage.getItem(tokenKey);
export const setToken = (token: string | null) => {
  if (token) sessionStorage.setItem(tokenKey, token);
  else sessionStorage.removeItem(tokenKey);
};

export class ApiError extends Error {
  constructor(public status: number, public code: string) { super(code); }
}

export async function request<T>(path: string, method = 'GET', body?: unknown, signal?: AbortSignal): Promise<T> {
  const token = getToken();
  const response = await fetch(apiBase + path, {
    method, signal, credentials: 'include',
    headers: {
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const result = await response.json().catch(() => null);
  if (!response.ok) throw new ApiError(response.status, result?.code || 'network');
  return result as T;
}
