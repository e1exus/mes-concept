import { useQueryClient } from '@tanstack/react-query';
import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { ApiError, getToken, setToken } from '../../../shared/api/client';
import type { Session, User } from '../../../entities/model';

import { sessionApi } from '../api/auth';

const initial = {
  user: null as User | null, loading: true,
  signIn: (_session: Session) => {}, updateProfile: async (_name: string, _avatar: string) => {}, signOut: async () => {},
};
const SessionContext = createContext(initial);

export function SessionProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(Boolean(getToken()));
  useEffect(() => {
    if (!getToken()) return;
    const controller = new AbortController();
    sessionApi.read(controller.signal).then(setUser).catch(error => {
      if (error instanceof ApiError && error.status === 401) setToken(null);
    }).finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, []);
  function signIn(session: Session) {
    queryClient.clear();
    setToken(session.token);
    setUser(session.user);
  }
  async function updateProfile(name: string, avatar: string) {
    setUser(await sessionApi.update(name, avatar));
  }
  async function signOut() {
    await sessionApi.logout(getToken());
    setToken(null);
    queryClient.clear();
    setUser(null);
  }
  return <SessionContext.Provider value={{ user, loading, signIn, signOut, updateProfile }}>{children}</SessionContext.Provider>;
}

export const useSession = () => useContext(SessionContext);
