"use client";

import { forwardRef, useImperativeHandle, useRef, useState } from "react";
import type { PosBundle, PosItem, PosItems } from "@marunthagam/api-client";
import { BarcodeInput, Badge, Icon, Kbd, cn, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePosItems } from "../queries";
import { totalStock, type PosBatchRef } from "../cart";
import { scheduleTint } from "../schedule";

type Choice = { kind: "kit"; kit: PosBundle } | { kind: "item"; item: PosItem };

const COLUMNS = "grid grid-cols-[minmax(0,1fr)_56px_76px] items-center gap-3 px-3.5 sm:grid-cols-[minmax(0,1fr)_80px_64px_90px]";

/** Digits as long as a printed product code (EAN-8 to GTIN-14). */
const BARCODE = /^\d{8,14}$/;

type Props = {
  branchId: string | undefined;
  onPick: (choice: { item: PosItem; batch: PosBatchRef }) => void;
  onPickBundle: (bundle: PosBundle) => void;
  /** A medicine with no stock was chosen (POS-16). */
  onNoStock: (item: PosItem) => void;
  /** An arrow key in the empty box: go to the bill's first (1) or last (-1) line. */
  onIntoLines: (by: 1 | -1) => void;
  /** A scan that no medicine or kit has (CAT-22). */
  onUnknownBarcode: (code: string) => void;
  /** F1 on the highlighted medicine. */
  onInfo: (item: PosItem) => void;
  /** Cut off: search this computer's copy instead of the server (DSK-02). */
  local?: (q: string) => PosItems;
};

/** Barcode-first search (POS-01, POS-02, POS-22): type or scan, arrow to a medicine, Enter adds its first-expiry batch. */
export const PosSearch = forwardRef<HTMLInputElement, Props>(function PosSearch({ branchId, onPick, onPickBundle, onNoStock, onIntoLines, onUnknownBarcode, onInfo, local }, ref) {
  // The scanner field is uncontrolled (packages/ui BarcodeInput); `text` only follows it for the search.
  const input = useRef<HTMLInputElement>(null);
  useImperativeHandle(ref, () => input.current!, []);
  const [text, setText] = useState("");
  const [index, setIndex] = useState(0);
  const [scanned, setScanned] = useState("");
  /** Enter was pressed before the answer for the typed name arrived: pick when it does. */
  const [waitingEnter, setWaitingEnter] = useState(false);
  const debounced = useDebouncedValue(text, 120);
  const q = scanned || (text.trim() ? debounced : "");
  const server = usePosItems(branchId, local ? "" : q);
  const results = local
    ? { data: q.trim().length >= 2 ? local(q) : undefined, isPlaceholderData: false, isFetching: false, isError: false as const, error: null }
    : server;
  const searching = q.trim().length >= 2;
  // What is listed may still answer the previous name: nothing may be billed from it.
  // Typed faster than the pause: the search has not started yet, and an Enter now must wait for it, not be lost.
  const typedAhead = !scanned && text.trim().length >= 2 && debounced !== text;
  const stale = typedAhead || (searching && results.isPlaceholderData);
  const items = searching ? (results.data?.items ?? []) : [];
  const kits = searching ? (results.data?.bundles ?? []) : [];
  const choices: Choice[] = [...kits.map((kit) => ({ kind: "kit" as const, kit })), ...items.map((item) => ({ kind: "item" as const, item }))];
  // Enter on a typed name adds the first medicine, not a kit that happens to match.
  // Nothing matched exactly, so these are only near spellings: Enter must not bill one of them until it is chosen (POS-02).
  const similar = searching && Boolean(results.data?.similar);
  const active = similar && index < 0 ? -1 : Math.min(index < 0 ? (items.length ? kits.length : 0) : index, Math.max(0, choices.length - 1));

  const reset = () => {
    if (input.current) input.current.value = "";
    setText("");
    setScanned("");
    setIndex(-1);
    setWaitingEnter(false);
  };
  const sellable = (c: Choice) => (c.kind === "kit" ? Boolean(c.kit.sellable) : (c.item.batches ?? []).length > 0);
  const pick = (c: Choice | undefined) => {
    if (!c || stale) return;
    if (!sellable(c)) {
      if (c.kind === "item") {
        reset();
        onNoStock(c.item);
      }
      return;
    }
    if (c.kind === "kit") onPickBundle(c.kit);
    else onPick({ item: c.item, batch: c.item.batches![0]! });
    reset();
    input.current?.focus();
  };

  // A scan adds the earliest-expiry batch of the one medicine with that barcode as soon as the search answers.
  if (scanned && results.data && !results.isFetching && !results.isPlaceholderData) {
    const hit = choices.find((c) => c.kind === "item" && c.item.barcodeMatch && sellable(c));
    if (hit) queueMicrotask(() => pick(hit));
    else if (choices.length === 0 || similar) queueMicrotask(() => { reset(); onUnknownBarcode(scanned); });
  }

  if (waitingEnter && !stale && results.data && !results.isFetching) {
    queueMicrotask(() => {
      setWaitingEnter(false);
      // A code no medicine has, from a scanner too slow to be told from typing, is still an unknown barcode.
      if ((choices.length === 0 || similar) && BARCODE.test(q.trim())) { reset(); onUnknownBarcode(q.trim()); }
      else pick(choices[active]);
    });
  }

  const open = searching && (results.isError || results.data !== undefined);
  return (
    <div className="relative border-b border-line px-4 py-2.5 sm:px-5">
      <div className="relative">
        <Icon name="scan" className="pointer-events-none absolute top-1/2 left-3.5 -translate-y-1/2 text-ink-3" />
        <BarcodeInput
          ref={input}
          autoFocus
          className="h-[42px] rounded-tile pr-12 pl-10 text-[15px] pointer-coarse:h-[42px]"
          aria-label="Search medicine or scan barcode (F2)"
          placeholder="Scan barcode or type medicine, salt or company"
          data-testid="pos-search"
          onChange={(e) => {
            setText(e.currentTarget.value);
            setScanned("");
            setIndex(-1);
            setWaitingEnter(false);
          }}
          onScan={(code) => {
            setText("");
            setScanned(code);
          }}
          onSubmitText={() => (stale || (searching && results.isFetching && !results.data) ? setWaitingEnter(true) : pick(choices[active]))}
          onKeyDown={(e) => {
            if (e.key === "ArrowDown" || e.key === "ArrowUp") {
              if (e.altKey) return;
              e.preventDefault();
              const by = e.key === "ArrowDown" ? 1 : -1;
              if (choices.length > 0) setIndex(active < 0 ? (by === 1 ? 0 : choices.length - 1) : (active + by + choices.length) % choices.length);
              else if (!e.currentTarget.value) onIntoLines(by);
            } else if (e.key === "F1") {
              const at = stale ? undefined : choices[active];
              if (at?.kind !== "item") return;
              e.preventDefault();
              onInfo(at.item);
            } else if (e.key === "Escape") reset();
          }}
        />
        <Kbd className="pointer-events-none absolute top-1/2 right-3 hidden -translate-y-1/2 sm:inline-flex">F2</Kbd>
      </div>
      {open && (
        <div className="absolute inset-x-4 top-[56px] z-20 max-h-[min(420px,60dvh)] overflow-y-auto rounded-tile bg-raised shadow-pop sm:inset-x-5" data-testid="pos-results">
          {results.isError ? (
            <p role="alert" className="px-3.5 py-3 text-[13px] text-critical">{problemMessage(results.error, "Couldn't search. Try again.")}</p>
          ) : choices.length === 0 ? (
            <p className="px-3.5 py-3 text-[13px] text-ink-3" role="status" data-testid="pos-no-results">
              No medicine matches &ldquo;{q}&rdquo;{local ? " in the offline copy, which holds medicines with stock." : <>. Try the salt name, or <a className="font-medium text-ink underline underline-offset-2" href="/masters/items/new/">add it</a>.</>}
            </p>
          ) : (
            <>
              {similar && <p role="status" className="border-b border-line px-3.5 py-2 text-[12.5px] text-ink-2" data-testid="pos-similar">No exact match for &ldquo;{q}&rdquo;. Did you mean one of these? Choose with ↓ and Enter.</p>}
              <div aria-hidden className={cn(COLUMNS, "border-b border-line py-2 text-[11.5px] text-ink-3")}>
                <span>Medicine</span><span className="text-right">Stock</span><span className="hidden text-right sm:block">Schedule</span><span className="text-right">MRP</span>
              </div>
              <ul aria-label="Matching medicines">
                {choices.map((c, i) => (
                  <li key={c.kind === "kit" ? c.kit.id : c.item.id} className="border-b border-line last:border-b-0">
                    <button
                      type="button"
                      tabIndex={-1}
                      aria-current={i === active}
                      disabled={stale || (c.kind === "kit" && !sellable(c))}
                      ref={(el) => { if (i === active && index >= 0) el?.scrollIntoView({ block: "nearest" }); }}
                      onMouseDown={(e) => e.preventDefault()}
                      onClick={() => pick(c)}
                      className={cn(COLUMNS, "w-full py-2 text-left text-[13.5px] hover:bg-hover disabled:cursor-default", i === active && "bg-accent-wash hover:bg-accent-wash")}
                      data-testid={c.kind === "kit" ? "pos-kit" : "pos-result"}
                    >
                      {c.kind === "kit" ? <KitRow kit={c.kit} /> : <ItemRow item={c.item} />}
                    </button>
                  </li>
                ))}
              </ul>
            </>
          )}
        </div>
      )}
    </div>
  );
});

