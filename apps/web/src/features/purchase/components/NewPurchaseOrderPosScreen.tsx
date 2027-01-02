"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { PurchaseOrderDetail, PurchaseOrderOptions } from "@marunthagam/api-client";
import { BarcodeInput, Button, Callout, ConfirmDialog, DatePicker, Field, Icon, Input, Kbd, Select, Skeleton, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { purchaseOrderFormFor } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { BillingFrame } from "@/components/BillingFrame";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { PartyFacts } from "@/components/PartyFacts";
import { PartyPanel } from "@/components/PartyPanel";
import { PickedParty } from "@/components/PickedParty";
import { useLookupBarcode } from "@/features/catalog/addQueries";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useSupplier, useSuppliers } from "@/features/party/queries";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { FieldRow } from "@/components/FieldRow";
import { useCreateOrder, useOrder, useOrderOptions, useRateLookup, useUpdateOrder } from "../queries";
import { ORDERS_HREF, canEdit, isStale, lineAmount, orderErrorMessage, orderHref, orderSubtotal, trimDecimal } from "../utils";
import { SearchPicker } from "./SearchPicker";

/**
 * Add purchase order (/purchase/orders/new, PUR-01), typed like a counter bill: lines on the left, supplier, notes and total beside them. The same API and rules as the form version, laid out for keyboard entry. Supplier, branch and expected date are chosen in a dialog; medicines are found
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
  const [setupNeed, setSetupNeed] = useState<SetupNeed>("numbering");
  const search = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);
  const create = useCreateOrder();
  const update = useUpdateOrder();
  const key = useIdempotencyKey();
  const busy = create.isPending || update.isPending;
  const [started, setStarted] = useState(false);
  const [leaving, setLeaving] = useState(false);
  const [opened] = useState(() => JSON.stringify([lines, notes, head]));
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
      const missing = setupNeedOf(e);
      if (missing) {
        setSetupNeed(missing);
        return setSeriesError(orderErrorMessage(e, "Numbering for purchase orders isn't set up."));
      }
      setFormError(orderErrorMessage(e, "Couldn't create the order. Try again."));
    }
  };

  // The grid keys of KEYBOARD_SHORTCUTS.md: F2 item search, F10 save (F9 is the payment panel on sales screens).
  useGridShortcuts({ item: () => search.current?.focus(), party: () => setEditing(true), save: () => void save() }, !editing && !leaving && !busy);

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

  const toSearch = () => requestAnimationFrame(() => search.current?.focus());
  const dirty = JSON.stringify([lines, notes, head]) !== opened;

  return (
    <>
      <BillingFrame
        title={order ? `Edit purchase order ${order.docNo}` : "New purchase order"}
        dirty={dirty}
        party={head.supplier?.name}
        meta={order ? undefined : "Numbered when saved"}
        onSubmit={() => void save()}
        onCancel={() => (dirty ? setLeaving(true) : router.push(backHref))}
        headActions={lines.length > 0 && <Button type="button" variant="ghost" size="sm" onClick={() => { setLines([]); setQuery(""); setFormError(null); toSearch(); }}>Clear lines</Button>}
        error={formError}
        errorTestId="pos-error"
        notices={(seriesError || stale) && (
          <>
            {seriesError && (
              <SetupNotice
                tone="critical"
                title={setupNeed === "numbering" ? "Order numbering isn't set up" : "One thing is missing"} need={setupNeed} branchId={undefined} onAdded={() => setSeriesError(null)}>
                <span data-testid="po-series-error">{seriesError}</span>
              </SetupNotice>
            )}
            {stale && <Button type="button" variant="outline" size="sm" className="self-start" onClick={() => window.location.reload()}>Reload</Button>}
          </>
        )}
        search={
          <div className="relative min-w-0">
            <Icon name="search" className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-ink-4" />
            <BarcodeInput ref={search} autoFocus placeholder="Scan a barcode or type a medicine name" aria-label="Find a medicine" className="h-9 pr-12 pl-9" data-testid="pos-search"
              onChange={(e) => { setQuery(e.target.value); setActive(0); }}
              onScan={(code) => { setQuery(""); void scan(code, true); }}
              onSubmitText={(text) => { if (matches[active]) add(matches[active]!); else void scan(text); }}
              onKeyDown={(e) => {
                if (e.key === "ArrowDown") { e.preventDefault(); setActive((a) => Math.min(a + 1, matches.length - 1)); }
                else if (e.key === "ArrowUp") { e.preventDefault(); setActive((a) => Math.max(a - 1, 0)); }
                else if (e.key === "Escape" && query) { e.preventDefault(); setQuery(""); }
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
        }
        emptyText="Scan or search above, then press Enter."
        keys="F2 search · F3 supplier · Enter next field · ↑ ↓ line · Ctrl+Delete remove"
        side={
          <>
            <PartyPanel title="Supplier" name={head.supplier?.name} nameTestId="pos-supplier" onChange={() => setEditing(true)} changeTestId="pos-edit">
              <p>Deliver to {branchName || "—"}</p>
              <p>{head.expected ? `Expected by ${formatDate(head.expected)}` : "No expected date"}</p>
              {head.supplier && rates.isSuccess && agreed.size > 0 && <p>Rates start from this supplier&rsquo;s agreed rates.</p>}
            </PartyPanel>
            <PosPanel title="Notes for the supplier">
              <Textarea id="po-notes" aria-label="Notes for the supplier" rows={2} value={notes} maxLength={notesMax + 50} onChange={(e) => setNotes(e.target.value)} data-testid="po-notes" />
              <span className="text-[12px] tabular-nums text-ink-3">{notes.length} / {notesMax}</span>
            </PosPanel>
          </>
        }
        totals={[{ label: "Lines", value: `${lines.length} of ${maxLines}` }, { label: "Units", value: String(units) }]}
        totalsTestId="pos-totals"
        totalLabel="Order value"
        total={formatMoney(subtotal)}
        totalTestId="pos-total"
        note="Rates are before GST. Tax and discounts are not part of a purchase order."
        submitLabel={order ? "Save changes" : "Save draft"}
        submitTestId="pos-save"
        saving={busy}
        data-testid="po-pos"
      >
        {lines.length > 0 && (
          <div className="overflow-x-auto" ref={body}>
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
                    <Button type="button" variant="ghost" size="sm" aria-label={`Remove ${l.name}`} onClick={() => setLines((c) => c.filter((_, k) => k !== i))}><Icon name="x" /></Button>
                  </li>
                ))}
              </ul>
          </div>
        )}
      </BillingFrame>
      <OrderDialog
        key={String(editing)}
        open={editing}
        started={Boolean(order) || started}
        head={head}
        branches={order ? [] : branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))}
        minDate={order?.docDate}
        onClose={() => { if (!head.supplier) return router.push(backHref); setEditing(false); toSearch(); }}
        onSave={(h) => {
          if (h.supplier?.id !== head.supplier?.id) key.reset();
          setHead(h);
          setStarted(true);
          setEditing(false);
          toSearch();
        }}
      />
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Leave without saving?" description="What you typed on this order will be lost." confirmLabel="Discard" cancelLabel="Keep editing" tone="destructive" onConfirm={() => router.push(backHref)} />
    </>
  );
}

type DialogProps = { open: boolean; started: boolean; head: Header; branches: { value: string; label: string }[]; minDate?: string; onClose: () => void; onSave: (h: Header) => void };

/** The first step: the supplier (searched, with their details), branch (when there is more than one) and expected date (not before today). */
function OrderDialog({ open, started, head, branches, minDate, onClose, onSave }: DialogProps) {
  const [h, setH] = useState(head);
  const [tried, setTried] = useState(false);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const hits = useSuppliers({ q, active: true }, 0);
  const supplier = useSupplier(h.supplier?.id ?? "").data;
  const today = iso(new Date());
  const needsBranch = branches.length > 1;
  const ready = Boolean(h.supplier) && (!needsBranch || Boolean(h.branchId));
  return (
    <BillingSetupDialog
      open={open}
      started={started}
      title="New purchase order"
      changeTitle="Supplier and delivery"
      description="Choose the supplier to order from, check their details, then add the medicines."
      startLabel="Create order"
      onStart={() => (ready ? onSave(h) : setTried(true))}
      onClose={onClose}
      data-testid="pos-edit-dialog"
      startTestId="pos-edit-save"
    >
          {h.supplier ? (
            <PickedParty label="Supplier" name={h.supplier.name} code={h.supplier.code} onChange={() => { setH({ ...h, supplier: null }); setText(""); }} testId="po-supplier">
              <PartyFacts facts={[
                ["GSTIN", supplier?.gstin ?? (supplier ? "Not saved" : "…")],
                ["Phone", supplier?.phone ?? (supplier ? "Not saved" : "…")],
                ["Credit days", supplier ? (supplier.creditDays ?? "Not set") : "…"],
              ]} />
            </PickedParty>
          ) : (
            <SearchPicker
              label="Supplier"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="po-supplier-picker"
              text={text}
              onTextChange={setText}
              hits={hits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
              searching={hits.isFetching}
              active
              error={hits.isError ? problemMessage(hits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches." emptyAdd="supplier"
              onPick={(id) => {
                const s = hits.data?.items?.find((x) => x.id === id);
                if (!s?.id) return;
                setH({ ...h, supplier: { id: s.id, name: s.name ?? "", code: s.code } });
                setTimeout(() => document.querySelector<HTMLElement>("[data-billing-start]")?.focus(), 0);
              }}
              required
              fieldError={tried && !h.supplier ? "Choose the supplier." : undefined}
            />
          )}
          <FieldRow className="sm:grid-cols-2">
            {needsBranch && (
              <Field label="Deliver to (branch)" required error={tried && !h.branchId ? "Choose a branch." : undefined}>
                <Select value={h.branchId || undefined} onValueChange={(v) => setH({ ...h, branchId: v })} options={branches} placeholder="Choose a branch" />
              </Field>
            )}
            <Field label="Expected by" optional>
              <DatePicker value={h.expected} onChange={(v) => setH({ ...h, expected: v })} min={minDate ?? today} placeholder="Pick a date" />
            </Field>
          </FieldRow>
    </BillingSetupDialog>
  );
}
