import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";

const mode = vi.hoisted(() => ({ free: false }));
vi.mock("../lib/freeMode", () => ({
  get FREE_MODE(): boolean {
    return mode.free;
  },
}));
vi.mock("../components/signup/SocialLoginRow", () => ({ default: (): null => null }));

import { IntroStep } from "./IntroStep";

afterEach(cleanup);

describe("IntroStep 24-hour edit-window note", () => {
  it("warns about it when the Free plan applies", () => {
    mode.free = false;
    render(<IntroStep onContinue={() => {}} />);
    expect(screen.getByText(/read-only 24 hours after you create it/)).toBeInTheDocument();
  });

  it("does not warn in free mode, where nothing is locked", () => {
    mode.free = true;
    render(<IntroStep onContinue={() => {}} />);
    expect(screen.queryByText(/read-only 24 hours/)).toBeNull();
  });
});
