import { apiFetch, toJson, jsonBody } from "./core";

// Ready-made use cases (UseCaseController, core/templates, routes under /api/use-cases). Installing
// creates agents, sample documents and an active workflow in the caller's workspace.

export type UseCaseSample = { id: string; label: string; input: string };

export type UseCase = {
  id: string;
  title: string;
  summary: string;
  disclaimer: string;
  samples: UseCaseSample[];
  installedWorkflowId?: string | null;
};

export type UseCaseInstall = { workflowId: string; alreadyInstalled: boolean };

export const useCasesApi = {
  listUseCases: (): Promise<{ useCases: UseCase[] }> =>
    apiFetch("/api/use-cases").then(toJson) as Promise<{ useCases: UseCase[] }>,
  installUseCase: (id: string): Promise<UseCaseInstall> =>
    apiFetch(`/api/use-cases/${encodeURIComponent(id)}/install`, { method: "POST", ...jsonBody({}) }).then(
      toJson
    ) as Promise<UseCaseInstall>,
};
