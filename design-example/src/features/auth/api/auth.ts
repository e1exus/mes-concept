import type { Session, User } from '../../../entities/model';
import { request } from '../../../shared/api/client';

export const sessionApi = {
  read: (signal: AbortSignal) => request<User>('/session', 'GET', undefined, signal),
  update: (name: string, avatar: string) => request<User>('/session', 'PATCH', { name, avatar }),
  logout: (token: string | null) => request('/auth/logout', 'POST', { token }),
};

export function authenticate(mode: string, values: Record<string, FormDataEntryValue> = {}) {
  return request<Session>('/auth/' + mode, 'POST', values);
}
