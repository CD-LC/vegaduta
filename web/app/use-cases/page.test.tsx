// /use-cases: nothing runs until the pack is installed and the person presses Run.
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import en from "../../messages/en.json";

const api = vi.hoisted(() => ({ listUseCases: vi.fn(), installUseCase: vi.fn(), runWorkflow: vi.fn() }));
const router = vi.hoisted(() => ({ push: vi.fn() }));
vi.mock("../lib/api", () => ({ api }));
vi.mock("next/navigation", () => ({ useRouter: () => router, usePathname: () => "/use-cases" }));
vi.mock("../components/AppShell", () => ({
  default: ({ children }: { children?: ReactNode }) => <div>{children}</div>,
}));
vi.mock("../lib/i18n", () => ({
  useTranslations: () => (key: string) => (en.useCases as Record<string, string>)[key] ?? key,
}));

import { pickOption } from "../components/ui/test-select";
import UseCasesPage from "./page";

beforeEach(() => {
  api.listUseCases.mockResolvedValue({
    useCases: [
      {
        id: "incident-triage",
        title: "DevOps incident triage",
        summary: "s",
        disclaimer: "Fictional sample.",
        samples: [
          { id: "a", label: "First", input: "log A" },
          { id: "b", label: "Second", input: "log B" },
        ],
      },
    ],
  });
  api.installUseCase.mockResolvedValue({ workflowId: "wf-1", alreadyInstalled: false });
  api.runWorkflow.mockResolvedValue({ id: "run-1" });
});
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("/use-cases", () => {
  it("installs, then runs the chosen sample and opens the run", async () => {
    render(<UseCasesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Install" }));
    await screen.findByRole("button", { name: "Run with this sample" });
    expect(api.runWorkflow).not.toHaveBeenCalled();

    pickOption("Sample data", "Second");
    fireEvent.click(screen.getByRole("button", { name: "Run with this sample" }));

    await waitFor(() => expect(router.push).toHaveBeenCalledWith("/workflows/wf-1/runs/run-1"));
    expect(api.runWorkflow).toHaveBeenCalledWith("wf-1", "log B", "", expect.any(String), true);
  });

  it("offers to run, not install, a pack that is already installed", async () => {
    const { useCases } = await api.listUseCases();
    api.listUseCases.mockResolvedValue({ useCases: [{ ...useCases[0], installedWorkflowId: "wf-9" }] });
    render(<UseCasesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Run with this sample" }));
    await waitFor(() => expect(router.push).toHaveBeenCalledWith("/workflows/wf-9/runs/run-1"));
    expect(screen.queryByRole("button", { name: "Install" })).toBeNull();
    expect(api.installUseCase).not.toHaveBeenCalled();
  });

  it("says why an install failed", async () => {
    api.installUseCase.mockRejectedValue(new Error("Your plan allows up to 3 agents."));
    render(<UseCasesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Install" }));
    expect(await screen.findByText("Your plan allows up to 3 agents.")).toBeTruthy();
  });
});
