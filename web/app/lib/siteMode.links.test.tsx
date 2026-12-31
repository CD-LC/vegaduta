import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { COMMERCIAL_ROUTE_PREFIXES, isServedHref } from "./siteMode";
import LegalPage from "../components/legal/LegalPage";
import { upgradeHrefFor } from "../components/UsageQuota";

afterEach(() => {
  cleanup();
  vi.unstubAllEnvs();
});

describe("links to commercial routes", () => {
  it("are dropped in oss mode, where proxy.js redirects them to the landing page", () => {
    vi.stubEnv("NEXT_PUBLIC_SITE_MODE", "oss");
    for (const route of COMMERCIAL_ROUTE_PREFIXES) expect(isServedHref(`${route}?a=1#b`)).toBe(false);
    expect(isServedHref("/compare/n8n-alternative-india")).toBe(false);
    expect(isServedHref("/comparisons")).toBe(true);
    expect(isServedHref("/docs")).toBe(true);
  });

  it("stay in classic mode", () => {
    vi.stubEnv("NEXT_PUBLIC_SITE_MODE", "classic");
    for (const route of COMMERCIAL_ROUTE_PREFIXES) expect(isServedHref(route)).toBe(true);
  });

  it("are left out of the policy footer in oss mode even when billing is on", () => {
    vi.stubEnv("NEXT_PUBLIC_SITE_MODE", "oss");
    vi.stubEnv("NEXT_PUBLIC_BILLING_ENABLED", "1");
    render(<LegalPage title="Contact" updated="today" intro="x" sections={[]} />);
    expect(screen.queryByRole("link", { name: "Pricing" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Refund & Cancellation" })).toBeNull();
    expect(screen.getByRole("link", { name: "Privacy Policy" })).toBeInTheDocument();
  });

  it("send an upgrade without billing rights to usage, not to the redirected plans page", () => {
    vi.stubEnv("NEXT_PUBLIC_SITE_MODE", "oss");
    expect(upgradeHrefFor(false)).toBe("/usage");
    expect(upgradeHrefFor(true)).toBe("/admin/billing");
    vi.stubEnv("NEXT_PUBLIC_SITE_MODE", "classic");
    expect(upgradeHrefFor(false)).toBe("/features");
  });
});
