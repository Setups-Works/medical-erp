"use client";

import { useState } from "react";
import type { ServiceItemView } from "@marunthagam/api-client";
import { Badge, Button, Callout, Dialog, DialogContent, Skeleton, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useServiceItems } from "../queries";
import { ServiceForm } from "./ServiceForm";

const terms = (s: ServiceItemView) => `SAC ${s.sacCode} · ${s.gstExempt ? "Exempt from GST" : `GST ${s.gstRate}%`}`;

/** Services at the counter (POS-26): Enter puts one on the bill. Whoever manages services adds and changes them here too. */
export function ServicesDialog({ canManage, onPick, onClose, onClosed }: { canManage: boolean; onPick: (service: ServiceItemView) => void; onClose: () => void; onClosed: () => void }) {
  const services = useServiceItems(!canManage);
  const [editing, setEditing] = useState<ServiceItemView | "new" | null>(null);
  const rows = services.data?.items ?? [];
  const first = rows.findIndex((s) => s.active);
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        title={editing === "new" ? "New service" : editing ? "Change service" : "Services"}
        description={editing ? "Ask your accountant for the SAC and GST rate. Bills already made don't change." : "Charges that take no stock: a check-up, an injection, home delivery."}
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
      >
        {editing ? (
          <ServiceForm service={editing === "new" ? undefined : editing} onDone={() => setEditing(null)} />
        ) : services.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void services.refetch()}>Try again</Button>}>{problemMessage(services.error, "Couldn't load the services.")}</Callout>
        ) : services.isPending ? (
          <Skeleton className="h-24" />
        ) : (
          <div className="flex flex-col gap-3">
            {rows.length === 0 ? (
              <p className="text-[13.5px] text-ink-3" data-testid="pos-no-services">{canManage ? "No services yet. Add the first one with its SAC and GST rate." : "No services yet. Ask the owner to add them."}</p>
            ) : (
              <ul aria-label="Services" className="max-h-[50dvh] divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                {rows.map((s, i) => (
                  <li key={s.id} className="flex items-center">
                    <Button variant="ghost" autoFocus={i === first} disabled={!s.active} onClick={() => onPick(s)} className="flex h-auto min-w-0 flex-1 items-start justify-between gap-3 rounded-none px-3.5 py-2.5 text-left" data-testid="pos-service">
                      <span className="min-w-0">
                        <span className="flex items-center gap-2 text-[13.5px] font-medium text-ink"><span className="truncate">{s.name}</span>{!s.active && <Badge tint="slate">Off</Badge>}</span>
                        <span className="block text-[12px] text-ink-3">{terms(s)}</span>
                      </span>
                      <span className="shrink-0 text-[13px] tabular-nums text-ink-2">{formatMoney(s.rate)}</span>
                    </Button>
                    {canManage && <Button variant="link" className="shrink-0 px-3 text-[12.5px]" aria-label={`Change ${s.name}`} onClick={() => setEditing(s)}>Change</Button>}
                  </li>
                ))}
              </ul>
            )}
            {canManage && <Button variant="outline" size="sm" className="self-start" onClick={() => setEditing("new")} data-testid="pos-service-new">+ New service</Button>}
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
