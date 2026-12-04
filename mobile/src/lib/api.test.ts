import { getToken } from "@/features/user/user-session";
import { isJwtExpired } from "@/features/user/jwt";
import { apiFetch } from "./api";
import { API_URL } from "./config";

const mockClearLocal = jest.fn();

jest.mock("@/features/user/user-session", () => ({
  getToken: jest.fn(),
}));

jest.mock("@/features/user/jwt", () => ({
  isJwtExpired: jest.fn(),
}));

jest.mock("@/features/user/session-store", () => ({
  useSessionStore: {
    getState: () => ({ clearLocal: mockClearLocal }),
  },
}));

const getTokenMock = jest.mocked(getToken);
const isJwtExpiredMock = jest.mocked(isJwtExpired);
let fetchMock: jest.SpiedFunction<typeof fetch>;

function respondWith(status: number) {
  fetchMock.mockResolvedValue({ status } as Response);
}

function sentRequest() {
  expect(fetchMock).toHaveBeenCalledTimes(1);
  const [url, init] = fetchMock.mock.calls[0];
  return { url, headers: init?.headers };
}

beforeEach(() => {
  fetchMock = jest.spyOn(globalThis, "fetch");
});

afterEach(() => {
  fetchMock.mockRestore();
  mockClearLocal.mockClear();
  getTokenMock.mockReset();
  isJwtExpiredMock.mockReset();
});

describe("apiFetch", () => {
  it("without a token: sends no Authorization header, and a 401 does not clear the session", async () => {
    getTokenMock.mockResolvedValue(null);
    respondWith(401);

    await apiFetch("/me");

    const { url, headers } = sentRequest();
    expect(url).toBe(`${API_URL}/me`);
    expect(headers).not.toHaveProperty("Authorization");
    expect(mockClearLocal).not.toHaveBeenCalled();
  });

  it("with a valid token: sends Authorization: Bearer <token>", async () => {
    getTokenMock.mockResolvedValue("abc123");
    isJwtExpiredMock.mockReturnValue(false);
    respondWith(200);

    await apiFetch("/me");

    const { url, headers } = sentRequest();
    expect(url).toBe(`${API_URL}/me`);
    expect(headers).toMatchObject({ Authorization: "Bearer abc123" });
    expect(mockClearLocal).not.toHaveBeenCalled();
  });

  it("with a token and a 401: clears the session exactly once", async () => {
    getTokenMock.mockResolvedValue("abc123");
    isJwtExpiredMock.mockReturnValue(false);
    respondWith(401);

    await apiFetch("/me");

    expect(mockClearLocal).toHaveBeenCalledTimes(1);
  });

  it("with an expired token and a 401: sends no header, but the session is still cleared", async () => {
    getTokenMock.mockResolvedValue("abc123");
    isJwtExpiredMock.mockReturnValue(true);
    respondWith(401);

    await apiFetch("/me");

    const { headers } = sentRequest();
    expect(isJwtExpiredMock).toHaveBeenCalledWith("abc123");
    expect(headers).not.toHaveProperty("Authorization");
    expect(mockClearLocal).toHaveBeenCalledTimes(1);
  });

  it("login/logout with ignoreUnauthorized: a 401 does not clear the session", async () => {
    getTokenMock.mockResolvedValue("abc123");
    isJwtExpiredMock.mockReturnValue(false);
    respondWith(401);

    await apiFetch("/auth/login", { method: "POST", ignoreUnauthorized: true });

    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(mockClearLocal).not.toHaveBeenCalled();
  });
});
