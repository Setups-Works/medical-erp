"use client";

import { toast } from "sonner";
import type { VaultStatus } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataTable, formatDate, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDataProtection, useRotateKeys } from "../queries";

/** Which sensitive fields are sealed, under which key, how many rows are behind, when the keys were last rotated, and Rotate now. People without permission see PAN masked. */
export function DataProtectionPanel() {
  const status = useDataProtection();
  const rotate = useRotateKeys();
  const d = status.data;
  const columns: TableColumn<VaultStatus>[] = [
    { key: "label", header: "What", cell: (v) => v.label },
    { key: "ready", header: "Sealed with a key", cell: (v) => <Badge tint={v.ready ? "green" : "amber"}>{v.ready ? `Yes (${v.activeKeyId})` : "No key set"}</Badge> },
    { key: "behind", header: "Not under the active key", numeric: true, cell: (v) => v.behind },
  ];
  if (status.isError) return <Callout tone="critical">{problemMessage(status.error, "Couldn’t load the data protection.")}</Callout>;
  return (
    <div className="flex flex-col gap-4" data-testid="sp-data">
      <Callout tone="info">Bank account numbers, patient data and the PAN of customers and suppliers are sealed with keys kept apart from the data. A person without permission sees PAN as XXXXXX234F in screens. A company&rsquo;s own PAN is only masked: it is part of its public GSTIN.</Callout>
      {d?.due && <Callout tone="warning" data-testid="sp-rotation-due">Keys are due to be rotated: some rows are not under the active key, or it has been a year. Rotate now to bring them up to date.</Callout>}
      <DataTable label="Protected fields" rows={d?.vaults ?? []} getKey={(v) => v.vault ?? ""} columns={columns} loading={status.isPending} emptyTitle="Nothing is protected." data-testid="sp-vaults" />
      <Card className="flex flex-wrap items-center justify-between gap-3 p-4">
        <p className="text-[13px] text-ink-2">{d?.lastRotation ? `Last rotated ${formatDate(d.lastRotation.slice(0, 10))}.` : "Never rotated."} Rotate at least every {d?.intervalDays ?? 365} days, and whenever a key is retired.</p>
        {d?.canRotate && <Button loading={rotate.isPending} onClick={() => rotate.mutate(undefined, { onSuccess: (r) => (r.failed ? toast.error("Some fields could not be moved. See the history.") : toast.success(`${r.rowsMoved} ${r.rowsMoved === 1 ? "row" : "rows"} moved under the active keys.`)), onError: (e) => toast.error(problemMessage(e, "Couldn’t rotate the keys.")) })} data-testid="sp-rotate">Rotate keys now</Button>}
      </Card>
      <h2 className="text-[13px] font-medium text-ink">Rotation history</h2>
      <ul className="flex flex-col gap-1 text-[13px] text-ink-2" data-testid="sp-history">
        {(d?.history ?? []).length === 0 && <li className="text-ink-3">No rotation yet.</li>}
        {(d?.history ?? []).map((h) => <li key={h.id}>{formatDate((h.at ?? "").slice(0, 10))} · {h.vault} · {h.rowsMoved} moved · {h.status === "DONE" ? "done" : `failed: ${h.message}`}{h.by ? ` · ${h.by}` : ""}</li>)}
      </ul>
    </div>
  );
}
