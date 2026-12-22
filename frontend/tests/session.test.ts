import { beforeEach, expect, test, vi } from "vitest";

const user = { id: "u1", email: "a@b.c", displayName: "A", role: "RECEPTIONIST", hospitalId: "h1" };
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });
const authenticated = (accessToken: string, expiresIn = 900) => json(200, { accessToken, expiresIn, user });

/** Every test gets a fresh module, like a newly opened tab. */
async function openTab() {
  vi.resetModules();
  const session = await import("@/lib/auth/session");
  const { api, call } = await import("@/lib/api/client");
  return { ...session, api, call };
}

const fetchMock = vi.fn<(input: Request | string, init?: RequestInit) => Promise<Response>>();
const refreshes = () => fetchMock.mock.calls.filter(([input]) => String(input).endsWith("/auth/refresh")).length;

beforeEach(() => {
  fetchMock.mockReset();
  vi.stubGlobal("fetch", fetchMock);
  // jsdom has no Web Locks. This one runs one action at a time, across "tabs" too.
  let last: Promise<unknown> = Promise.resolve();
  vi.stubGlobal("navigator", {
    locks: { request: (_: string, action: () => Promise<unknown>) => (last = last.catch(() => undefined).then(action)) },
  });
});

test("parallel requests share one refresh", async () => {
  const tab = await openTab();
  const used: (string | null)[] = [];
  fetchMock.mockImplementation(async (input) => {
    if (typeof input === "string") {
      return authenticated("t1");
    }
    used.push(input.headers.get("Authorization"));
    return json(200, []);
  });
  await Promise.all([1, 2, 3].map(() => tab.call(tab.api.GET("/api/v1/doctors"))));
  expect(refreshes()).toBe(1);
  expect(used).toEqual(["Bearer t1", "Bearer t1", "Bearer t1"]);
});

test("a rejected token is refreshed once and the request, body included, is repeated", async () => {
  const tab = await openTab();
  const bodies: string[] = [];
  let token = 0;
  fetchMock.mockImplementation(async (input) => {
    if (typeof input === "string") {
      return authenticated(`t${++token}`);
    }
    bodies.push(await input.text());
    return input.headers.get("Authorization") === "Bearer t2" ? json(201, { id: "d" }) : json(401, {});
  });
  await tab.call(tab.api.POST("/api/v1/departments", { body: { name: "Cardiology" } }));
  expect(refreshes()).toBe(2);
  expect(bodies).toEqual(['{"name":"Cardiology"}', '{"name":"Cardiology"}']);
});

test("an ended session logs the user out without repeating the request", async () => {
  const tab = await openTab();
  fetchMock.mockImplementation(async () => json(401, {}));
  await expect(tab.call(tab.api.GET("/api/v1/doctors"))).rejects.toMatchObject({ status: 401 });
  expect(tab.sessionStore.get().status).toBe("anonymous");
  expect(refreshes()).toBe(1);
});

test("a server problem or lost connection during refresh does not log the user out", async () => {
  const tab = await openTab();
  fetchMock.mockResolvedValueOnce(json(503, {}));
  await expect(tab.refresh()).rejects.toMatchObject({ status: 503 });
  fetchMock.mockRejectedValueOnce(new TypeError("offline"));
  await expect(tab.refresh()).rejects.toMatchObject({ status: 0 });
  expect(tab.sessionStore.get().status).toBe("loading");
  fetchMock.mockResolvedValueOnce(authenticated("t1"));
  await tab.refresh();
  expect(tab.sessionStore.get().status).toBe("authenticated");
});

test("a token about to expire is replaced before it is used", async () => {
  const tab = await openTab();
  fetchMock.mockResolvedValueOnce(authenticated("old", 20)).mockResolvedValueOnce(authenticated("new"));
  await tab.login("a@b.c", "secret");
  expect(await tab.accessToken()).toBe("new");
});

test("logging out ends the session here even if the server can't be reached", async () => {
  const tab = await openTab();
  fetchMock.mockResolvedValueOnce(authenticated("t1")).mockRejectedValueOnce(new TypeError("offline"));
  await tab.login("a@b.c", "secret");
  await expect(tab.logout()).rejects.toMatchObject({ status: 0 });
  expect(tab.sessionStore.get().status).toBe("anonymous");
});
