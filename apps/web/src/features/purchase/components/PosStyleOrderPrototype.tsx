"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { toast } from "sonner";
import { Button, Card, DatePicker, Icon, Input, Kbd, Select, formatDate, formatMoney } from "@meno/ui";

/**
 * LOCAL PROTOTYPE, not for commit: the Add purchase order page in a counter-screen layout, limited to what the create
 * endpoint takes (POST /api/v1/purchase-orders): supplier, branch, expected date, notes and lines of medicine + qty +
 * rate (before GST). Demo data and local state only, nothing is sent. The only total is the subtotal (qty x rate), the
 * same one the server stores. Amounts are integer paise, never floats.
 * Keys: F2 search, Enter adds the top match / moves to the next field, F9 saves, Esc closes the dialog.
 */
type Demo = { id: string; name: string; pack: string; rate: string };
type Line = Demo & { qty: string };
type Header = { supplier: string; branch: string; expected: string };

const SUPPLIERS = ["Demo Distributors", "Sample Pharma Agency", "Test Wholesale Co"];
const BRANCHES = ["Main branch", "Second branch"];
const DEMO: Demo[] = [
  { id: "1", name: "Paracetamol 650 Tablet", pack: "Strip of 15", rate: "18.50" },
  { id: "2", name: "Amoxycillin 500 Capsule", pack: "Strip of 10", rate: "62.00" },
  { id: "3", name: "Cetirizine 10 Tablet", pack: "Strip of 10", rate: "14.25" },
  { id: "4", name: "Pantoprazole 40 Tablet", pack: "Strip of 15", rate: "71.40" },
  { id: "5", name: "ORS Powder", pack: "Sachet of 21", rate: "19.00" },
  { id: "6", name: "Metformin 500 Tablet", pack: "Strip of 20", rate: "22.80" },
];
const NOTES_MAX = 500;

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const P = (s: string): bigint => {
  const m = /^(\d+)(?:\.(\d{0,2}))?/.exec(s.trim());
  return m ? BigInt(m[1]!) * 100n + BigInt(((m[2] ?? "") + "00").slice(0, 2)) : 0n;
};
const N = (s: string): bigint => (/^\d+$/.test(s) ? BigInt(s) : 0n);
const money = (p: bigint) => formatMoney(`${p / 100n}.${String(p % 100n).padStart(2, "0")}`);

