"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Field, Input, ListPage, Skeleton, Table, TBody, Td, Th, THead, Tabs, TabsContent, TabsList, TabsTrigger, Tr, formatDate } from "@marunthagam/ui";
import { useChallans } from "@/features/delivery-challans/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { useChallanCheck, useCompleteCheck, useRemoveScan, useScan, useStartCheck } from "../queries";
import { checkErrorMessage, outcomeView } from "../utils";
import { GrnCheckPanel } from "./GrnCheckPanel";

/**
 * Dispatch checking (/wholesale/dispatch/check, WHS-19): pick a packed delivery challan, scan every medicine and batch
 * (a barcode scanner types the code and presses Enter), and see at once what matches, what is short and what is extra.
 * Several checkers can work in the same check on their own phones or PCs; the screen reloads every few seconds. The check
 * can be completed only when everything matches, and the checkers' names go on the packing slip. Needs
 * sales.dispatch-check.view; scanning needs sales.dispatch-check.manage. The "Goods received" tab is the same scan for
 * goods coming in, with a rack per scan (purchase.grn-check.view / .manage).
 */
export function DispatchCheckScreen() {
  const permissions = usePermissions();
  const canDispatch = permissions.has("sales.dispatch-check.view") && permissions.has("sales.challan.view");
  const canGoods = permissions.has("purchase.grn-check.view") && permissions.has("purchase.grn.view");
  const header = { eyebrow: "Wholesale", title: "Dispatch checking", description: "Scan every medicine and batch of a packed parcel against its challan before it leaves, and goods coming in against their note." };

  if (!permissions.isPending && !permissions.isError && !canDispatch && !canGoods) {
    return (
      <ListPage {...header}>
        <div data-testid="dchk-denied">
          <Callout tone="warning">You don&rsquo;t have permission to check dispatches. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }
  // While permissions load (or fail to load) both tabs are offered; the API refuses what the person may not do.
  const showDispatch = canDispatch || permissions.isPending || permissions.isError;
  const showGoods = canGoods || permissions.isPending || permissions.isError;
  return (
    <ListPage {...header}>
      <Tabs defaultValue={showDispatch ? "dispatch" : "goods"}>
        <TabsList aria-label="What to check">
          {showDispatch && <TabsTrigger value="dispatch" data-testid="dchk-tab-dispatch">Dispatch</TabsTrigger>}
          {showGoods && <TabsTrigger value="goods" data-testid="dchk-tab-goods">Goods received</TabsTrigger>}
        </TabsList>
        {showDispatch && (
          <TabsContent value="dispatch">
            <DispatchTab canManage={permissions.has("sales.dispatch-check.manage")} />
          </TabsContent>
        )}
        {showGoods && (
          <TabsContent value="goods">
            <GrnCheckPanel canManage={permissions.has("purchase.grn-check.manage")} />
          </TabsContent>
        )}
      </Tabs>
    </ListPage>
  );
}

function DispatchTab({ canManage }: { canManage: boolean }) {
  const packed = useChallans({ status: "PACKED" }, 0);
  const [challanId, setChallanId] = useState<string | null>(null);
  const rows = packed.data?.items ?? [];
  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(0,320px)_1fr]">
      <section aria-label="Packed challans" className="flex flex-col gap-2" data-testid="dchk-challans">
        <h2 className="text-[13px] font-medium text-ink-2">Waiting to be checked</h2>
        {packed.isPending ? (
          <Skeleton className="h-32" />
        ) : packed.isError ? (
          <Callout tone="critical">{checkErrorMessage(packed.error, "Couldn't load the packed challans.")}</Callout>
        ) : rows.length === 0 ? (
          <p className="text-[13.5px] text-ink-3" data-testid="dchk-empty">No packed challans. Pack an order first.</p>
        ) : (
          <ul className="flex flex-col gap-1">
            {rows.map((c) => (
              <li key={c.id}>
                <button
                  type="button"
                  onClick={() => setChallanId(c.id ?? null)}
                  aria-pressed={challanId === c.id}
                  data-testid="dchk-pick"
                  className={`w-full rounded-tile border px-3 py-2 text-left text-[13.5px] ${challanId === c.id ? "border-ink bg-surface-2" : "border-hairline hover:bg-surface-2"}`}
                >
                  <span className="font-medium text-ink">{c.docNo}</span>
                  <span className="ml-2 text-ink-3">{c.customerName}</span>
                  <span className="block text-[12px] text-ink-3">
                    {c.parcels} parcel{c.parcels === 1 ? "" : "s"} · {c.lineCount} medicine{c.lineCount === 1 ? "" : "s"} · {formatDate(c.docDate)}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
      {challanId ? <CheckPanel key={challanId} challanId={challanId} canManage={canManage} onDone={() => void packed.refetch()} /> : <p className="text-[13.5px] text-ink-3" data-testid="dchk-pick-first">Choose a challan to start checking.</p>}
    </div>
  );
}

function CheckPanel({ challanId, canManage, onDone }: { challanId: string; canManage: boolean; onDone: () => void }) {
  const check = useChallanCheck(challanId);
  const c = check.data;
  const start = useStartCheck(challanId);
  if (check.isPending) return <Skeleton className="h-64" />;
  if (check.isError) return <Callout tone="critical">{checkErrorMessage(check.error, "Couldn't open this check.")}</Callout>;
  if (!c) {
    return (
      <div className="flex flex-col items-start gap-3" data-testid="dchk-not-started">
        <p className="text-[13.5px] text-ink-2">Nobody has started checking this challan.</p>
        {canManage && (
          <Button onClick={() => start.mutate(undefined, { onError: (e) => toast.error(checkErrorMessage(e, "Couldn't start the check.")) })} loading={start.isPending} data-testid="dchk-start">
            Start checking
          </Button>
        )}
      </div>
    );
  }
  return <Check detail={c} challanId={challanId} canManage={canManage} onDone={onDone} />;
}

type Detail = NonNullable<ReturnType<typeof useChallanCheck>["data"]>;

function Check({ detail: c, challanId, canManage, onDone }: { detail: Detail; challanId: string; canManage: boolean; onDone: () => void }) {
  const checkId = c.id ?? "";
  const scan = useScan(challanId, checkId);
  const remove = useRemoveScan(challanId, checkId);
  const complete = useCompleteCheck(challanId, checkId);
  const [code, setCode] = useState("");
  const [batch, setBatch] = useState("");
  const [qty, setQty] = useState("");
  const [alert, setAlert] = useState<{ tone: "success" | "warning" | "critical"; text: string } | null>(null);
  const codeRef = useRef<HTMLInputElement>(null);
  const open = c.status === "OPEN";
  useEffect(() => codeRef.current?.focus(), []);

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!code.trim() || !batch.trim()) return;
    scan.mutate(
      { code: code.trim(), batchNo: batch.trim(), qty: qty.trim() || undefined },
      {
        onSuccess: (r) => {
          setAlert({ tone: r.outcome === "MATCH" ? "success" : r.outcome === "SHORT" ? "warning" : "critical", text: r.message ?? "" });
          setCode("");
          setQty("");
          codeRef.current?.focus(); // the next strip: barcode first, batch is kept for the same lot
        },
        onError: (err) => setAlert({ tone: "critical", text: checkErrorMessage(err, "Couldn't save this scan.") }),
      },
    );
  };

  return (
    <section className="flex min-w-0 flex-col gap-4" aria-label="Check" data-testid="dchk-panel">
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-[15px] font-medium text-ink">
          Challan {c.challanNo} <span className="text-ink-3">· {c.customerName}</span>
        </h2>
        <Badge tint={c.status === "COMPLETED" ? "green" : "amber"}>{c.status === "COMPLETED" ? "Checked" : "Checking"}</Badge>
        {(c.checkers ?? []).length > 0 && (
          <span className="text-[12.5px] text-ink-3" data-testid="dchk-checkers">
            Checkers: {(c.checkers ?? []).join(", ")}
          </span>
        )}
      </div>

      {open && canManage && (
        <form onSubmit={submit} className="grid gap-3 sm:grid-cols-[2fr_1.4fr_0.8fr_auto] sm:items-end" data-testid="dchk-form">
          <Field label="Barcode or item code">
            <Input ref={codeRef} value={code} onChange={(e) => setCode(e.target.value)} maxLength={48} autoComplete="off" data-testid="dchk-code" />
          </Field>
          <Field label="Batch number">
            <Input value={batch} onChange={(e) => setBatch(e.target.value)} maxLength={40} autoComplete="off" data-testid="dchk-batch" />
          </Field>
          <Field label="Quantity" optional>
            <Input value={qty} onChange={(e) => setQty(e.target.value)} inputMode="decimal" placeholder="1" data-testid="dchk-qty" />
          </Field>
          <Button type="submit" loading={scan.isPending} data-testid="dchk-scan">
            Add scan
          </Button>
        </form>
      )}
      {alert && (
        <div role="status" data-testid="dchk-alert">
          <Callout tone={alert.tone}>{alert.text}</Callout>
        </div>
      )}

      <Table aria-label="Expected and scanned" data-testid="dchk-rows">
        <THead>
          <tr>
            <Th>Medicine</Th>
            <Th numeric>On challan</Th>
            <Th numeric>Scanned</Th>
            <Th>Result</Th>
          </tr>
        </THead>
        <TBody>
          {(c.rows ?? []).map((r) => {
            const v = outcomeView(r.outcome);
            return (
              <Tr key={r.itemId}>
                <Td>
                  {r.itemName}
                  {r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}
                </Td>
                <Td numeric>{r.expected}</Td>
                <Td numeric>{r.scanned}</Td>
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
          <ul className="mt-2 flex flex-col gap-1" data-testid="dchk-scans">
            {(c.scans ?? []).map((s) => (
              <li key={s.id} className="flex flex-wrap items-center gap-2 border-b border-hairline py-1.5">
                <span className="text-ink">{s.itemName}</span>
                <span className="font-mono text-[12px] text-ink-3">{s.batchNo}</span>
                <span className="text-ink-2">× {s.qty}</span>
                <span className="text-[12px] text-ink-3">{s.scannedByName}</span>
                {open && canManage && (
                  <Button size="sm" variant="outline" className="ml-auto" onClick={() => remove.mutate(s.id ?? "", { onError: (e) => toast.error(checkErrorMessage(e, "Couldn't remove this scan.")) })} data-testid="dchk-remove">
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
                onSuccess: () => {
                  toast.success("Check completed. The parcel is ready to dispatch.");
                  onDone();
                },
                onError: (e) => toast.error(checkErrorMessage(e, "Couldn't complete the check.")),
              })
            }
            data-testid="dchk-complete"
          >
            Complete check
          </Button>
          {!c.allMatch && <span className="text-[12.5px] text-ink-3">Every medicine must match the challan before you can complete.</span>}
        </div>
      )}
    </section>
  );
}
