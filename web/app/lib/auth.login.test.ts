import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// login() must never leave a check-sso running while the browser navigates to the
// sign-in page: its answer can replace that page's AUTH_SESSION_ID cookie, and the
// password submit then fails with "Your login attempt timed out".
const kc = vi.hoisted(() => {
  const instances: Array<{ init: ReturnType<typeof vi.fn>; login: ReturnType<typeof vi.fn> }> = [];
  const pending: Array<(authenticated: boolean) => void> = [];
  const state = { holdInit: false };
  class KeycloakMock {
    authenticated = false;
    init = vi.fn((_options?: Record<string, unknown>) =>
      state.holdInit ? new Promise<boolean>((resolve) => pending.push(resolve)) : Promise.resolve(false)
    );
    login = vi.fn(() => Promise.resolve());
    constructor() {
      instances.push(this);
    }
  }
  return { instances, pending, state, KeycloakMock };
});

vi.mock("keycloak-js", () => ({ default: kc.KeycloakMock }));

async function freshAuth() {
  vi.resetModules();
  return (await import("./auth")).auth;
}

beforeEach(() => {
  kc.instances.length = 0;
  kc.pending.length = 0;
  kc.state.holdInit = false;
});

afterEach(() => {
  vi.useRealTimers();
});

describe("auth.login() and check-sso", () => {
  it("redirects without starting a session check when none is running", async () => {
    const auth = await freshAuth();
    await auth.login({ loginHint: "a@example.com" });

    const [client] = kc.instances;
    expect(client.init.mock.calls).toEqual([[{ pkceMethod: "S256", checkLoginIframe: false }]]);
    expect(client.login).toHaveBeenCalledWith(expect.objectContaining({ loginHint: "a@example.com" }));
  });

  it("initialises once for repeated clicks", async () => {
    const auth = await freshAuth();
    await Promise.all([auth.login(), auth.login()]);

    expect(kc.instances).toHaveLength(1);
    expect(kc.instances[0].init).toHaveBeenCalledTimes(1);
  });

  it("waits for a session check that is already running before redirecting", async () => {
    const auth = await freshAuth();
    kc.state.holdInit = true;
    const checking = auth.init();
    await vi.waitFor(() => expect(kc.pending).toHaveLength(1));
    vi.useFakeTimers();
    const redirecting = auth.login();

    await vi.advanceTimersByTimeAsync(3000);
    expect(kc.instances[0].login).not.toHaveBeenCalled();

    kc.pending[0](false);
    await Promise.all([checking, redirecting]);
    expect(kc.instances[0].login).toHaveBeenCalledTimes(1);
  });

  it("still redirects when the running check never settles", async () => {
    const auth = await freshAuth();
    kc.state.holdInit = true;
    void auth.init();
    await vi.waitFor(() => expect(kc.pending).toHaveLength(1));
    vi.useFakeTimers();
    const redirecting = auth.login();

    await vi.advanceTimersByTimeAsync(5000);
    await redirecting;
    expect(kc.instances[0].login).toHaveBeenCalledTimes(1);
  });

  it("gives a later init() a fresh instance so it still checks for a session", async () => {
    const auth = await freshAuth();
    await auth.login();
    await auth.init();

    expect(kc.instances).toHaveLength(2);
    expect(kc.instances[1].init).toHaveBeenCalledWith(expect.objectContaining({ onLoad: "check-sso" }));
  });
});