function KitRow({ kit }: { kit: PosBundle }) {
  return (
    <span className="col-span-full min-w-0">
      <span className="flex items-center gap-1.5 text-ink"><Badge tint="blue">Kit</Badge>{kit.name}</span>
      <small className="block truncate text-[12px] text-ink-3">{(kit.parts ?? []).map((p) => `${p.qty} × ${p.item?.name ?? ""}`).join(", ")}</small>
      {!kit.sellable && <small className="block text-[12px] text-critical">Not enough stock of every item here.</small>}
    </span>
  );
}

function ItemRow({ item }: { item: PosItem }) {
  const first = item.batches?.[0];
  return (
    <>
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-1.5 text-ink">
          {item.name}
          {item.discontinued && <Badge tint="amber">Discontinued</Badge>}
          {!item.gstRate && <Badge tint="red">No GST rate</Badge>}
          {item.blockedReason && <Badge tint="red">Not for sale</Badge>}
        </span>
        <small className="block truncate text-[12px] text-ink-3">{[item.rack && `Rack ${item.rack}`, item.composition, item.packLabel, item.manufacturerName].filter(Boolean).join(" · ")}</small>
      </span>
      <span className="text-right tabular-nums text-ink-3">{first ? totalStock(item) : <><span className="block">{item.blockedReason ? "Blocked" : "None"}</span>{!item.blockedReason && <small className="block text-[11px] text-ink-2 underline underline-offset-2">Substitutes</small>}</>}</span>
      <span className="hidden text-right sm:block">{item.schedule ? <Badge tint={scheduleTint(item.schedule)}>{item.schedule}</Badge> : "—"}</span>
      <span className="text-right tabular-nums text-ink">{first ? formatMoney(first.mrp) : "—"}</span>
    </>
  );
}
