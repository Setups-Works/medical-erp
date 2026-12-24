"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { PurchaseOrderDetail, PurchaseOrderOptions } from "@marunthagam/api-client";
import { BarcodeInput, Button, Callout, Card, DatePicker, Icon, Input, Kbd, PageHeader, Select, Skeleton, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { purchaseOrderFormFor } from "@marunthagam/validation";
import { useLookupBarcode } from "@/features/catalog/addQueries";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateOrder, useOrder, useOrderOptions, useRateLookup, useUpdateOrder } from "../queries";
import { NUMBER_SERIES_HREF, ORDERS_HREF, canEdit, isNumberSeriesMissing, isStale, lineAmount, orderErrorMessage, orderHref, orderSubtotal, trimDecimal } from "../utils";
import { SearchPicker } from "./SearchPicker";

/**
 * Add purchase order in the mockup's document layout (/purchase/orders/new, PUR-01): header card, lines, notes and totals,
 * save bar. The same API and rules as the form version, laid out for keyboard entry. Supplier, branch and expected date are chosen in a dialog; medicines are found
 * by name or a scanned barcode and added one line each (quantity and the expected rate before GST, filled from the
 * supplier's agreed rate when there is one). Saves a draft with POST /purchase-orders and an Idempotency-Key.
 * With an order id it changes that draft instead (/purchase/orders/edit?id=): the same layout, filled from the order,
 * saved with PUT /purchase-orders/{id} under the version that was loaded. The branch and number stay.
 * Keys: F2 search, Enter adds the top match / moves to the next field, F10 saves, Esc closes the dialog.
 */
type Supplier = { id: string; name: string; code?: string };
type Line = { itemId: string; name: string; pack: string; qty: string; rate: string };
type Header = { supplier: Supplier | null; branchId: string; expected: string };
type Pick = { id: string; name: string; pack: string; manufacturer?: string };

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

export function NewPurchaseOrderPosScreen() {
  return <OrderScreen />;
}

export function EditPurchaseOrderScreen({ id }: { id: string }) {
  return <OrderScreen id={id} />;
}

function OrderScreen({ id }: { id?: string }) {
  const permissions = usePermissions();
  const canManage = permissions.has("purchase.order.manage");
  const options = useOrderOptions(canManage);
  const order = useOrder(canManage && id ? id : null);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div data-testid="po-denied">
        <Callout tone="warning">You don&rsquo;t have permission to create or change purchase orders. Ask the business owner if you need it.</Callout>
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
  if (id === "" || order.isError) {
    return (
      <Callout tone="critical" action={<Link href={ORDERS_HREF} className="text-[13px] text-ink underline">Back to purchase orders</Link>}>
        {id === "" ? "Pick an order from the list to change it." : problemMessage(order.error, "Couldn't open this purchase order.")}
      </Callout>
    );
  }
  // An edit starts from what the server has now, never from a cached copy: its version is what the save is checked against.
  if (!options.data || (id && (!order.data || !order.isFetchedAfterMount))) return <Skeleton className="h-64" />;
  return <PosOrder key={id ?? "new"} options={options.data} order={id ? order.data : undefined} />;
}

/** Holds on to the order as it was first loaded, so a background refetch can't swap the version under the person's edits. */
function PosOrder({ options, order: latest }: { options: PurchaseOrderOptions; order?: PurchaseOrderDetail }) {
  const [order] = useState(latest);
  if (order && !canEdit(order.status)) {
    return (
      <Callout tone="warning" action={<Link href={orderHref(order.id ?? "")} className="text-[13px] text-ink underline">Open the order</Link>}>
        <span data-testid="po-not-editable">Only a draft order can be changed. {order.docNo} is no longer a draft.</span>
      </Callout>
    );
  }
  return <OrderForm options={options} order={order} />;
}

