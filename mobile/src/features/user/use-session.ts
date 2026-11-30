import { useSessionStore } from "./session-store";
import { logout } from "./user-api";

export async function signOut() {
  try {
    await logout();
  } catch {
    // no network shouldnt block local logout
  }

  await useSessionStore.getState().clearLocal();
}

export function useSession() {
  const token = useSessionStore((state) => state.token);
  const signIn = useSessionStore((state) => state.signIn);
  return { token, signIn, signOut };
}
