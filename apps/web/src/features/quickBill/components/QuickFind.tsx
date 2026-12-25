"use client";

import { forwardRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { PosItem } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, formatDate, formatMoney } from "@marunthagam/ui";
import { parseScan } from "@/features/counts/scan";
import { totalStock, type PosBatchRef } from "@/features/pos/cart";
import { usePosItems } from "@/features/pos/queries";
import { useBarcodeCamera } from "@/hooks/useBarcodeCamera";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** Finds a medicine by typing, a hardware scanner (Enter) or the phone's camera. */
export const QuickFind = forwardRef<HTMLInputElement, { branchId: string | undefined; onPick: (item: PosItem, batch: PosBatchRef) => void }>(function QuickFind({ branchId, onPick }, ref) {
  const client = useQueryClient();
  const [text, setText] = useState("");
  const [status, setStatus] = useState("");
  const q = useDebouncedValue(text.trim(), 200);
  const found = usePosItems(branchId, q);
  const items = text.trim().length >= 2 ? (found.data?.items ?? []) : [];

  const take = (item: PosItem, batch = item.batches?.[0]) => {
    if (!batch) return setStatus(item.blockedReason ?? `${item.name} has no stock left.`);
    onPick(item, batch);
    setText("");
    setStatus(`${item.name} added.`);
    navigator.vibrate?.(60);
  };

  /** A code read by camera or scanner: the pack's batch when the code carries one, else the first to expire. */
  const scan = async (raw: string) => {
    const scanned = parseScan(raw);
    if (!scanned) return;
    try {
      for (const code of scanned.codes) {
        const answer = await client.fetchQuery({ queryKey: keys.pos.items(branchId ?? "", code), queryFn: () => api.get("/api/v1/pos/items", { query: { q: code, branchId } }), staleTime: 0, retry: false });
        const item = answer.items?.find((i) => i.barcodeMatch);
        if (!item) continue;
        const printed = scanned.batchNo?.replace(/\s+/g, "").toUpperCase();
        const batch = printed ? item.batches?.find((b) => b.batchNo?.replace(/\s+/g, "").toUpperCase() === printed) : item.batches?.[0];
        if (printed && !batch) return setStatus(`${item.name}: batch ${scanned.batchNo} isn't in stock here. Search by name and choose the batch.`);
        return take(item, batch);
      }
      setStatus(`No medicine has the code ${scanned.codes[0]}.`);
    } catch (e) {
      setStatus(problemMessage(e, "Couldn't look up that code. Check the connection."));
    }
  };
  const camera = useBarcodeCamera(scan, () => setStatus("Couldn't open the camera. Allow camera access for this site, or type the name."));

  return (
    <section className="flex flex-col gap-2" aria-label="Add medicines">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const value = text.trim();
          if (!value) return;
          // A scanner types the code and Enter before any search has answered.
          if (/^[\]()0-9]/.test(value) && !/\s/.test(value)) return void scan(value).then(() => setText(""));
          const first = found.data?.items?.[0];
          if (q === value && first) take(first);
        }}
      >
        <Field label="Medicine or barcode" hint="Type a name or scan a pack. Enter adds the first match.">
          <Input ref={ref} value={text} onChange={(e) => { setText(e.target.value); setStatus(""); }} autoComplete="off" enterKeyHint="search" maxLength={100} data-testid="quick-search" />
        </Field>
      </form>
      {camera.supported ? (
        <Button type="button" variant="outline" onClick={camera.toggle} aria-pressed={camera.on} data-testid="quick-camera">
          {camera.on ? "Stop the camera" : "Scan with the camera"}
        </Button>
      ) : (
        <p className="text-[12.5px] text-ink-3" data-testid="quick-no-camera">This browser can&rsquo;t read barcodes with the camera. Use a barcode scanner, or type the name.</p>
      )}
      {camera.on && <video ref={camera.video} muted playsInline className="aspect-video w-full rounded-tile bg-hover object-cover" aria-label="Camera view" />}
      <p role="status" aria-live="polite" className="text-[12.5px] text-ink-2" data-testid="quick-find-status">{status}</p>
      {found.isError && q.length >= 2 && <Callout tone="critical">{problemMessage(found.error, "Couldn't search. Check the connection.")}</Callout>}
      {items.length > 0 && (
        <ul className="flex flex-col divide-y divide-line rounded-tile border border-line bg-raised" data-testid="quick-results">
          {items.map((item) => (
            <li key={item.id}>
              <Button type="button" variant="ghost" className="h-auto min-h-11 w-full items-start justify-between gap-3 whitespace-normal px-3 py-2 text-left" onClick={() => take(item)} data-testid="quick-result">
                <span className="min-w-0">
                  <span className="block truncate font-medium text-ink">{item.name}</span>
                  <span className="block truncate text-[12px] text-ink-3">
                    {item.batches?.[0] ? `${totalStock(item)} in stock · exp ${formatDate(item.batches[0].expiryDate ?? "")}` : item.blockedReason ? "Not for sale" : "No stock"}
                  </span>
                </span>
                <span className="shrink-0 font-mono text-[13px] tabular-nums text-ink">{item.batches?.[0] ? formatMoney(item.batches[0].rate) : ""}</span>
              </Button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
});
