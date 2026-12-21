"use client";

import { forwardRef, useImperativeHandle, useRef, useState } from "react";
import type { PosBundle, PosItem } from "@meno/api-client";
import { BarcodeInput, Badge, Button, Callout, formatDate, formatMoney } from "@meno/ui";
import { problemMessage } from "@/lib/problem";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePosItems } from "../queries";
import type { PosBatchRef } from "../cart";

type Choice = { item: PosItem; batch: PosBatchRef };

/** Barcode-first search (POS-01, POS-02, POS-22): type or scan, arrow to a batch (earliest expiry first), Enter adds it. */
export const PosSearch = forwardRef<HTMLInputElement, { branchId: string | undefined; onPick: (choice: Choice) => void; onPickBundle?: (bundle: PosBundle) => void }>(function PosSearch({ branchId, onPick, onPickBundle }, ref) {
  // The scanner field is uncontrolled (packages/ui BarcodeInput); `text` only follows it for the search.
  const input = useRef<HTMLInputElement>(null);
  useImperativeHandle(ref, () => input.current!, []);
  const clearInput = () => {
    if (input.current) input.current.value = "";
  };
  const [text, setText] = useState("");
  const [index, setIndex] = useState(0);
  const [scanned, setScanned] = useState("");
  const debounced = useDebouncedValue(text, 120);
  const q = scanned || debounced;
  const results = usePosItems(branchId, q);
  const items = q.trim().length >= 2 ? (results.data?.items ?? []) : [];
  const bundles = q.trim().length >= 2 && onPickBundle ? (results.data?.bundles ?? []) : [];
  const choices: Choice[] = items.flatMap((item) => (item.batches ?? []).map((batch) => ({ item, batch })));
  const active = Math.min(index, Math.max(0, choices.length - 1));

  const pick = (choice: Choice) => {
    onPick(choice);
    clearInput();
    setText("");
    setScanned("");
    setIndex(0);
  };

  // A scan adds the earliest-expiry batch of the one medicine with that barcode as soon as the search answers.
  if (scanned && results.data && !results.isFetching && !results.isPlaceholderData) {
    const hit = choices.find((c) => c.item.barcodeMatch);
    if (hit) queueMicrotask(() => pick(hit));
  }

  return (
    <div className="flex flex-col gap-2">
      <BarcodeInput
        ref={input}
        autoFocus
        aria-label="Search medicine or scan barcode (F2)"
        placeholder="Scan, or type a name, salt or manufacturer (F2)"
        data-testid="pos-search"
        onChange={(e) => {
          setText(e.currentTarget.value);
          setScanned("");
          setIndex(0);
        }}
        onScan={(code) => {
          setText("");
          setScanned(code);
        }}
        onSubmitText={() => choices[active] && pick(choices[active])}
        onKeyDown={(e) => {
          if (e.key === "ArrowDown" || e.key === "ArrowUp") {
            e.preventDefault();
            setIndex(Math.min(Math.max(active + (e.key === "ArrowDown" ? 1 : -1), 0), Math.max(0, choices.length - 1)));
          } else if (e.key === "Escape") {
            clearInput();
            setText("");
            setScanned("");
          }
        }}
      />
      {results.isError && <Callout tone="critical">{problemMessage(results.error, "Couldn't search. Try again.")}</Callout>}
      {q.trim().length >= 2 && results.data && items.length === 0 && bundles.length === 0 && (
        <p className="text-[13px] text-ink-3" role="status" data-testid="pos-no-results">
          No medicine matches &ldquo;{q}&rdquo;. <a className="font-medium text-ink underline underline-offset-2" href="/masters/items/new/">Add it</a>.
        </p>
      )}
      {bundles.length > 0 && (
        <ul className="rounded-panel border border-line bg-raised" aria-label="Matching kits" data-testid="pos-kits">
          {bundles.map((b) => (
            <li key={b.id} className="border-b border-line last:border-b-0">
              <Button
                variant="ghost"
                disabled={!b.sellable}
                data-testid="pos-kit"
                onClick={() => {
                  onPickBundle?.(b);
                  clearInput();
                  setText("");
                  setScanned("");
                  setIndex(0);
                }}
                className="h-auto min-h-9 w-full flex-wrap justify-start gap-x-3 rounded-none px-3 py-2 text-left text-[13px] whitespace-normal"
              >
                <Badge tint="blue">Kit</Badge>
                <span className="font-medium text-ink">{b.name}</span>
                <span className="text-ink-3">{(b.parts ?? []).map((p) => `${p.qty} × ${p.item?.name ?? ""}`).join(", ")}</span>
                {!b.sellable && <span className="text-[12.5px] text-critical">Not enough stock of every item here.</span>}
              </Button>
            </li>
          ))}
        </ul>
      )}
      {items.length > 0 && (
        <ul className="max-h-72 overflow-y-auto rounded-panel border border-line bg-raised" aria-label="Matching medicines and batches" data-testid="pos-results">
          {items.map((item) => (
            <li key={item.id} className="border-b border-line last:border-b-0">
              <p className="flex flex-wrap items-center gap-2 px-3 pt-2 text-[13px]">
                <span className="font-medium text-ink">{item.name}</span>
                <span className="text-ink-3">{[item.packLabel, item.manufacturerName, item.composition].filter(Boolean).join(" · ")}</span>
                {item.schedule && <Badge tint="slate">{item.schedule}</Badge>}
                {item.discontinued && <Badge tint="amber">Discontinued</Badge>}
                {!item.gstRate && <Badge tint="red">No GST rate</Badge>}
              </p>
              {(item.batches ?? []).length === 0 ? (
                <p className="px-3 pb-2 text-[12.5px] text-ink-3">Out of stock here.</p>
              ) : (
                <div className="flex flex-col pb-1">
                  {(item.batches ?? []).map((batch, batchIndex) => {
                    const i = choices.findIndex((c) => c.batch.id === batch.id);
                    return (
                      <Button
                        variant="ghost"
                        key={batch.id}
                        aria-current={i === active}
                        data-testid="pos-batch"
                        onClick={() => pick({ item, batch })}
                        className={`h-auto min-h-8 w-full flex-wrap justify-start gap-x-4 rounded-none px-3 py-1 text-left text-[12.5px] whitespace-normal ${i === active ? "bg-hover" : ""}`}
                      >
                        <span className="font-mono text-ink">{batch.batchNo}</span>
                        <span className="text-ink-3">Exp {batch.expiryDate ? formatDate(batch.expiryDate) : "—"}</span>
                        <span className="text-ink-3">Stock <span className="font-mono">{batch.onHandQty}</span></span>
                        <span className="ml-auto font-mono tabular-nums text-ink">{formatMoney(batch.rate)}</span>
                        {batchIndex === 0 && <Badge tint="green">First expiry</Badge>}
                      </Button>
                    );
                  })}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
});
