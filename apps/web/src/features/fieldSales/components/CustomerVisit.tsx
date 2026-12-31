"use client";

import { useEffect, useState } from "react";
import type { FieldMe } from "@marunthagam/api-client";
import { Button, Callout, Card, PageHeader, Segmented, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { SetupNotice } from "@/components/SetupFix";
import { setOfflineWorkOpen } from "@/lib/offlinePage";
import { problemMessage } from "@/lib/problem";
import { useStoredBranch } from "@/stores/activeBranch";
import { workBranch } from "../branch";
import { useFieldSheet } from "../queries";
import { FieldOrderForm } from "./FieldOrderForm";
import { NoOrderForm } from "./NoOrderForm";

/** At the shop: what they owe and may still take on credit, then an order or how the visit ended. */
export function CustomerVisit({ customer, me, onClose }: { customer: { id: string; name: string }; me: FieldMe; onClose: () => void }) {
  const stored = useStoredBranch();
  const branches = me.branches ?? [];
  const [branchId, setBranchId] = useState(() => workBranch(me, stored));
  const [mode, setMode] = useState("ORDER");
  const sheet = useFieldSheet(customer.id, branchId, Boolean(branchId));
  const s = sheet.data?.data;
  useEffect(() => {
    setOfflineWorkOpen(true);
    return () => setOfflineWorkOpen(false);
  }, []);
  const figures = [
    { label: "Credit left", value: s && (s.available ? formatMoney(s.available) : "No limit") },
    { label: "They owe", value: s?.outstanding && formatMoney(s.outstanding) },
    { label: "Overdue", value: s?.overdue && formatMoney(s.overdue) },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="field-visit">
      <PageHeader
        eyebrow="Visit"
        title={customer.name}
        description={[s?.route, s?.phone].filter(Boolean).join(" · ") || undefined}
        actions={
          <Button variant="outline" onClick={onClose}>
            Back to my day
          </Button>
        }
      />
      {branches.length === 0 && <SetupNotice need="staff-access">You are not assigned to a branch yet.</SetupNotice>}
      {sheet.isError && (
        <Callout
          tone="warning"
          action={
            <Button variant="outline" size="sm" onClick={() => void sheet.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(sheet.error, "Their credit and prices aren't on this phone. You can still take an order; it is priced when it is sent.")}
        </Callout>
      )}
      {sheet.data?.saved && <Callout>From the day saved on this phone. Rates and credit may have changed since.</Callout>}
      {!sheet.isError && (
        <div className="grid grid-cols-3 gap-2 sm:max-w-xl sm:gap-3" data-testid="field-credit">
          {figures.map((f) => (
            <Card key={f.label} className="p-3">
              <p className="text-[12px] text-ink-3">{f.label}</p>
              {f.value ? <p className="mt-1 font-mono text-[14px] tabular-nums text-ink sm:text-[17px]">{f.value}</p> : <Skeleton className="mt-1 h-5 w-16" />}
            </Card>
          ))}
        </div>
      )}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Segmented
          aria-label="How the visit went"
          value={mode}
          onValueChange={setMode}
          options={[
            { value: "ORDER", label: "Take an order" },
            { value: "NONE", label: "No order" },
          ]}
        />
        {branches.length > 1 && <Select aria-label="Branch" value={branchId} onValueChange={setBranchId} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />}
      </div>
      {/* Kept mounted, so looking at the other choice doesn't lose what was typed. */}
      <div hidden={mode !== "ORDER"}>
        <FieldOrderForm key={branchId} customer={customer} branchId={branchId} sheet={s} maxLines={me.maxLines ?? 0} onSaved={onClose} />
      </div>
      {mode === "NONE" && <NoOrderForm customer={customer} branchId={branchId} outcomes={me.outcomes ?? []} onSaved={onClose} />}
    </div>
  );
}
