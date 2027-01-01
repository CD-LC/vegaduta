"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { AlertCircle, Loader2 } from "lucide-react";
import { api } from "../lib/api";
import type { UseCase } from "../lib/api/useCases";
import { useTranslations } from "../lib/i18n";
import AppShell from "../components/AppShell";
import PageHeader from "../components/ax/PageHeader";
import { Alert, AlertDescription } from "../components/ui/alert";
import { Button } from "../components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../components/ui/card";
import { Select } from "../components/ui/select";

/**
 * /use-cases - install a ready-made use case (agents, sample documents, workflow) and run it with
 * sample data. The pack text comes from the server.
 */
export default function UseCasesPage() {
  const t = useTranslations("useCases");
  const router = useRouter();
  const [useCases, setUseCases] = useState<UseCase[] | null>(null);
  const [workflowIds, setWorkflowIds] = useState<Record<string, string>>({});
  const [samples, setSamples] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loadFailed, setLoadFailed] = useState(false);

  useEffect(() => {
    let live = true;
    api
      .listUseCases()
      .then((res) => {
        if (!live) return;
        setUseCases(res.useCases);
        const installed = res.useCases.flatMap((u) => (u.installedWorkflowId ? [[u.id, u.installedWorkflowId]] : []));
        setWorkflowIds((w) => ({ ...Object.fromEntries(installed), ...w }));
      })
      .catch(() => live && setLoadFailed(true));
    return () => {
      live = false;
    };
  }, []);

  const fail = (err: unknown) => {
    const message = (err as { message?: string } | null)?.message;
    setError(message || t("errAction"));
  };

  const install = async (id: string) => {
    setBusy(id);
    setError(null);
    try {
      const res = await api.installUseCase(id);
      setWorkflowIds((w) => ({ ...w, [id]: res.workflowId }));
    } catch (err) {
      fail(err);
    }
    setBusy(null);
  };

  const run = async (useCase: UseCase) => {
    const workflowId = workflowIds[useCase.id];
    const sample = useCase.samples.find((s) => s.id === samples[useCase.id]) || useCase.samples[0];
    setBusy(useCase.id);
    setError(null);
    try {
      const res = await api.runWorkflow(workflowId, sample.input, "", crypto.randomUUID(), true);
      // Stay busy while the route changes so a second click cannot start a second run.
      router.push(`/workflows/${workflowId}/runs/${res.id}`);
      return;
    } catch (err) {
      fail(err);
    }
    setBusy(null);
  };

  return (
    <AppShell eyebrow={t("eyebrow")}>
      <PageHeader title={t("title")} subtitle={t("subtitle")} />

      <div className="mb-4 flex flex-wrap gap-4 text-sm">
        <Link href="/workflows/templates" className="font-medium text-primary underline-offset-4 hover:underline">
          {t("listedAs")}
        </Link>
        <Link href="/admin/approvals" className="font-medium text-primary underline-offset-4 hover:underline">
          {t("approvals")}
        </Link>
      </div>

      {(error || loadFailed) && (
        <Alert variant="destructive" className="mb-4">
          <AlertCircle aria-hidden="true" />
          <AlertDescription>{error || t("errLoad")}</AlertDescription>
        </Alert>
      )}

      {!useCases && !loadFailed && (
        <p role="status" className="text-sm text-muted-foreground">
          {t("loading")}
        </p>
      )}

      <div className="grid gap-4 lg:grid-cols-2">
        {useCases?.map((useCase) => {
          const workflowId = workflowIds[useCase.id];
          const chosen = useCase.samples.find((s) => s.id === samples[useCase.id]) || useCase.samples[0];
          return (
            <Card key={useCase.id} data-testid={`use-case-${useCase.id}`}>
              <CardHeader>
                <CardTitle>{useCase.title}</CardTitle>
                <CardDescription>{useCase.summary}</CardDescription>
              </CardHeader>
              <CardContent className="space-y-3">
                <p className="text-xs text-muted-foreground">{useCase.disclaimer}</p>
                {!workflowId ? (
                  <Button type="button" onClick={() => install(useCase.id)} disabled={busy !== null}>
                    {busy === useCase.id && <Loader2 className="animate-spin" aria-hidden="true" />}
                    {busy === useCase.id ? t("installing") : t("install")}
                  </Button>
                ) : (
                  <>
                    <p role="status" className="text-sm">
                      {t("installed")}{" "}
                      <Link
                        href={`/workflows/${workflowId}`}
                        className="font-medium text-primary underline-offset-4 hover:underline"
                      >
                        {t("openWorkflow")}
                      </Link>
                    </p>
                    <div className="space-y-1 text-sm">
                      <span className="font-medium">{t("sampleLabel")}</span>
                      <Select
                        aria-label={t("sampleLabel")}
                        value={chosen.id}
                        options={useCase.samples.map((s) => ({ value: s.id, label: s.label }))}
                        onValueChange={(v) => setSamples((s) => ({ ...s, [useCase.id]: v }))}
                      />
                    </div>
                    <pre className="max-h-40 overflow-auto whitespace-pre-wrap rounded-md bg-muted p-3 text-xs">
                      {chosen.input}
                    </pre>
                    <Button type="button" onClick={() => run(useCase)} disabled={busy !== null}>
                      {busy === useCase.id && <Loader2 className="animate-spin" aria-hidden="true" />}
                      {busy === useCase.id ? t("running") : t("run")}
                    </Button>
                  </>
                )}
              </CardContent>
            </Card>
          );
        })}
      </div>
    </AppShell>
  );
}
