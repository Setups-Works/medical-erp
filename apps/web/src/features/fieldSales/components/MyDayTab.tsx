"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { FieldMe } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, Segmented } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { useOnline } from "@/hooks/useOnline";
import { problemMessage } from "@/lib/problem";
import { useStoredBranch } from "@/stores/activeBranch";
import { useFieldDay, useSavedDay, useSaveDay, useWaitingVisits } from "../queries";
import { workBranch } from "../branch";

/** The customers to visit: those on today's routes first, everyone else one tap away. */
export function MyDayTab({ me, onVisit }: { me: FieldMe; onVisit: (customer: { id: string; name: string }) => void }) {
  const day = useFieldDay();
  const kept = useSavedDay();
  const waiting = useWaitingVisits();
  const { save, progress } = useSaveDay();
  const online = useOnline();
  const stored = useStoredBranch();
  const [show, setShow] = useState<string | null>(null);
  const customers = day.data?.data.customers ?? [];
  const today = customers.filter((c) => c.today);
  const view = show ?? (today.length ? "TODAY" : "ALL");
  const outcome = new Map((me.outcomes ?? []).map((o) => [o.code, o.label]));
  const unsent = new Set(waiting.data?.map((v) => v.request.customerId));

  const keep = () =>
    save.mutate(workBranch(me, stored), {
      onSuccess: (n) => toast.success(n === 1 ? "1 customer saved on this phone." : `${n} customers saved on this phone.`),
      onError: (e) => toast.error(problemMessage(e, "Couldn't save the day. Try again.")),
    });

  if (day.isError)
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void day.refetch()}>
            Try again
          </Button>
        }
      >
        {problemMessage(day.error, "Couldn't load your customers.")}
      </Callout>
    );
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Segmented
          aria-label="Customers"
          value={view}
          onValueChange={setShow}
          options={[
            { value: "TODAY", label: `Today (${today.length})` },
            { value: "ALL", label: `All (${customers.length})` },
          ]}
        />
        <div className="flex flex-wrap items-center gap-3">
          <p className="text-[12.5px] text-ink-3" aria-live="polite" data-testid="field-saved">
            {progress ? `Saving ${progress.done} of ${progress.of}…` : kept.data ? `Saved on this phone ${formatDateTime(kept.data.savedAt)}` : "Not saved for working offline"}
          </p>
          <Button variant="outline" size="sm" onClick={keep} loading={save.isPending} disabled={!online} data-testid="field-save-day">
            Save for offline
          </Button>
        </div>
      </div>
      {day.data?.saved && <Callout>Showing the day saved on this phone. Rates and credit may have changed since.</Callout>}
      <DataTable
        label="Your customers"
        data-testid="field-customers"
        rows={view === "TODAY" ? today : customers}
        getKey={(c) => c.id ?? ""}
        loading={day.isPending}
        emptyTitle={view === "TODAY" ? "No route is visited today." : "No customers are assigned to you yet."}
        columns={[
          {
            key: "name",
            header: "Customer",
            cell: (c) => (
              <span className="flex flex-col">
                <span className="font-medium">{c.name}</span>
                <span className="text-[12px] text-ink-3">
                  {c.route}
                  {c.route && c.phone && " · "}
                  {c.phone && (
                    <a className="underline" href={`tel:${c.phone}`}>
                      {c.phone}
                    </a>
                  )}
                </span>
              </span>
            ),
          },
          {
            key: "status",
            header: "Today",
            cell: (c) =>
              unsent.has(c.id ?? "") ? <Badge tint="amber">Waiting to send</Badge> : c.visitedToday ? <Badge tint={c.visitedToday === "ORDER" ? "green" : "slate"}>{c.visitedToday === "ORDER" ? "Order taken" : (outcome.get(c.visitedToday) ?? "Visited")}</Badge> : <span className="text-ink-3">Not visited</span>,
          },
          {
            key: "do",
            header: <span className="sr-only">Actions</span>,
            cell: (c) => (
              <span className="flex justify-end">
                <Button size="sm" variant="outline" aria-label={`Visit ${c.name}`} onClick={() => onVisit({ id: c.id ?? "", name: c.name ?? "" })}>
                  Visit
                </Button>
              </span>
            ),
          },
        ]}
      />
    </div>
  );
}
