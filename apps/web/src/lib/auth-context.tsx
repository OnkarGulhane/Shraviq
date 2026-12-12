"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";
import {
  type AuthTokenResponse,
  type UserSessionView,
  fetchMe,
  loginUser,
  logoutSession,
  refreshSession,
  registerUser,
  switchOrganization,
} from "@/lib/api-client";
import { getPublicEnv } from "@/lib/env";

type AuthStatus = "loading" | "authenticated" | "unauthenticated";

interface AuthContextValue {
  status: AuthStatus;
  accessToken: string | null;
  user: UserSessionView | null;
  apiBaseUrl: string;
  applySession: (session: AuthTokenResponse) => void;
  login: (email: string, password: string, organizationId?: string) => Promise<UserSessionView>;
  register: (email: string, fullName: string, password: string) => Promise<UserSessionView>;
  logout: () => Promise<void>;
  selectOrganization: (organizationId: string) => Promise<UserSessionView>;
  reloadSession: () => Promise<void>;
  hasCapability: (capabilityCode: string) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const env = useMemo(() => getPublicEnv(), []);
  const [status, setStatus] = useState<AuthStatus>("loading");
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [user, setUser] = useState<UserSessionView | null>(null);

  const applySession = useCallback((session: AuthTokenResponse) => {
    setAccessToken(session.accessToken);
    setUser(session.user);
    setStatus("authenticated");
  }, []);

  useEffect(() => {
    let active = true;
    async function bootstrapSession() {
      try {
        const refreshed = await refreshSession(env.apiBaseUrl);
        if (active) {
          applySession(refreshed);
        }
      } catch {
        if (active) {
          setAccessToken(null);
          setUser(null);
          setStatus("unauthenticated");
        }
      }
    }
    void bootstrapSession();
    return () => {
      active = false;
    };
  }, [applySession, env.apiBaseUrl]);

  // Proactively refresh the short-lived in-memory access JWT before its 15m TTL expires
  // and recover gracefully when the user returns to an idle browser tab.
  useEffect(() => {
    if (status !== "authenticated") return;
    let active = true;
    let lastRefreshedAt = Date.now();

    const silentRefresh = async () => {
      try {
        const refreshed = await refreshSession(env.apiBaseUrl);
        if (active) {
          lastRefreshedAt = Date.now();
          applySession(refreshed);
        }
      } catch (err) {
        if (
          active &&
          err instanceof Error &&
          "status" in err &&
          (err as { status?: number }).status === 401
        ) {
          setAccessToken(null);
          setUser(null);
          setStatus("unauthenticated");
        }
      }
    };

    const intervalId = window.setInterval(() => {
      void silentRefresh();
    }, 12 * 60 * 1000);

    const onVisibilityChange = () => {
      if (document.visibilityState === "visible" && Date.now() - lastRefreshedAt > 10 * 60 * 1000) {
        void silentRefresh();
      }
    };
    document.addEventListener("visibilitychange", onVisibilityChange);

    return () => {
      active = false;
      window.clearInterval(intervalId);
      document.removeEventListener("visibilitychange", onVisibilityChange);
    };
  }, [applySession, env.apiBaseUrl, status]);

  const login = useCallback(
    async (email: string, password: string, organizationId?: string) => {
      const session = await loginUser(env.apiBaseUrl, {
        email,
        password,
        organizationId,
      });
      applySession(session);
      return session.user;
    },
    [applySession, env.apiBaseUrl],
  );

  const register = useCallback(
    async (email: string, fullName: string, password: string) => {
      const session = await registerUser(env.apiBaseUrl, {
        email,
        fullName,
        password,
      });
      applySession(session);
      return session.user;
    },
    [applySession, env.apiBaseUrl],
  );

  const logout = useCallback(async () => {
    try {
      await logoutSession(env.apiBaseUrl);
    } finally {
      setAccessToken(null);
      setUser(null);
      setStatus("unauthenticated");
    }
  }, [env.apiBaseUrl]);

  const selectOrganization = useCallback(
    async (organizationId: string) => {
      if (!accessToken) {
        throw new Error("Not authenticated");
      }
      const session = await switchOrganization(
        env.apiBaseUrl,
        accessToken,
        organizationId,
      );
      applySession(session);
      return session.user;
    },
    [accessToken, applySession, env.apiBaseUrl],
  );

  const reloadSession = useCallback(async () => {
    if (!accessToken) {
      return;
    }
    const freshUser = await fetchMe(
      env.apiBaseUrl,
      accessToken,
      user?.activeOrganizationId ?? null,
    );
    setUser(freshUser);
  }, [accessToken, env.apiBaseUrl, user?.activeOrganizationId]);

  const hasCapability = useCallback(
    (capabilityCode: string) => {
      return Boolean(user?.capabilities.includes(capabilityCode));
    },
    [user?.capabilities],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      accessToken,
      user,
      apiBaseUrl: env.apiBaseUrl,
      applySession,
      login,
      register,
      logout,
      selectOrganization,
      reloadSession,
      hasCapability,
    }),
    [
      status,
      accessToken,
      user,
      env.apiBaseUrl,
      applySession,
      login,
      register,
      logout,
      selectOrganization,
      reloadSession,
      hasCapability,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used inside AuthProvider");
  }
  return ctx;
}
