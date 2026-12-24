"use client";

import { useState } from "react";
import type { FirmView } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, PageHeader, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useFirmOptions, useFirms, useSetFirmActive } from "../queries";
import { FirmForm } from "./FirmForm";

/**
 * Firms (/admin/firms, PLT-02): the companies of one business, each with its own GSTIN, state, books and edition.
 * Add a firm, change one, switch one off (never deleted; the main firm and a firm with branches stay on). Needs
 * tenancy.firm.view to look and tenancy.firm.manage to change (the business owner); the API checks every call.
 */
export function FirmsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("tenancy.firm.view");
  const canManage = permissions.has("tenancy.firm.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const firms = useFirms(canView);
  const options = useFirmOptions(canView);
  const setActive = useSetFirmActive();
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const list = firms.data?.items ?? [];
  const editing = list.find((f) => f.id === editingId);

  const header = (
    <PageHeader
      eyebrow="Administration"
      title="Firms"
      description="The companies billed from your counters, each with its own GSTIN and books."
      className="mb-0"
      actions={canManage && <Button onClick={() => setAdding(true)} disabled={!options.data} data-testid="add-firm">Add firm</Button>}
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to firms. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const toggle = async (f: FirmView) => {
    setActionError(null);
    try {
      await setActive.mutateAsync({ id: f.id ?? "", active: !f.active, version: f.version ?? 0 });
    } catch (e) {
      setActionError(problemMessage(e, "Couldn't change the firm."));
    }
  };

  return (
    <div className="flex flex-col gap-4">
      {header}
      <FormSheet open={adding && !!options.data} title="Add firm" onClose={() => setAdding(false)}>
        {options.data && <FirmForm options={options.data} onDone={() => setAdding(false)} />}
      </FormSheet>
      <FormSheet open={editing !== undefined && !!options.data} title="Edit firm" onClose={() => setEditingId(null)}>
        {options.data && editing && <FirmForm firm={editing} options={options.data} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {actionError && <Callout tone="critical">{actionError}</Callout>}
      {firms.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([firms.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(firms.error ?? options.error, "Couldn't load the firms.")}
        </Callout>
      ) : firms.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title="No firms yet." action={<p className="max-w-sm text-[12.5px] text-ink-3">The main firm is created when the business is set up.</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="firm-list">
          {list.map((f) => (
            <li key={f.id} className="px-4 py-3" data-testid="firm-row">
              <FirmRow firm={f} canManage={canManage} busy={setActive.isPending} onEdit={() => setEditingId(f.id ?? null)} onToggle={() => void toggle(f)} />
            </li>
          ))}
        </ul>
      )}
      <p className="max-w-[640px] text-[12.5px] text-ink-3">
        The edition decides which menus people see: retail, wholesale or both. A firm&rsquo;s GSTIN can&rsquo;t change once saved: add a new firm for a new registration.
      </p>
    </div>
  );
}

function FirmRow({ firm, canManage, busy, onEdit, onToggle }: { firm: FirmView; canManage: boolean; busy: boolean; onEdit: () => void; onToggle: () => void }) {
  const dim = firm.active ? "text-ink" : "text-ink-3";
  const name = firm.tradeName || firm.legalName;
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-2">
      <span className="flex min-w-0 flex-1 basis-64 flex-col gap-0.5">
        <span className={`flex flex-wrap items-center gap-2 text-[13.5px] font-medium ${dim}`}>
          {name}
          {firm.primary && <Badge tint="blue">Main firm</Badge>}
          {!firm.active && <Badge tint="slate">Switched off</Badge>}
        </span>
        <span className="text-[12.5px] text-ink-3">
          {firm.legalName !== name && <>{firm.legalName} · </>}
          {firm.gstin ? <span className="font-mono">{firm.gstin}</span> : firm.registrationTypeLabel} · {firm.stateName}
        </span>
        <span className="text-[12.5px] text-ink-3">
          {firm.editionLabel} · {firm.branchCount} {firm.branchCount === 1 ? "branch" : "branches"}
          {firm.financialYear && <> · Books {firm.financialYear}</>}
        </span>
      </span>
      {canManage && (
        <span className="ml-auto flex items-center gap-1">
          <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${name}`}>
            Edit
          </Button>
          {!firm.primary && (
            <Button variant="ghost" size="sm" onClick={onToggle} disabled={busy} aria-label={`${firm.active ? "Switch off" : "Switch on"} ${name}`}>
              {firm.active ? "Switch off" : "Switch on"}
            </Button>
          )}
        </span>
      )}
    </div>
  );
}
