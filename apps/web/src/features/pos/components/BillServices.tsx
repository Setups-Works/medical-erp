"use client";

import type { PosServiceView } from "@marunthagam/api-client";
import { Button, Icon, Input, formatMoney } from "@marunthagam/ui";
import { validServiceQty, type BillService } from "../cart";

/** The services on the bill, under its medicines: they take no stock and have no batch (POS-26). */
export function BillServices({ services, priced, onChange }: { services: BillService[]; priced: PosServiceView[]; onChange: (next: BillService[]) => void }) {
  if (services.length === 0) return null;
  return (
    <ul aria-label="Services on the bill" className="divide-y divide-line border-t border-line text-[13px]" data-testid="pos-bill-services">
      {services.map((s) => {
        const p = priced.find((x) => x.serviceId === s.serviceId);
        return (
          <li key={s.serviceId} className="flex items-center gap-3 px-4 py-1.5 sm:px-5" data-testid="pos-bill-service">
            <span className="min-w-0 flex-1">
              <span className="block truncate font-medium text-ink">{s.name}</span>
              {p && <small className="block text-[12px] text-ink-3">SAC {p.sacCode} · {formatMoney(p.rate)} each · GST {formatMoney(p.gst)}</small>}
            </span>
            <Input className="h-8 w-16 px-2 text-right text-[13px] tabular-nums" inputMode="decimal" aria-label={`Quantity of ${s.name}`} aria-invalid={!validServiceQty(s.qty)} value={s.qty} onChange={(e) => onChange(services.map((x) => (x.serviceId === s.serviceId ? { ...x, qty: e.target.value.trim() } : x)))} data-testid="pos-service-qty" />
            <span className="w-20 text-right font-medium tabular-nums text-ink">{p ? formatMoney(p.total) : "—"}</span>
            <Button variant="ghost" size="sm" className="px-1.5 text-ink-3 hover:text-critical" aria-label={`Remove ${s.name}`} onClick={() => onChange(services.filter((x) => x.serviceId !== s.serviceId))}><Icon name="x" /></Button>
          </li>
        );
      })}
    </ul>
  );
}
