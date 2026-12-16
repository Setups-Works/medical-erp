"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@meno/api-client";
import type { PurchaseOrderOptions } from "@meno/api-client";
import { BarcodeInput, Button, Callout, Card, DatePicker, Icon, Input, Kbd, Select, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { purchaseOrderFormFor } from "@meno/validation";
import { useLookupBarcode } from "@/features/catalog/addQueries";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateOrder, useOrderOptions, useRateLookup } from "../queries";
import { NUMBER_SERIES_HREF, ORDERS_HREF, isNumberSeriesMissing, lineAmount, orderErrorMessage, orderSubtotal, trimDecimal } from "../utils";
import { SearchPicker } from "./SearchPicker";

/**
 * Add purchase order in a counter-screen layout (/purchase/orders/new, PUR-01): the same API and rules as the form
 * version, laid out for keyboard entry. Supplier, branch and expected date are chosen in a dialog; medicines are found
 * by name or a scanned barcode and added one line each (quantity and the expected rate before GST, filled from the
 * supplier's agreed rate when there is one). Saves a draft with POST /purchase-orders and an Idempotency-Key.
 * Keys: F2 search, Enter adds the top match / moves to the next field, F10 saves, Esc closes the dialog.
 */
type Supplier = { id: string; name: string; code?: string };
type Line = { itemId: string; name: string; pack: string; qty: string; rate: string };
type Header = { supplier: Supplier | null; branchId: string; expected: string };
type Pick = { id: string; name: string; pack: string; manufacturer?: string };

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

export function NewPurchaseOrderPosScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("purchase.order.manage");
  const options = useOrderOptions(canManage);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div data-testid="po-denied">
        <Callout tone="warning">You don&rsquo;t have permission to create purchase orders. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (options.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
        {problemMessage(options.error, "Couldn't open the new order form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  return <PosOrder options={options.data} />;
}

function PosOrder({ options }: { options: PurchaseOrderOptions }) {
  const router = useRouter();
  const branches = useMemo(() => options.branches ?? [], [options.branches]);
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  const schema = useMemo(() => purchaseOrderFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: branches.length > 1 }), [maxLines, notesMax, branches.length]);

  const [head, setHead] = useState<Header>({ supplier: null, branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", expected: "" });
  // A new order starts by choosing the supplier in this dialog; the Edit button reopens it.
  const [editing, setEditing] = useState(true);
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const [lines, setLines] = useState<Line[]>([]);
  const [notes, setNotes] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const search = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);
  const create = useCreateOrder();
  const key = useIdempotencyKey();
  const lookupBarcode = useLookupBarcode();
  // BarcodeInput is uncontrolled (it tells a scan from typing by key times), so a cleared query clears the box.
  useEffect(() => {
    if (query === "" && search.current) search.current.value = "";
  }, [query]);

  // The supplier's agreed rates fill a line's rate when there is one (a 403 only means the rate starts empty).
  const rates = useRateLookup(head.supplier?.id ?? "");
  const agreed = useMemo(() => new Map((rates.data?.items ?? []).filter((r) => r.itemId && r.agreedRate).map((r) => [r.itemId as string, r.agreedRate as string])), [rates.data]);

  // Active medicines of this pharmacy's master (GET /items) after a short pause in typing.
  const typed = query.trim();
  const term = searchTerm(useDebouncedValue(query));
  const found = useItemPick(term);
  const matches = useMemo<Pick[]>(
    () =>
      typed.length < 2
        ? []
        : (found.data?.items ?? [])
            .filter((m) => m.id && m.active !== false && !m.discontinued)
            .slice(0, 8)
            .map((m) => ({ id: m.id ?? "", name: m.name ?? "", pack: packText(m), manufacturer: m.manufacturerName })),
    [found.data, typed],
  );
  const searching = Boolean(term) && (found.isPending || found.isFetching);
  const subtotal = orderSubtotal(lines);
  const units = lines.reduce((a, l) => a + (Number(l.qty) || 0), 0);

  const add = (m: Pick) => {
    if (lines.length >= maxLines && !lines.some((l) => l.itemId === m.id)) return toast.error(`An order can have at most ${maxLines} medicines. Split it into two orders.`);
    setLines((cur) => {
      const at = cur.findIndex((l) => l.itemId === m.id);
      if (at >= 0) return cur.map((l, i) => (i === at ? { ...l, qty: String((Number(l.qty) || 0) + 1) } : l));
      const rate = agreed.get(m.id);
      return [...cur, { itemId: m.id, name: m.name, pack: m.pack, qty: "1", rate: rate ? trimDecimal(rate) : "" }];
    });
    setQuery("");
    setActive(0);
    setFormError(null);
    requestAnimationFrame(() => search.current?.focus());
  };

  // A scan (fast keystrokes ending in Enter, told apart by BarcodeInput) and typed text with no match are both looked up as a barcode.
  const scan = async (code: string, scanned = false) => {
    if (!scanned && !/^[A-Za-z0-9/_-]{6,}$/.test(code)) return;
    try {
      const b = await lookupBarcode.mutateAsync(code);
      if (b.itemId && b.itemActive !== false) add({ id: b.itemId, name: b.itemName ?? code, pack: "" });
      else toast.error("That medicine is inactive.");
    } catch (e) {
      toast.error(problemMessage(e, "No medicine has that barcode."));
    }
  };

  const closeDialog = () => (head.supplier ? setEditing(false) : router.push(ORDERS_HREF));

  const save = async () => {
    setFormError(null);
    setSeriesError(null);
    if (!head.supplier) return setEditing(true);
    const values = { supplierId: head.supplier.id, branchId: head.branchId, expectedDate: head.expected, notes, lines: lines.map((l) => ({ itemId: l.itemId, itemName: l.name, qty: l.qty, rate: l.rate })) };
    const parsed = schema.safeParse(values);
    if (!parsed.success) {
      const first = parsed.error.issues[0];
      // The path says which line: "lines.2.qty" → name the medicine so the message is not anonymous.
      const lineNo = first?.path[0] === "lines" && typeof first.path[1] === "number" ? lines[first.path[1]] : undefined;
      return setFormError(lineNo ? `${lineNo.name}: ${first?.message}` : (first?.message ?? "Check the order."));
    }
    try {
      const order = await create.mutateAsync({
        body: {
          supplierId: parsed.data.supplierId,
          branchId: parsed.data.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
          expectedDate: parsed.data.expectedDate || undefined,
          notes: parsed.data.notes.trim() || undefined,
          lines: parsed.data.lines.map((l) => ({ itemId: l.itemId, qty: l.qty, rate: l.rate })),
        },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Purchase order ${order.docNo} created as a draft.`);
      router.push(ORDERS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't create the order. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isNumberSeriesMissing(e)) return setSeriesError(orderErrorMessage(e, "Numbering for purchase orders isn't set up."));
      setFormError(orderErrorMessage(e, "Couldn't create the order. Try again."));
    }
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && editing) closeDialog();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });
  // The grid keys of KEYBOARD_SHORTCUTS.md: F2 item search, F10 save (F9 is the payment panel on sales screens).
  useGridShortcuts({ item: () => search.current?.focus(), save: () => void save() });

  const set = (i: number, patch: Partial<Line>) => {
    setLines((cur) => cur.map((l, k) => (k === i ? { ...l, ...patch } : l)));
    key.reset(); // changed input: a retry is a new request
  };
  const COLS = 2;
  const cellKeys = (e: React.KeyboardEvent<HTMLInputElement>, row: number, col: number) => {
    const move = (r: number, c: number) => body.current?.querySelector<HTMLInputElement>(`[data-cell="${r}:${c}"]`)?.focus();
    if (e.key === "Enter") {
      e.preventDefault();
      if (e.shiftKey) col > 0 ? move(row, col - 1) : row > 0 ? move(row - 1, COLS - 1) : search.current?.focus();
      else col < COLS - 1 ? move(row, col + 1) : row < lines.length - 1 ? move(row + 1, 0) : search.current?.focus();
    } else if (e.key === "ArrowDown" && row < lines.length - 1) {
      e.preventDefault();
      move(row + 1, col);
    } else if (e.key === "ArrowUp" && row > 0) {
      e.preventDefault();
      move(row - 1, col);
    } else if (e.key === "Delete" && (e.ctrlKey || e.metaKey)) {
      e.preventDefault();
      setLines((cur) => cur.filter((_, k) => k !== row));
      search.current?.focus();
    }
  };

  const branchName = branches.find((b) => b.id === head.branchId)?.name ?? branches[0]?.name ?? "";
  const GRID = "grid-cols-[1.5rem_minmax(10rem,1fr)_5rem_6rem_6.5rem_2rem]";
  const num = "text-right tabular-nums";

  return (
    <div className="flex min-h-[calc(100dvh-8rem)] flex-col gap-3" data-testid="po-pos">
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2 rounded-card px-4 py-3 text-[13px] shadow-[inset_0_0_0_1px_var(--line)]">
        <h1 className="text-[15px] font-medium text-ink">New purchase order</h1>
        <span className="text-ink-3">PO no. <span className="text-ink">assigned on save</span></span>
        <span className="font-medium text-ink" data-testid="pos-supplier">{head.supplier?.name ?? "No supplier chosen"}</span>
        {branchName && <span className="text-ink-3">Branch <span className="text-ink">{branchName}</span></span>}
        <span className="text-ink-3">Expected <span className="text-ink">{head.expected ? formatDate(head.expected) : "Not set"}</span></span>
        <Button variant="outline" size="sm" className="ml-auto" onClick={() => setEditing(true)} data-testid="pos-edit">Edit order</Button>
      </div>

      {seriesError && (
        <Callout
          tone="critical"
          title="Order numbering isn't set up"
          action={<Link href={NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">Open Number series</Link>}
        >
          <span data-testid="po-series-error">{seriesError}</span>
        </Callout>
      )}
      {formError && <Callout tone="critical"><span data-testid="pos-error">{formError}</span></Callout>}

      <div className="grid flex-1 gap-3 xl:grid-cols-[minmax(0,1fr)_16rem]">
        <Card className="flex min-w-0 flex-col gap-3 p-0">
          <div className="relative px-3 pt-3">
            <Icon name="search" className="pointer-events-none absolute left-6 top-1/2 mt-1.5 -translate-y-1/2 text-ink-4" />
            <BarcodeInput ref={search} autoFocus placeholder="Scan a barcode or type a medicine name" aria-label="Find a medicine" className="h-11 pl-9 text-[15px]" data-testid="pos-search"
              onChange={(e) => { setQuery(e.target.value); setActive(0); }}
              onScan={(code) => { setQuery(""); void scan(code, true); }}
              onSubmitText={(text) => { if (matches[active]) add(matches[active]!); else void scan(text); }}
              onKeyDown={(e) => {
                if (e.key === "ArrowDown") { e.preventDefault(); setActive((a) => Math.min(a + 1, matches.length - 1)); }
                else if (e.key === "ArrowUp") { e.preventDefault(); setActive((a) => Math.max(a - 1, 0)); }
                else if (e.key === "Escape") setQuery("");
              }} />
            <span className="absolute right-6 top-1/2 mt-1.5 -translate-y-1/2"><Kbd>F2</Kbd></span>
            {typed.length >= 2 && matches.length === 0 && (
              <p className="absolute inset-x-3 top-full z-10 mt-1 rounded-card bg-raised px-3 py-2 text-[13px] text-ink-3 shadow-pop" data-testid="pos-no-match">
                {searching ? "Searching…" : found.isError ? problemMessage(found.error, "Couldn't search the medicines.") : "No active medicine matches. Press Enter to try it as a barcode."}
              </p>
            )}
            {matches.length > 0 && (
              <ul aria-label="Matching medicines" className="absolute inset-x-3 top-full z-10 mt-1 overflow-hidden rounded-card bg-raised shadow-pop" data-testid="pos-matches">
                {matches.map((m, i) => (
                  <li key={m.id}>
                    <Button type="button" variant="ghost" aria-current={i === active} onMouseEnter={() => setActive(i)} onClick={() => add(m)} className={`h-auto w-full justify-between gap-3 rounded-none px-3 py-2 text-left font-normal ${i === active ? "bg-hover" : ""}`}>
                      <span className="text-ink">{m.name}</span>
                      <span className="text-[12.5px] text-ink-3">{[m.pack, m.manufacturer].filter(Boolean).join(" · ")}</span>
                    </Button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="flex-1 overflow-x-auto" ref={body}>
            <div className={`hidden min-w-[34rem] ${GRID} gap-x-2 border-y border-line bg-sunken px-3 py-2 text-[12px] font-medium text-ink-3 md:grid`}>
              <span>#</span><span>Medicine</span><span className="text-right">Qty</span><span className="text-right">Rate</span><span className="text-right">Amount</span><span />
            </div>
            {lines.length === 0 ? (
              <p className="px-4 py-20 text-center text-[13.5px] text-ink-3" data-testid="pos-empty">No medicines yet. Scan or search above, then press Enter.</p>
            ) : (
              <ul className="min-w-[34rem] divide-y divide-line">
                {lines.map((l, i) => (
                  <li key={l.itemId} className={`grid ${GRID} items-center gap-x-2 px-3 py-2`} data-testid="pos-line">
                    <span className="text-[12.5px] tabular-nums text-ink-4">{i + 1}</span>
                    <span className="min-w-0">
                      <span className="block truncate text-[13.5px] text-ink">{l.name}</span>
                      {l.pack && <span className="block text-[12px] text-ink-3">{l.pack}</span>}
                    </span>
                    <Input data-cell={`${i}:0`} aria-label={`Quantity for ${l.name}`} inputMode="decimal" value={l.qty} onChange={(e) => set(i, { qty: e.target.value.replace(/[^\d.]/g, "") })} onKeyDown={(e) => cellKeys(e, i, 0)} className={`h-8 ${num}`} />
                    <Input data-cell={`${i}:1`} aria-label={`Rate for ${l.name}`} placeholder="0.00" inputMode="decimal" value={l.rate} onChange={(e) => set(i, { rate: e.target.value.replace(/[^\d.]/g, "") })} onKeyDown={(e) => cellKeys(e, i, 1)} className={`h-8 ${num}`} />
                    <span className={`${num} text-[13.5px] text-ink`}>{formatMoney(lineAmount(l.qty, l.rate) || "0")}</span>
                    <Button variant="ghost" size="sm" aria-label={`Remove ${l.name}`} onClick={() => setLines((c) => c.filter((_, k) => k !== i))}><Icon name="x" /></Button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </Card>

        <aside className="flex flex-col gap-3" data-testid="pos-totals">
          <Card className="flex flex-col gap-3">
            <h2 className="text-[13.5px] font-medium text-ink">Summary</h2>
            <dl className="flex flex-col gap-2 text-[13.5px]">
              <div className="flex justify-between"><dt className="text-ink-3">Medicines</dt><dd className="tabular-nums text-ink">{lines.length} of {maxLines}</dd></div>
              <div className="flex justify-between"><dt className="text-ink-3">Units</dt><dd className="tabular-nums text-ink">{units}</dd></div>
            </dl>
            <div className="flex items-baseline justify-between border-t border-line pt-3">
              <span className="text-[13px] text-ink-3">Subtotal</span>
              <span className="text-[24px] font-medium tabular-nums text-ink" data-testid="pos-total">{formatMoney(subtotal)}</span>
            </div>
            <p className="text-[12px] text-ink-3">Rates are before GST. Tax and discounts are not part of a purchase order.</p>
            {head.supplier && rates.isSuccess && agreed.size > 0 && <p className="text-[12px] text-ink-3">Rates are filled from this supplier&rsquo;s agreed rates where there is one.</p>}
          </Card>
          <Button variant="outline" onClick={() => { setLines([]); setQuery(""); setFormError(null); search.current?.focus(); }}>Clear order</Button>
        </aside>
      </div>

      <div className="sticky bottom-0 z-20 -mx-4 mt-auto flex flex-col gap-2 border-t border-line bg-paper px-4 pt-2 pb-2 sm:-mx-6 sm:px-6" data-testid="pos-sticky">
        <div className="flex items-center justify-between gap-4 text-[13px] font-medium text-ink" data-testid="pos-footer-total">
          <span>Total</span>
          <span className="tabular-nums">{units} units</span>
          <span className="tabular-nums">Subtotal {formatMoney(subtotal)}</span>
        </div>
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <label htmlFor="po-notes" className="text-[12px] font-medium uppercase tracking-wide text-ink-3">Notes</label>
          <Input id="po-notes" value={notes} maxLength={notesMax + 50} onChange={(e) => setNotes(e.target.value)} placeholder="Notes for the supplier (optional)" className="flex-1" data-testid="po-notes" />
          <span className="text-[12px] tabular-nums text-ink-4">{notes.length}/{notesMax}</span>
          <Button onClick={() => void save()} loading={create.isPending} data-testid="pos-save">Save draft <Kbd>F9</Kbd></Button>
        </div>
        <p className="text-[12px] text-ink-3"><Kbd>F2</Kbd> search · <Kbd>Enter</Kbd> next field · <Kbd>↑</Kbd><Kbd>↓</Kbd> line · <Kbd>Ctrl</Kbd>+<Kbd>Del</Kbd> remove</p>
      </div>

      {editing && (
        <OrderDialog
          head={head}
          branches={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))}
          isNew={!head.supplier}
          onClose={closeDialog}
          onSave={(h) => {
            if (h.supplier?.id !== head.supplier?.id) key.reset();
            setHead(h);
            setEditing(false);
            requestAnimationFrame(() => search.current?.focus());
          }}
        />
      )}
    </div>
  );
}

/** The header fields the endpoint takes: supplier (searched), branch (when there is more than one) and expected date (not before today). */
function OrderDialog({ head, branches, isNew, onClose, onSave }: { head: Header; branches: { value: string; label: string }[]; isNew: boolean; onClose: () => void; onSave: (h: Header) => void }) {
  const [h, setH] = useState(head);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useSuppliers({ q, active: true }, 0);
  const today = iso(new Date());
  const title = isNew ? "New purchase order" : "Edit purchase order";
  const needsBranch = branches.length > 1;
  const ready = Boolean(h.supplier) && (!needsBranch || Boolean(h.branchId));
  return (
    <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-ink/30 p-4 pt-16" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div role="dialog" aria-modal="true" aria-label={title} className="w-full max-w-lg rounded-dlg bg-raised p-5 shadow-pop" data-testid="pos-edit-dialog">
        <div className="mb-1 flex items-center justify-between">
          <h2 className="text-[15px] font-medium text-ink">{title}</h2>
          <Button variant="ghost" size="sm" aria-label="Close" onClick={onClose}><Icon name="x" /></Button>
        </div>
        {isNew && <p className="mb-4 text-[13px] text-ink-3">Choose the supplier to order from. You can change these later with Edit order.</p>}
        <div className="grid gap-3">
          {h.supplier ? (
            <div className="flex flex-col gap-1.5" data-testid="po-supplier">
              <span className="text-[12px] text-ink-3">Supplier name *</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-3 py-2 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink">{h.supplier.name}</p>
                  {h.supplier.code && <p className="font-mono text-[12px] text-ink-3">{h.supplier.code}</p>}
                </div>
                <Button type="button" variant="outline" size="sm" onClick={() => { setH({ ...h, supplier: null }); setText(""); }}>Change</Button>
              </div>
            </div>
          ) : (
            <SearchPicker
              label="Supplier name"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="po-supplier-picker"
              text={text}
              onTextChange={setText}
              hits={hits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
              searching={hits.isFetching}
              active
              error={hits.isError ? problemMessage(hits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches."
              onPick={(id) => {
                const s = hits.data?.items?.find((x) => x.id === id);
                if (s?.id) setH({ ...h, supplier: { id: s.id, name: s.name ?? "", code: s.code } });
              }}
              required
            />
          )}
          {needsBranch && (
            <label className="flex flex-col gap-1 text-[12px] text-ink-3">
              Branch *
              <Select aria-label="Branch" value={h.branchId || undefined} onValueChange={(v) => setH({ ...h, branchId: v })} options={branches} placeholder="Choose a branch" />
            </label>
          )}
          <label className="flex flex-col gap-1 text-[12px] text-ink-3">
            Expected date (optional)
            <DatePicker value={h.expected} onChange={(v) => setH({ ...h, expected: v })} min={today} placeholder="Pick a date" />
          </label>
        </div>
        <div className="mt-5 flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>{isNew ? "Back to orders" : "Cancel"}</Button>
          <Button onClick={() => onSave(h)} disabled={!ready} data-testid="pos-edit-save">{isNew ? "Start order" : "Update purchase order"}</Button>
        </div>
      </div>
    </div>
  );
}