export function PosStyleOrderPrototype() {
  const router = useRouter();
  const [head, setHead] = useState<Header>({ supplier: "", branch: BRANCHES[0]!, expected: "" });
  // A new order starts by choosing the supplier in this dialog; the Edit button reopens it.
  const [editing, setEditing] = useState(true);
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const [lines, setLines] = useState<Line[]>([]);
  const [notes, setNotes] = useState("");
  const search = useRef<HTMLInputElement>(null);
  const body = useRef<HTMLDivElement>(null);

  const matches = useMemo(() => {
    const q = query.trim().toLowerCase();
    return q.length < 2 ? [] : DEMO.filter((d) => d.name.toLowerCase().includes(q)).slice(0, 6);
  }, [query]);
  const lineTotal = (l: Line) => P(l.rate) * N(l.qty);
  const subtotal = lines.reduce((a, l) => a + lineTotal(l), 0n);
  const units = lines.reduce((a, l) => a + N(l.qty), 0n);

  const add = (d: Demo) => {
    setLines((cur) => {
      const at = cur.findIndex((l) => l.id === d.id);
      return at >= 0 ? cur.map((l, i) => (i === at ? { ...l, qty: String(N(l.qty) + 1n) } : l)) : [...cur, { ...d, qty: "1" }];
    });
    setQuery("");
    setActive(0);
    requestAnimationFrame(() => search.current?.focus());
  };
  const closeDialog = () => (head.supplier ? setEditing(false) : router.push("/purchase/orders/"));
  const save = () => {
    if (!head.supplier) return setEditing(true);
    if (lines.length === 0) return toast.error("Add at least one medicine first.");
    if (lines.some((l) => N(l.qty) === 0n)) return toast.error("Every medicine needs a quantity.");
    toast.success(`Prototype only: ${lines.length} lines, subtotal ${money(subtotal)}. Nothing was saved.`);
  };

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && editing) closeDialog();
      else if (e.key === "F2") {
        e.preventDefault();
        search.current?.focus();
      } else if (e.key === "F9") {
        e.preventDefault();
        save();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  });

  const set = (i: number, patch: Partial<Line>) => setLines((cur) => cur.map((l, k) => (k === i ? { ...l, ...patch } : l)));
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

  const GRID = "grid-cols-[1.5rem_minmax(10rem,1fr)_5rem_6rem_6.5rem_2rem]";
  const num = "text-right tabular-nums";

  return (
    <div className="flex min-h-[calc(100dvh-8rem)] flex-col gap-3" data-testid="po-pos-prototype">
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2 rounded-card px-4 py-3 text-[13px] shadow-[inset_0_0_0_1px_var(--line)]">
        <h1 className="text-[15px] font-medium text-ink">New purchase order</h1>
        <span className="rounded-full px-2 py-0.5 text-[12px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]">Prototype · not saved</span>
        <span className="text-ink-3">PO no. <span className="text-ink">assigned on save</span></span>
        <span className="font-medium text-ink" data-testid="pos-supplier">{head.supplier || "No supplier chosen"}</span>
        <span className="text-ink-3">Branch <span className="text-ink">{head.branch}</span></span>
        <span className="text-ink-3">Expected <span className="text-ink">{head.expected ? formatDate(head.expected) : "Not set"}</span></span>
        <Button variant="outline" size="sm" className="ml-auto" onClick={() => setEditing(true)} data-testid="pos-edit">Edit order</Button>
      </div>

      <div className="grid flex-1 gap-3 xl:grid-cols-[minmax(0,1fr)_16rem]">
        <Card className="flex min-w-0 flex-col gap-3 p-0">
          <div className="relative px-3 pt-3">
            <Icon name="search" className="pointer-events-none absolute left-6 top-1/2 mt-1.5 -translate-y-1/2 text-ink-4" />
            <Input ref={search} autoFocus value={query} placeholder="Scan a barcode or type a medicine name" aria-label="Find a medicine" className="h-11 pl-9 text-[15px]" data-testid="pos-search"
              onChange={(e) => { setQuery(e.target.value); setActive(0); }}
              onKeyDown={(e) => {
                if (e.key === "ArrowDown") { e.preventDefault(); setActive((a) => Math.min(a + 1, matches.length - 1)); }
                else if (e.key === "ArrowUp") { e.preventDefault(); setActive((a) => Math.max(a - 1, 0)); }
                else if (e.key === "Enter" && matches[active]) { e.preventDefault(); add(matches[active]!); }
                else if (e.key === "Escape") setQuery("");
              }} />
            <span className="absolute right-6 top-1/2 mt-1.5 -translate-y-1/2"><Kbd>F2</Kbd></span>
            {matches.length > 0 && (
              <ul aria-label="Matching medicines" className="absolute inset-x-3 top-full z-10 mt-1 overflow-hidden rounded-card bg-raised shadow-pop" data-testid="pos-matches">
                {matches.map((m, i) => (
                  <li key={m.id}>
                    <Button type="button" variant="ghost" aria-current={i === active} onMouseEnter={() => setActive(i)} onClick={() => add(m)} className={`h-auto w-full justify-between gap-3 rounded-none px-3 py-2 text-left text-[13.5px] font-normal ${i === active ? "bg-hover" : ""}`}>
                      <span className="text-ink">{m.name}</span>
                      <span className="text-[12.5px] text-ink-3">{m.pack} · {formatMoney(m.rate)}</span>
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
                  <li key={l.id} className={`grid ${GRID} items-center gap-x-2 px-3 py-2`} data-testid="pos-line">
                    <span className="text-[12.5px] tabular-nums text-ink-4">{i + 1}</span>
                    <span className="min-w-0">
                      <span className="block truncate text-[13.5px] text-ink">{l.name}</span>
                      <span className="block text-[12px] text-ink-3">{l.pack}</span>
                    </span>
                    <Input data-cell={`${i}:0`} aria-label={`Quantity for ${l.name}`} inputMode="decimal" value={l.qty} onChange={(e) => set(i, { qty: e.target.value.replace(/\D/g, "") })} onKeyDown={(e) => cellKeys(e, i, 0)} onFocus={(e) => e.target.select()} className={num} />
                    <Input data-cell={`${i}:1`} aria-label={`Rate for ${l.name}`} inputMode="decimal" value={l.rate} onChange={(e) => set(i, { rate: e.target.value.replace(/[^\d.]/g, "") })} onKeyDown={(e) => cellKeys(e, i, 1)} onFocus={(e) => e.target.select()} className={num} />
                    <span className={`${num} text-[13.5px] text-ink`}>{money(lineTotal(l))}</span>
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
              <div className="flex justify-between"><dt className="text-ink-3">Medicines</dt><dd className="tabular-nums text-ink">{lines.length}</dd></div>
              <div className="flex justify-between"><dt className="text-ink-3">Units</dt><dd className="tabular-nums text-ink">{String(units)}</dd></div>
            </dl>
            <div className="flex items-baseline justify-between border-t border-line pt-3">
              <span className="text-[13px] text-ink-3">Subtotal</span>
              <span className="text-[24px] font-medium tabular-nums text-ink" data-testid="pos-total">{money(subtotal)}</span>
            </div>
            <p className="text-[12px] text-ink-3">Rates are before GST. Tax and discounts are not part of a purchase order.</p>
          </Card>
          <Button variant="outline" onClick={() => { setLines([]); setQuery(""); search.current?.focus(); }}>Clear order</Button>
        </aside>
      </div>

      <div className="sticky bottom-0 z-20 -mx-4 mt-auto flex flex-col gap-2 border-t border-line bg-paper px-4 pt-2 pb-2 sm:-mx-6 sm:px-6" data-testid="pos-sticky">
        <div className="flex items-center justify-between gap-4 text-[13px] font-medium text-ink" data-testid="pos-footer-total">
          <span>Total</span>
          <span className="tabular-nums">{String(units)} units</span>
          <span className="tabular-nums">Subtotal {money(subtotal)}</span>
        </div>
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <label htmlFor="po-notes" className="text-[12px] font-medium uppercase tracking-wide text-ink-3">Notes</label>
          <Input id="po-notes" value={notes} maxLength={NOTES_MAX} onChange={(e) => setNotes(e.target.value)} placeholder="Notes for the supplier (optional)" className="flex-1" />
          <span className="text-[12px] tabular-nums text-ink-4">{notes.length}/{NOTES_MAX}</span>
          <Button onClick={save} data-testid="pos-save">Save draft <Kbd>F9</Kbd></Button>
        </div>
        <p className="text-[12px] text-ink-3"><Kbd>F2</Kbd> search · <Kbd>Enter</Kbd> next field · <Kbd>↑</Kbd><Kbd>↓</Kbd> line · <Kbd>Ctrl</Kbd>+<Kbd>Del</Kbd> remove</p>
      </div>

      {editing && <OrderDialog head={head} isNew={!head.supplier} onClose={closeDialog} onSave={(h) => { setHead(h); setEditing(false); requestAnimationFrame(() => search.current?.focus()); }} />}
    </div>
  );
}

const opts = (list: string[]) => list.map((v) => ({ value: v, label: v }));

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <label className="flex flex-col gap-1 text-[12px] text-ink-3">
      {label}
      {children}
    </label>
  );
}

/** The header fields the endpoint takes: supplier, branch and expected date (not before today). */
function OrderDialog({ head, isNew, onClose, onSave }: { head: Header; isNew: boolean; onClose: () => void; onSave: (h: Header) => void }) {
  const [h, setH] = useState(head);
  const today = iso(new Date());
  const title = isNew ? "New purchase order" : "Edit purchase order";
  return (
    <div className="fixed inset-0 z-40 flex items-start justify-center overflow-y-auto bg-ink/30 p-4 pt-16" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div role="dialog" aria-modal="true" aria-label={title} className="w-full max-w-lg rounded-dlg bg-raised p-5 shadow-pop" data-testid="pos-edit-dialog">
        <div className="mb-1 flex items-center justify-between">
          <h2 className="text-[15px] font-medium text-ink">{title}</h2>
          <Button variant="ghost" size="sm" aria-label="Close" onClick={onClose}><Icon name="x" /></Button>
        </div>
        {isNew && <p className="mb-4 text-[13px] text-ink-3">Choose the supplier to order from. You can change these later with Edit order.</p>}
        <div className="grid gap-3">
          <Field label="Supplier name *">
            <Select aria-label="Supplier name" value={h.supplier || undefined} onValueChange={(v) => setH({ ...h, supplier: v })} options={opts(SUPPLIERS)} placeholder="Choose a supplier" />
          </Field>
          <Field label="Branch">
            <Select aria-label="Branch" value={h.branch} onValueChange={(v) => setH({ ...h, branch: v })} options={opts(BRANCHES)} />
          </Field>
          <Field label="Expected date (optional)">
            <DatePicker value={h.expected} onChange={(v) => setH({ ...h, expected: v })} min={today} placeholder="Pick a date" />
          </Field>
        </div>
        <div className="mt-5 flex justify-end gap-2">
          <Button variant="outline" onClick={onClose}>{isNew ? "Back to orders" : "Cancel"}</Button>
          <Button onClick={() => onSave(h)} disabled={!h.supplier} data-testid="pos-edit-save">{isNew ? "Start order" : "Update purchase order"}</Button>
        </div>
      </div>
    </div>
  );
}
