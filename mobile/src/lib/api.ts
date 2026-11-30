import { getToken } from "@/features/user/user-session";
import { API_URL } from "./config";
import { isJwtExpired } from "@/features/user/jwt";
import { useSessionStore } from "@/features/user/session-store";

type Options = {
  method?: string;
  body?: unknown;
  signal?: AbortSignal;
  ignoreUnauthorized?: boolean;
};

export async function apiFetch(
  path: string,
  { method = "GET", body, signal, ignoreUnauthorized = false }: Options = {},
) {
  const headers: Record<string, string> = {};

  const token = await getToken();
  const hadToken = token !== null;

  if (token && !isJwtExpired(token))
    headers["Authorization"] = `Bearer ${token}`;

  if (body !== undefined) headers["Content-Type"] = "application/json";

  const response = await fetch(`${API_URL}${path}`, {
    method,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
    credentials: "omit",
    signal,
  });

  if (response.status === 401 && hadToken && !ignoreUnauthorized) {
    await useSessionStore.getState().clearLocal();
  }

  return response;
}
