"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Field, Input, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate } from "@marunthagam/ui";
import { useGoodsReceipts } from "@/features/purchase/grnQueries";
import { useCompleteReceiptCheck, useReceiptCheck, useReceiptScan, useRemoveReceiptScan, useStartReceiptCheck } from "../grnQueries";
import { checkErrorMessage, outcomeView } from "../utils";

/**
 * GRN check-in (the "Goods received" tab of /wholesale/dispatch/check, WHS-19): pick a goods received note, scan every
 * medicine and batch as it is shelved and type the rack it goes on, and see at once what matches, what is short and what
 * is extra. Several checkers can work in the same check; the screen reloads every few seconds. The check can be
 * completed only when everything matches. Needs purchase.grn-check.view; scanning needs purchase.grn-check.manage.
 */
export function GrnCheckPanel({ canManage }: { canManage: boolean }) {
  const notes = useGoodsReceipts({ status: "DRAFT" }, 0);
  const [receiptId, setReceiptId] = useState<string | null>(null);
  const rows = notes.data?.items ?? [];
  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(0,320px)_1fr]">
      <section aria-label="Goods received notes" className="flex flex-col gap-2" data-testid="gchk-notes">
        <h2 className="text-[13px] font-medium text-ink-2">Waiting to be put on racks</h2>
        {notes.isPending ? (
          <Skeleton className="h-32" />
        ) : notes.isError ? (
          <Callout tone="critical">{checkErrorMessage(notes.error, "Couldn't load the goods received notes.")}</Callout>
        ) : rows.length === 0 ? (
          <p className="text-[13.5px] text-ink-3" data-testid="gchk-empty">No goods received notes. Record one under Purchases first.</p>
        ) : (
          <ul className="flex flex-col gap-1">
            {rows.map((n) => (
              <li key={n.id}>
                <button
                  type="button"
                  onClick={() => setReceiptId(n.id ?? null)}
                  aria-pressed={receiptId === n.id}
                  data-testid="gchk-pick"
                  className={`w-full rounded-tile border px-3 py-2 text-left text-[13.5px] ${receiptId === n.id ? "border-ink bg-surface-2" : "border-hairline hover:bg-surface-2"}`}
                >
                  <span className="font-medium text-ink">{n.docNo}</span>
                  <span className="ml-2 text-ink-3">{n.supplierName}</span>
                  <span className="block text-[12px] text-ink-3">
                    {n.lineCount} medicine{n.lineCount === 1 ? "" : "s"} · {formatDate(n.docDate)}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
      {receiptId ? <ReceiptCheck key={receiptId} receiptId={receiptId} canManage={canManage} /> : <p className="text-[13.5px] text-ink-3" data-testid="gchk-pick-first">Choose a goods received note to start checking.</p>}
    </div>
  );
}

function ReceiptCheck({ receiptId, canManage }: { receiptId: string; canManage: boolean }) {
  const check = useReceiptCheck(receiptId);
  const c = check.data;
  const start = useStartReceiptCheck(receiptId);
  if (check.isPending) return <Skeleton className="h-64" />;
  if (check.isError) return <Callout tone="critical">{checkErrorMessage(check.error, "Couldn't open this check.")}</Callout>;
  if (!c) {
    return (
      <div className="flex flex-col items-start gap-3" data-testid="gchk-not-started">
        <p className="text-[13.5px] text-ink-2">Nobody has started checking this goods received note.</p>
        {canManage && (
          <Button onClick={() => start.mutate(undefined, { onError: (e) => toast.error(checkErrorMessage(e, "Couldn't start the check.")) })} loading={start.isPending} data-testid="gchk-start">
            Start checking
          </Button>
        )}
      </div>
    );
  }
  return <Check detail={c} receiptId={receiptId} canManage={canManage} />;
}

type Detail = NonNullable<ReturnType<typeof useReceiptCheck>["data"]>;

function Check({ detail: c, receiptId, canManage }: { detail: Detail; receiptId: string; canManage: boolean }) {
  const checkId = c.id ?? "";
  const scan = useReceiptScan(receiptId, checkId);
  const remove = useRemoveReceiptScan(receiptId, checkId);
  const complete = useCompleteReceiptCheck(receiptId, checkId);
  const [code, setCode] = useState("");
  const [batch, setBatch] = useState("");
  const [rack, setRack] = useState("");
  const [qty, setQty] = useState("");
  const [alert, setAlert] = useState<{ tone: "success" | "warning" | "critical"; text: string } | null>(null);
  const codeRef = useRef<HTMLInputElement>(null);
  const open = c.status === "OPEN";
  const racks = c.racks ?? [];
  useEffect(() => codeRef.current?.focus(), []);

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!code.trim() || !batch.trim() || !rack.trim()) return;
    scan.mutate(
      { code: code.trim(), batchNo: batch.trim(), rackCode: rack.trim(), qty: qty.trim() || undefined },
      {
        onSuccess: (r) => {
          setAlert({ tone: r.outcome === "MATCH" ? "success" : r.outcome === "SHORT" ? "warning" : "critical", text: r.message ?? "" });
          setCode("");
          setQty("");
          codeRef.current?.focus(); // the next strip: barcode first, batch and rack are kept for the same lot
        },
        onError: (err) => setAlert({ tone: "critical", text: checkErrorMessage(err, "Couldn't save this scan.") }),
      },
    );
  };

  return (
    <section className="flex min-w-0 flex-col gap-4" aria-label="Check" data-testid="gchk-panel">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-[15px] font-medium text-ink">
          Note {c.receiptNo} <span className="text-ink-3">· {c.supplierName}</span>
        </h2>
        <Badge tint={c.status === "COMPLETED" ? "green" : "amber"}>{c.status === "COMPLETED" ? "Checked" : "Checking"}</Badge>
        {(c.checkers ?? []).length > 0 && (
          <span className="text-[12.5px] text-ink-3" data-testid="gchk-checkers">
            Checkers: {(c.checkers ?? []).join(", ")}
          </span>
        )}
      </div>

      {open && canManage && (
        <form onSubmit={submit} className="grid gap-3 sm:grid-cols-[2fr_1.4fr_1fr_0.8fr_auto] sm:items-end" data-testid="gchk-form">
          <Field label="Barcode or item code">
            <Input ref={codeRef} value={code} onChange={(e) => setCode(e.target.value)} maxLength={48} autoComplete="off" data-testid="gchk-code" />
          </Field>
          <Field label="Batch number">
            <Input value={batch} onChange={(e) => setBatch(e.target.value)} maxLength={30} autoComplete="off" data-testid="gchk-batch" />
          </Field>
          <Field label="Rack" hint={racks.length === 0 ? "No racks yet: add them under Inventory." : undefined}>
            <Input value={rack} onChange={(e) => setRack(e.target.value)} maxLength={20} autoComplete="off" list="gchk-racks" data-testid="gchk-rack" />
          </Field>
          <datalist id="gchk-racks">
            {racks.map((r) => (
              <option key={r.id} value={r.code}>
                {r.name}
              </option>
            ))}
          </datalist>
          <Field label="Quantity" optional>
            <Input value={qty} onChange={(e) => setQty(e.target.value)} inputMode="decimal" placeholder="1" data-testid="gchk-qty" />
          </Field>
          <Button type="submit" loading={scan.isPending} data-testid="gchk-scan">
            Add scan
          </Button>
        </form>
      )}
      {alert && (
        <div role="status" data-testid="gchk-alert">
          <Callout tone={alert.tone}>{alert.text}</Callout>
        </div>
      )}

      <Table aria-label="Expected and scanned" data-testid="gchk-rows">
        <THead>
          <tr>
            <Th>Medicine</Th>
            <Th>Batch</Th>
            <Th numeric>To shelve</Th>
            <Th numeric>Scanned</Th>
            <Th>Racks</Th>
            <Th>Result</Th>
          </tr>
        </THead>
        <TBody>
          {(c.rows ?? []).map((r) => {
            const v = outcomeView(r.outcome, "note");
            return (
              <Tr key={`${r.itemId}|${r.batchNo}`}>
                <Td>
                  {r.itemName}
                  {r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}
                </Td>
                <Td>
                  <span className="font-mono text-[12.5px]">{r.batchNo}</span>
                </Td>
                <Td numeric>{r.expected}</Td>
                <Td numeric>{r.scanned}</Td>
                <Td>{(r.racks ?? []).join(", ") || "–"}</Td>
                <Td>
                  <Badge tint={v.tint}>{v.label}</Badge>
                </Td>
              </Tr>
            );
          })}
        </TBody>
      </Table>

      <details open className="text-[13.5px]">
        <summary className="cursor-pointer text-ink-2">Scans ({(c.scans ?? []).length})</summary>
        {(c.scans ?? []).length === 0 ? (
          <p className="mt-2 text-ink-3">Nothing scanned yet.</p>
        ) : (
          <ul className="mt-2 flex flex-col gap-1" data-testid="gchk-scans">
            {(c.scans ?? []).map((s) => (
              <li key={s.id} className="flex flex-wrap items-center gap-2 border-b border-hairline py-1.5">
                <span className="text-ink">{s.itemName}</span>
                <span className="font-mono text-[12px] text-ink-3">{s.batchNo}</span>
                <span className="text-ink-2">× {s.qty}</span>
                <Badge tint="slate">Rack {s.rackCode}</Badge>
                <span className="text-[12px] text-ink-3">{s.scannedByName}</span>
                {open && canManage && (
                  <Button size="sm" variant="outline" className="ml-auto" onClick={() => remove.mutate(s.id ?? "", { onError: (e) => toast.error(checkErrorMessage(e, "Couldn't remove this scan.")) })} data-testid="gchk-remove">
                    Remove
                  </Button>
                )}
              </li>
            ))}
          </ul>
        )}
      </details>

      {open && canManage && (
        <div className="flex items-center gap-3">
          <Button
            disabled={!c.allMatch}
            loading={complete.isPending}
            onClick={() =>
              complete.mutate(c.version ?? 0, {
                onSuccess: () => toast.success("Check completed. The goods are on their racks."),
                onError: (e) => toast.error(checkErrorMessage(e, "Couldn't complete the check.")),
              })
            }
            data-testid="gchk-complete"
          >
            Complete check
          </Button>
          {!c.allMatch && <span className="text-[12.5px] text-ink-3">Every medicine and batch must match the note before you can complete.</span>}
        </div>
      )}
    </section>
  );
}
