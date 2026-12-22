"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CloneKindResult, ClonePreviewKind, CloneRun } from "@meno/api-client";
import { Badge, Button, Callout, Card, Checkbox, DataList, Field, Pagination, ReportPage, Select, Skeleton, formatCount, formatDate, type DataColumn } from "@meno/ui";
import { branchCloneForm } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCloneBranch, useCloneHistory, useCloneOptions, useClonePreview } from "../queries";

const ACTION: Record<string, { label: string; tint: "green" | "amber" | "slate" | "blue" }> = {
  COPY: { label: "Will copy", tint: "green" },
  ADD: { label: "Will add", tint: "blue" },
  SKIP: { label: "Left out", tint: "amber" },
  NOTHING: { label: "Nothing to copy", tint: "slate" },
};

/**
 * Clone set-up (/admin/clone; PLT-31): pick a branch to copy from and one to copy to, see what would be copied, added or left out, choose the kinds and clone. Nothing is ever overwritten. Settings, print templates, roles
 * and the masters are the business's own and already shared by every branch, so they are listed as shared, not copied. Needs tenancy.clone.view; cloning needs tenancy.clone.manage.
 */
export function CloneScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("tenancy.clone.view");
  const canManage = permissions.has("tenancy.clone.manage");
  const options = useCloneOptions(canView);
  const [source, setSource] = useState("");
  const [target, setTarget] = useState("");
  const [chosen, setChosen] = useState<string[]>([]);
  const [page, setPage] = useState(0);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<CloneRun | null>(null);
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const preview = useClonePreview(source, target);
  const history = useCloneHistory(page, canView);
  const clone = useCloneBranch();
  const header = { eyebrow: "Administration", title: "Clone set-up", description: "Start a new branch with another branch's set-up." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this page. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const branchOptions = (options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: `${b.name} (${b.code}) · ${b.company}` }));
  const submit = () => {
    const check = branchCloneForm.safeParse({ sourceBranchId: source, targetBranchId: target, kinds: chosen });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    clone.mutate({ id: requestId, sourceBranchId: source, targetBranchId: target, kinds: chosen }, {
      onSuccess: (r) => { setResult(r); setRequestId(crypto.randomUUID()); toast.success("Cloned."); },
      onError: (e) => setError(problemMessage(e, "Couldn’t clone. Try again.")),
    });
  };
  const previewCols: DataColumn<ClonePreviewKind>[] = [
    { id: "pick", header: "", track: "44px", cell: (k) => (canManage ? <Checkbox aria-label={`Copy ${k.label}`} checked={chosen.includes(k.code ?? "")} onChange={(e) => setChosen((cur) => (e.target.checked ? [...cur, k.code ?? ""] : cur.filter((c) => c !== k.code)))} data-testid={`clone-kind-${k.code}`} /> : null) },
    { id: "label", header: "What", track: "minmax(0,1.6fr)", cell: (k) => <><span className="block font-medium text-ink">{k.label}</span><span className="block text-[12.5px] text-ink-3">{options.data?.kinds?.find((x) => x.code === k.code)?.description}</span></> },
    { id: "counts", header: "Source / new branch", track: "150px", cell: (k) => `${formatCount(k.inSource ?? 0)} / ${formatCount(k.inTarget ?? 0)}` },
    { id: "action", header: "", track: "minmax(0,1.2fr)", cell: (k) => <><Badge tint={ACTION[k.action ?? "NOTHING"]?.tint ?? "slate"}>{ACTION[k.action ?? "NOTHING"]?.label}</Badge>{k.reason && <span className="block text-[12.5px] text-ink-3">{k.reason}</span>}</> },
  ];
  const historyCols: DataColumn<CloneRun>[] = [
    { id: "when", header: "When", track: "110px", cell: (r) => formatDate((r.at ?? "").slice(0, 10)) },
    { id: "what", header: "Clone", track: "minmax(0,1.4fr)", cell: (r) => `${r.sourceName} → ${r.targetName}` },
    { id: "rows", header: "Rows copied", track: "110px", cell: (r) => formatCount(r.copied ?? 0) },
    { id: "by", header: "By", track: "minmax(0,1fr)", cell: (r) => r.by ?? "" },
  ];
  return (
    <ReportPage {...header}>
      {options.isError ? <Callout tone="critical">{problemMessage(options.error, "Couldn’t load this page.")}</Callout> : !options.data ? <Skeleton className="h-64" /> : (
        <div className="flex flex-col gap-6" data-testid="clone-page">
          <Callout tone="info">Already shared by every branch, so nothing to copy: {(options.data.alreadyShared ?? []).join(", ").toLowerCase()}.</Callout>
          {error && <Callout tone="critical" data-testid="clone-error">{error}</Callout>}
          <div className="grid max-w-2xl gap-3 sm:grid-cols-2">
            <Field label="Copy from" error={errors.sourceBranchId}><Select value={source || undefined} onValueChange={(v) => { setSource(v); setResult(null); }} options={branchOptions} placeholder="Choose a branch" /></Field>
            <Field label="Copy to" error={errors.targetBranchId}><Select value={target || undefined} onValueChange={(v) => { setTarget(v); setResult(null); }} options={branchOptions} placeholder="Choose a branch" /></Field>
          </div>
          {errors.kinds && <Callout tone="critical">{errors.kinds}</Callout>}
          {source && target && source !== target && (
            <DataList items={preview.data?.kinds ?? []} getKey={(k) => k.code ?? ""} columns={previewCols} loading={preview.isPending} emptyTitle="Nothing to show."
              stacked={(k) => (<><span className="flex items-center gap-2">{previewCols[0]?.cell(k)}<span className="font-medium">{k.label}</span></span><span className="text-[12.5px] text-ink-3">{k.inSource} in the source, {k.inTarget} in the new branch</span>{previewCols[3]?.cell(k)}</>)} data-testid="clone-preview" />
          )}
          {canManage && <div><Button onClick={submit} loading={clone.isPending} disabled={!source || !target} data-testid="clone-run">Clone set-up</Button></div>}
          {result && (
            <Card className="flex flex-col gap-2 p-4" data-testid="clone-result">
              <h2 className="text-[13px] font-medium text-ink">Cloned {result.sourceName} to {result.targetName}: {formatCount(result.copied ?? 0)} rows</h2>
              <ul className="flex flex-col gap-1 text-[13px] text-ink-2">
                {(result.results ?? []).map((r: CloneKindResult) => <li key={r.code}>{r.label}: {formatCount(r.copied ?? 0)} copied{r.note ? ` · ${r.note}` : ""}</li>)}
              </ul>
            </Card>
          )}
          <section className="flex flex-col gap-3" aria-labelledby="clone-history">
            <h2 id="clone-history" className="text-[13px] font-medium text-ink">Earlier clones</h2>
            <DataList items={history.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={historyCols} loading={history.isPending} emptyTitle="Nothing has been cloned yet."
              stacked={(r) => (<><span className="font-medium">{r.sourceName} → {r.targetName}</span><span className="text-[12.5px] text-ink-3">{formatDate((r.at ?? "").slice(0, 10))} · {r.copied} rows · {r.by}</span></>)} data-testid="clone-history" />
            <Pagination page={page} size={10} totalItems={history.data?.totalItems ?? 0} totalPages={history.data?.totalPages ?? 0} onPageChange={setPage} busy={history.isFetching} noun="clones" />
          </section>
        </div>
      )}
    </ReportPage>
  );
}
