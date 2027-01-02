import { cleanup, render, screen } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const session = vi.hoisted(() => ({
  username: null as string | null,
  sessionPending: false,
  hint: false,
  localAuth: false,
}));

vi.mock("../components/AuthProvider", () => ({
  useAuth: () => ({ username: session.username, sessionPending: session.sessionPending }),
}));
vi.mock("../lib/auth", () => ({ auth: { hasAuthedHint: () => session.hint } }));
vi.mock("../lib/authMode", () => ({ isLocalAuth: () => session.localAuth }));
vi.mock("../components/AppShell", () => ({
  default: ({ children }: { children?: ReactNode }) => <div data-testid="console-shell">{children}</div>,
}));
vi.mock("../components/oss-landing/OssChrome", () => ({
  OssHeader: () => <div data-testid="public-header" />,
  OssFooter: () => <div data-testid="public-footer" />,
}));
vi.mock("../components/TourProvider", () => ({ useTour: () => ({ replayTour: vi.fn() }) }));

import en from "../../messages/en.json";
import HelpPage from "./page";

const frame = () => ({
  console: screen.queryByTestId("console-shell") !== null,
  public: screen.queryByTestId("public-header") !== null,
  tour: screen.queryByRole("button", { name: en.helpPrimer.tourCta }) !== null,
});
const CONSOLE = { console: true, public: false, tour: true };
const PUBLIC = { console: false, public: true, tour: false };

beforeEach(() => Object.assign(session, { username: null, sessionPending: false, hint: false, localAuth: false }));
afterEach(cleanup);

describe("/help frame", () => {
  it("shows a signed-out visitor the public header, not the console", () => {
    render(<HelpPage />);
    expect(frame()).toEqual(PUBLIC);
    // The intro line points at the console's tour button.
    expect(screen.queryByText(en.helpPage.introHint)).toBeNull();
  });

  it("shows a signed-in user the console", () => {
    session.username = "asha";
    render(<HelpPage />);
    expect(frame()).toEqual(CONSOLE);
  });

  it("keeps the console for a returning user while sign-in is still being checked", () => {
    Object.assign(session, { sessionPending: true, hint: true });
    render(<HelpPage />);
    expect(frame()).toEqual(CONSOLE);
  });

  it("does not trust an old hint once sign-in has answered", () => {
    session.hint = true;
    render(<HelpPage />);
    expect(frame()).toEqual(PUBLIC);
  });

  it("keeps the console on a personal install, which has no public site", () => {
    session.localAuth = true;
    render(<HelpPage />);
    expect(frame()).toEqual(CONSOLE);
  });
});