function OrderForm({ options, order }: { options: PurchaseOrderOptions; order?: PurchaseOrderDetail }) {
  const router = useRouter();
  const eyebrow = useDocEyebrow("Purchase · Purchase orders");
  const branches = useMemo(() => options.branches ?? [], [options.branches]);
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  // An order being changed keeps its branch, and its expected date is checked against its own order date.
  const schema = useMemo(() => purchaseOrderFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: !order && branches.length > 1, today: order?.docDate }), [maxLines, notesMax, branches.length, order]);
  const backHref = order ? orderHref(order.id ?? "") : ORDERS_HREF;

  const [head, setHead] = useState<Header>(() =>
    order
      ? { supplier: { id: order.supplier?.id ?? "", name: order.supplier?.name ?? "", code: order.supplier?.code }, branchId: order.branchId ?? "", expected: order.expectedDate ?? "" }
      : { supplier: null, branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", expected: "" },
  );
  // A new order starts by choosing the supplier in this dialog; the Edit button reopens it.
  const [editing, setEditing] = useState(!order);
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const [lines, setLines] = useState<Line[]>(() => (order?.lines ?? []).map((l) => ({ itemId: l.itemId ?? "", name: l.itemName ?? "", pack: "", qty: trimDecimal(l.qty ?? ""), rate: trimDecimal(l.rate ?? "") })));
  const [notes, setNotes] = useState(order?.notes ?? "");
  const [stale, setStale] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const search = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);
  const create = useCreateOrder();
  const update = useUpdateOrder();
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

  const closeDialog = () => (head.supplier ? setEditing(false) : router.push(backHref));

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
    if (order) {
      try {
        await update.mutateAsync({
          id: order.id ?? "",
          version: order.version ?? 0,
          body: {
            supplierId: parsed.data.supplierId,
            expectedDate: parsed.data.expectedDate || undefined,
            notes: parsed.data.notes.trim() || undefined,
            lines: parsed.data.lines.map((l) => ({ itemId: l.itemId, qty: l.qty, rate: l.rate })),
          },
        });
        toast.success(`Purchase order ${order.docNo} saved.`);
        router.push(backHref);
      } catch (e) {
        setStale(isStale(e));
        setFormError(
          isApiError(e) && e.code === "COMMON_VERSION_CONFLICT"
            ? "Someone else changed this order just now. Reload to see the latest, then make your changes again."
            : orderErrorMessage(e, "Couldn't save the order. Try again."),
        );
      }
      return;
    }
    try {
      const created = await create.mutateAsync({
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
      toast.success(`Purchase order ${created.docNo} created as a draft.`);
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

  const branchName = order?.branchName ?? branches.find((b) => b.id === head.branchId)?.name ?? branches[0]?.name ?? "";
  const GRID = "grid-cols-[1.5rem_minmax(10rem,1fr)_6rem_7rem_7rem_2rem]";
  const num = "text-right tabular-nums";
  const busy = create.isPending || update.isPending;

  return (
    <div className="flex min-h-[calc(100dvh-8rem)] flex-col gap-4" data-testid="po-pos">
      <PageHeader
        eyebrow={eyebrow}
        title={order ? `Edit purchase order ${order.docNo}` : "New purchase order"}
        className="mb-3"
        actions={
          <>
            <Button variant="outline" onClick={() => router.push(backHref)}>{order ? "Discard changes" : "Cancel"}</Button>
            <Button variant="outline" onClick={() => { setLines([]); setQuery(""); setFormError(null); search.current?.focus(); }}>Clear lines</Button>
          </>
        }
      />

      {seriesError && (
        <Callout
          tone="critical"
          title="Order numbering isn't set up"
          action={<Link href={NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">Open Number series</Link>}
        >
          <span data-testid="po-series-error">{seriesError}</span>
        </Callout>
      )}
      {formError && (
        <Callout tone="critical" action={stale ? <Button variant="outline" size="sm" onClick={() => window.location.reload()}>Reload</Button> : undefined}>
          <span data-testid="pos-error">{formError}</span>
        </Callout>
      )}

      <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <div className="flex min-w-0 flex-col gap-1.5 sm:col-span-2">
          <span className="text-[12.5px] font-medium text-ink-2">Supplier</span>
          <span className="flex min-h-9 items-center justify-between gap-2 rounded-ctl pr-1 pl-3 shadow-[inset_0_0_0_1px_var(--line-2)]">
            <span className="min-w-0 truncate text-[14px] font-medium text-ink" data-testid="pos-supplier">{head.supplier?.name ?? "No supplier chosen"}</span>
            <Button variant="ghost" size="sm" onClick={() => setEditing(true)} data-testid="pos-edit">Edit order</Button>
          </span>
          {head.supplier && rates.isSuccess && agreed.size > 0 && <span className="text-[12.5px] text-ink-3">Rates are filled from this supplier&rsquo;s agreed rates where there is one.</span>}
        </div>
        <HeadValue label="PO number" value={order?.docNo ?? "Assigned on save"} />
        <HeadValue label="Deliver to" value={branchName || "—"} />
        <HeadValue label="Expected delivery" value={head.expected ? formatDate(head.expected) : "Not set"} />
      </Card>

      <section aria-label="Lines" className="rounded-card bg-raised shadow-[0_0_0_1px_var(--line)]">
        <div className="flex flex-wrap items-center gap-3 px-4 py-3.5">
          <div className="relative min-w-0 max-w-xl flex-1 basis-64">
            <Icon name="search" className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-ink-4" />
            <BarcodeInput ref={search} autoFocus placeholder="Scan a barcode or type a medicine name" aria-label="Find a medicine" className="h-9 pr-12 pl-9" data-testid="pos-search"
              onChange={(e) => { setQuery(e.target.value); setActive(0); }}
              onScan={(code) => { setQuery(""); void scan(code, true); }}
              onSubmitText={(text) => { if (matches[active]) add(matches[active]!); else void scan(text); }}
              onKeyDown={(e) => {
                if (e.key === "ArrowDown") { e.preventDefault(); setActive((a) => Math.min(a + 1, matches.length - 1)); }
                else if (e.key === "ArrowUp") { e.preventDefault(); setActive((a) => Math.max(a - 1, 0)); }
                else if (e.key === "Escape") setQuery("");
              }} />
            <span className="absolute top-1/2 right-2 -translate-y-1/2"><Kbd>F2</Kbd></span>
            {typed.length >= 2 && matches.length === 0 && (
              <p className="absolute inset-x-0 top-full z-10 mt-1 rounded-card bg-raised px-3 py-2 text-[13px] text-ink-3 shadow-pop" data-testid="pos-no-match">
                {searching ? "Searching…" : found.isError ? problemMessage(found.error, "Couldn't search the medicines.") : "No active medicine matches. Press Enter to try it as a barcode."}
              </p>
            )}
            {matches.length > 0 && (
              <ul aria-label="Matching medicines" className="absolute inset-x-0 top-full z-10 mt-1 overflow-hidden rounded-card bg-raised shadow-pop" data-testid="pos-matches">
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
          <span className="text-[12.5px] text-ink-3">{lines.length} of {maxLines} lines</span>
        </div>

        <div className="overflow-x-auto" ref={body}>
          {lines.length === 0 ? (
            <div className="border-t border-line px-4 py-10 text-center text-[13.5px] text-ink-3" data-testid="pos-empty">
              <p className="font-medium text-ink">No items yet</p>
              <p>Scan or search above, then press Enter.</p>
            </div>
          ) : (
            <>
              <div className={`grid min-w-[36rem] ${GRID} gap-x-2 border-y border-line bg-side px-4 py-2.5 text-[12px] text-ink-4`}>
                <span>#</span><span>Item</span><span className="text-right">Qty</span><span className="text-right">Rate</span><span className="text-right">Amount</span><span />
              </div>
              <ul className="min-w-[36rem] divide-y divide-line">
                {lines.map((l, i) => (
                  <li key={l.itemId} className={`grid ${GRID} items-center gap-x-2 px-4 py-2`} data-testid="pos-line">
                    <span className="text-[12px] tabular-nums text-ink-4">{i + 1}</span>
                    <span className="min-w-0">
                      <span className="block truncate text-[13.5px] font-medium text-ink">{l.name}</span>
                      {l.pack && <span className="block text-[12px] text-ink-4">{l.pack}</span>}
                    </span>
                    <Input data-cell={`${i}:0`} aria-label={`Quantity for ${l.name}`} inputMode="decimal" value={l.qty} onChange={(e) => set(i, { qty: e.target.value.replace(/[^\d.]/g, "") })} onKeyDown={(e) => cellKeys(e, i, 0)} className={`h-8 ${num}`} />
                    <Input data-cell={`${i}:1`} aria-label={`Rate for ${l.name}`} placeholder="0.00" inputMode="decimal" value={l.rate} onChange={(e) => set(i, { rate: e.target.value.replace(/[^\d.]/g, "") })} onKeyDown={(e) => cellKeys(e, i, 1)} className={`h-8 ${num}`} />
                    <span className={`${num} text-[13.5px] font-medium text-ink`}>{formatMoney(lineAmount(l.qty, l.rate) || "0")}</span>
                    <Button variant="ghost" size="sm" aria-label={`Remove ${l.name}`} onClick={() => setLines((c) => c.filter((_, k) => k !== i))}><Icon name="x" /></Button>
                  </li>
                ))}
              </ul>
            </>
          )}
        </div>
      </section>

      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
        <Card className="flex flex-col gap-3">
          <h2 className="text-[13.5px] font-medium text-ink">Instructions and notes</h2>
          <label htmlFor="po-notes" className="text-[12.5px] font-medium text-ink-2">Notes for the supplier (optional)</label>
          <Textarea id="po-notes" rows={3} value={notes} maxLength={notesMax + 50} onChange={(e) => setNotes(e.target.value)} data-testid="po-notes" />
          <span className="text-[12px] tabular-nums text-ink-4">{notes.length}/{notesMax}</span>
        </Card>
        <Card data-testid="pos-totals">
          <h2 className="mb-3 text-[13.5px] font-medium text-ink">Totals</h2>
          <dl className="flex flex-col gap-2 text-[13px]">
            <div className="flex justify-between"><dt className="text-ink-3">Lines</dt><dd className="tabular-nums text-ink-2">{lines.length}</dd></div>
            <div className="flex justify-between"><dt className="text-ink-3">Units</dt><dd className="tabular-nums text-ink-2">{units}</dd></div>
          </dl>
          <div className="mt-2.5 flex items-baseline justify-between border-t border-line-2 pt-2.5">
            <span className="text-[13px] text-ink-3">Order value</span>
            <span className="font-mono text-[30px] leading-none font-semibold tracking-[-0.03em] text-ink" data-testid="pos-total">{formatMoney(subtotal)}</span>
          </div>
          <p className="mt-3 text-[12px] text-ink-4">Rates are before GST. Tax and discounts are not part of a purchase order.</p>
        </Card>
      </div>

      <div className="sticky bottom-0 z-20 -mx-4 mt-auto flex flex-wrap items-center justify-end gap-x-4 gap-y-2 border-t border-line bg-paper px-4 py-3 sm:-mx-8 sm:px-8" data-testid="pos-sticky">
        <span className="mr-auto text-[12.5px] tabular-nums text-ink-3" data-testid="pos-footer-total">{units} units · Subtotal {formatMoney(subtotal)}</span>
        <span className="hidden text-[12px] text-ink-4 md:inline"><Kbd>F2</Kbd> search · <Kbd>Enter</Kbd> next field · <Kbd>↑</Kbd><Kbd>↓</Kbd> line · <Kbd>Ctrl</Kbd>+<Kbd>Del</Kbd> remove</span>
        <Button onClick={() => void save()} loading={busy} data-testid="pos-save">{order ? "Save changes" : "Save draft"} <Kbd className="text-current">F10</Kbd></Button>
      </div>

      {editing && (
        <OrderDialog
          head={head}
          branches={order ? [] : branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))}
          minDate={order?.docDate}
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

/** A header value that is shown, not typed. */
function HeadValue({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <span className="text-[12.5px] font-medium text-ink-2">{label}</span>
      <span className="flex min-h-9 items-center truncate rounded-ctl bg-sunken px-3 text-[13.5px] text-ink">{value}</span>
    </div>
  );
}

/** The header fields the endpoint takes: supplier (searched), branch (when there is more than one) and expected date (not before today). */
function OrderDialog({ head, branches, minDate, isNew, onClose, onSave }: { head: Header; branches: { value: string; label: string }[]; minDate?: string; isNew: boolean; onClose: () => void; onSave: (h: Header) => void }) {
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
            <DatePicker value={h.expected} onChange={(v) => setH({ ...h, expected: v })} min={minDate ?? today} placeholder="Pick a date" />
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
