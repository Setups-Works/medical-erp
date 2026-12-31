"use client";

import { useState } from "react";
import type { OnlineOrderDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Input, Skeleton } from "@marunthagam/ui";
import { toast } from "sonner";
import { saveFile } from "@/features/gst/components/GstPeriod";
import { problemMessage } from "@/lib/problem";
import { useAcceptOrder, useMatchLines, useMoveOrder, useOnlineOrder, usePrescriptionFile, useRejectOrder } from "../queries";
import { ItemPicker } from "./ItemPicker";

const STEP = { READY: "Mark ready", DISPATCHED: "Mark dispatched", COMPLETED: "Mark completed", CANCELLED: "Cancel order" } as const;
type Draft = { text: string; itemId?: string; itemName?: string; qty: string };

const drafts = (d: OnlineOrderDetail): Draft[] => (d.lines ?? []).map((l) => ({ text: l.text ?? "", itemId: l.itemId ?? undefined, itemName: l.itemName ?? undefined, qty: l.qty == null ? "" : String(l.qty) }));

export function OrderPanel({ id }: { id: string }) {
  const detail = useOnlineOrder(id);
  if (detail.isError) return <Callout tone="warning">{problemMessage(detail.error)}</Callout>;
  if (!detail.data?.order) return <Skeleton className="h-48" />;
  return <Loaded key={`${id}-${detail.data.version}`} id={id} d={detail.data} />;
}

function Loaded({ id, d }: { id: string; d: OnlineOrderDetail }) {
  const [lines, setLines] = useState<Draft[]>(() => drafts(d));
  const [reason, setReason] = useState("");
  const match = useMatchLines();
  const accept = useAcceptOrder();
  const reject = useRejectOrder();
  const move = useMoveOrder();
  const file = usePrescriptionFile();
  const o = d.order!;
  const version = d.version ?? 0;
  const editing = o.status === "NEW" && !!d.canManage;
  const run = (p: Promise<unknown>, done: string) => p.then(() => toast.success(done)).catch((e: unknown) => toast.error(problemMessage(e)));
  const set = (n: number, change: Partial<Draft>) => setLines((all) => all.map((l, i) => (i === n ? { ...l, ...change } : l)));
  const dirty = JSON.stringify(lines) !== JSON.stringify(drafts(d));
  const bad = lines.some((l) => !l.text.trim() || (l.qty !== "" && !(Number(l.qty) > 0)));

  return (
    <Card className="flex flex-col gap-3 p-4 text-[13px] text-ink-2" data-testid="online-order">
      <p><span className="font-medium text-ink">{o.customerName}</span>{d.phone ? ` · ${d.phone}` : ""} <Badge>{o.status}</Badge></p>
      {d.address && <p>{d.address}</p>}
      {d.note && <p className="whitespace-pre-line rounded-ctl border border-line p-2">{d.note}</p>}
      {d.rejectReason && <Callout tone="warning">Turned down: {d.rejectReason}</Callout>}
      {o.hasPrescription && (
        <Button variant="outline" size="sm" className="self-start" loading={file.isPending} data-testid="order-rx"
          onClick={() => file.mutateAsync(id).then((f) => saveFile(f.blob, "prescription")).catch((e: unknown) => toast.error(problemMessage(e)))}>
          Download prescription
        </Button>
      )}
      <ul className="flex flex-col gap-2">
        {lines.map((l, n) => (
          <li key={n} className="grid gap-2 sm:grid-cols-[1fr_1fr_6rem]">
            <span className="self-center">{l.text}{l.itemName ? ` → ${l.itemName}` : ""}</span>
            {editing ? <ItemPicker label={`Medicine for line ${n + 1}`} chosen={l.itemName} testId={`order-item-${n}`} onPick={(itemId, itemName) => set(n, { itemId, itemName })} /> : <span />}
            {editing ? <Input aria-label={`Quantity for line ${n + 1}`} inputMode="decimal" value={l.qty} onChange={(e) => set(n, { qty: e.target.value })} data-testid={`order-qty-${n}`} /> : <span>× {l.qty || "?"}</span>}
          </li>
        ))}
      </ul>
      {editing && (
        <>
          {bad && <p role="alert">Enter a quantity above 0.</p>}
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" disabled={!dirty || bad} loading={match.isPending} data-testid="order-save"
              onClick={() => run(match.mutateAsync({ id, version, lines: lines.map((l) => ({ text: l.text, itemId: l.itemId, qty: l.qty === "" ? undefined : Number(l.qty) })) }), "Saved.")}>Save lines</Button>
            <Button disabled={dirty || lines.length === 0 || lines.some((l) => !l.itemId || !l.qty)} loading={accept.isPending} data-testid="order-accept"
              onClick={() => run(accept.mutateAsync({ id, version }), "Draft bill is waiting at the counter.")}>Accept and make draft bill</Button>
          </div>
          <div className="flex flex-wrap gap-2">
            <Input aria-label="Reason for turning down" className="max-w-xs" value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} data-testid="order-reason" />
            <Button variant="ghost" disabled={!reason.trim()} loading={reject.isPending} onClick={() => run(reject.mutateAsync({ id, version, reason }), "Order turned down.")}>Turn down</Button>
          </div>
        </>
      )}
      {o.status === "ACCEPTED" && <p>Bill it at the counter: recall the held bill “Online order”.</p>}
      {d.canManage && (d.next ?? []).length > 0 && (
        <div className="flex flex-wrap gap-2">
          {(d.next ?? []).map((s) => (
            <Button key={s} variant={s === "CANCELLED" ? "ghost" : "outline"} size="sm" loading={move.isPending}
              onClick={() => run(move.mutateAsync({ id, version, status: s as keyof typeof STEP }), "Updated.")}>{STEP[s as keyof typeof STEP]}</Button>
          ))}
        </div>
      )}
    </Card>
  );
}
