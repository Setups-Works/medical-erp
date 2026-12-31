"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { StockRequest } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Input, Pagination, ReportPage, SearchInput, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { stockRequestCancelForm } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { STOCK_REQUEST_PAGE_SIZE, useCancelStockRequest, useCheckStockRequests, useFulfilStockRequest, useStockRequests } from "../queries";
import { NewStockRequestSheet } from "./NewStockRequestSheet";

const ALL = "ALL";
const STATUS_LABEL: Record<string, string> = { OPEN: "Waiting", NOTIFIED: "In stock, told", FULFILLED: "Collected", CANCELLED: "Cancelled" };
const STATUS_TINT: Record<string, "amber" | "green" | "slate"> = { OPEN: "amber", NOTIFIED: "green", FULFILLED: "slate", CANCELLED: "slate" };
const CHANNEL_LABEL: Record<string, string> = { WHATSAPP: "WhatsApp", SMS: "SMS", NONE: "no message" };

/** What was done to tell the customer, in words. */
function told(r: StockRequest) {
  if (r.status !== "NOTIFIED" && r.status !== "FULFILLED") return "";
  if (r.notifyStatus === "SENT") return `Told by ${CHANNEL_LABEL[r.notifyChannel ?? "NONE"]}`;
  if (r.notifyStatus === "FAILED") return `The ${CHANNEL_LABEL[r.notifyChannel ?? "NONE"]} didn’t go out: call the customer`;
  return "No message could be sent: call the customer";
}

/**
 * Stock requests (/crm/stock-requests, CRM-11): customers waiting for out-of-stock medicines. Record a request (it goes to the short book); when stock arrives the customer is told by WhatsApp or
 * SMS and the request shows "In stock, told"; "Check now" runs the same check the 15-minute job does. Mark a request collected or cancel it with a reason. Needs crm.stockrequest.view; recording,
 * checking, collecting and cancelling need .manage. Nothing is held for the customer: use a reservation for that.
 */
export function StockRequestsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("crm.stockrequest.view");
  const canManage = permissions.has("crm.stockrequest.manage");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [recording, setRecording] = useState(false);
  const [cancelling, setCancelling] = useState<StockRequest | null>(null);
  const list = useStockRequests({ status: status === ALL ? undefined : status, q }, page, canView);
  const check = useCheckStockRequests();
  const fulfil = useFulfilStockRequest();
  useEffect(() => setPage(0), [status, q]);
  const header = { eyebrow: "CRM & customer engagement", title: "Stock requests", description: "Customers waiting for medicines that are out of stock. They are told when stock arrives." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock requests. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const columns: DataColumn<StockRequest>[] = [
    { id: "item", header: "Medicine", track: "minmax(0,1.3fr)", cell: (r) => <><span className="block truncate font-medium text-ink">{r.itemName}</span><span className="block text-[12.5px] text-ink-3">{r.qty} wanted · {r.branchName}</span></> },
    { id: "customer", header: "Customer", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.customerName },
    { id: "asked", header: "Asked on", track: "110px", className: "text-ink-2", cell: (r) => formatDate((r.createdAt ?? "").slice(0, 10)) },
    { id: "status", header: "Status", track: "minmax(0,1.2fr)", cell: (r) => <><Badge tint={STATUS_TINT[r.status ?? "OPEN"]}>{STATUS_LABEL[r.status ?? "OPEN"]}</Badge><span className="mt-0.5 block text-[12px] text-ink-3">{told(r) || r.closeReason}</span></> },
    ...(canManage ? [{ id: "act", header: "", track: "170px", className: "text-right", cell: (r: StockRequest) => (r.status === "OPEN" || r.status === "NOTIFIED") ? (
      <span className="flex justify-end gap-2">
        <Button size="sm" variant="outline" loading={fulfil.isPending && fulfil.variables?.id === r.id} onClick={(e) => { e.stopPropagation(); fulfil.mutate({ id: r.id ?? "", version: r.version ?? 0 }, { onSuccess: () => toast.success("Marked as collected."), onError: (err) => toast.error(problemMessage(err, "Couldn’t update the request.")) }); }} data-testid="sr-fulfil">Collected</Button>
        <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setCancelling(r); }} data-testid="sr-cancel">Cancel</Button>
      </span>) : null }] : []),
  ];
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="stock-requests">
        {canManage && (
          <div className="flex flex-wrap gap-2">
            <Button onClick={() => setRecording(true)} data-testid="sr-new">Record a request</Button>
            <Button variant="outline" loading={check.isPending} onClick={() => check.mutate(undefined, { onSuccess: (r) => toast.success(r.notified ? `${r.notified} customer${r.notified === 1 ? "" : "s"} can be told: stock is in.` : "No waiting medicine has arrived yet."), onError: (e) => toast.error(problemMessage(e, "Couldn’t check the stock.")) })} data-testid="sr-check">Check now</Button>
          </div>
        )}
        {d && (d.notified ?? 0) > 0 && <Callout tone="info" data-testid="sr-notified-note">{d.notified} waiting {d.notified === 1 ? "customer has" : "customers have"} had their medicine arrive. Mark {d.notified === 1 ? "it" : "them"} collected when they come.</Callout>}
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
          <SearchInput value={search} onChange={setSearch} placeholder="Search medicine or customer" label="Search stock requests" data-testid="sr-search" />
          <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, { value: "OPEN", label: "Waiting" }, { value: "NOTIFIED", label: "In stock" }, { value: "FULFILLED", label: "Collected" }, { value: "CANCELLED", label: "Cancelled" }]} />
        </div>
        {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the requests.")}</Callout> : (
          <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns}
            stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-medium">{r.itemName}</span><Badge tint={STATUS_TINT[r.status ?? "OPEN"]}>{STATUS_LABEL[r.status ?? "OPEN"]}</Badge></span><span className="text-[12.5px] text-ink-3">{r.customerName} · {r.qty} wanted · {r.branchName}</span><span className="text-[12px] text-ink-3">{told(r)}</span>{columns.find((c) => c.id === "act")?.cell(r)}</>)}
            loading={list.isPending} emptyTitle="No customer is waiting for a medicine." data-testid="sr-list" />
        )}
        <Pagination page={page} size={STOCK_REQUEST_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="requests" />
      </div>
      <NewStockRequestSheet open={recording} onClose={() => setRecording(false)} />
      <FormSheet open={cancelling !== null} title="Cancel the request" onClose={() => setCancelling(null)}>{cancelling && <CancelForm request={cancelling} onDone={() => setCancelling(null)} />}</FormSheet>
    </ReportPage>
  );
}

function CancelForm({ request, onDone }: { request: StockRequest; onDone: () => void }) {
  const cancel = useCancelStockRequest();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = stockRequestCancelForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    cancel.mutate({ id: request.id ?? "", version: request.version ?? 0, reason: reason.trim() }, { onSuccess: () => { toast.success("Request cancelled."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t cancel the request.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="sr-cancel-form">
      {error && <Callout tone="critical" data-testid="sr-cancel-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">{request.customerName} will not be told about {request.itemName}.</p>
      <Field label="Reason" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="sr-cancel-reason" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={cancel.isPending} data-testid="sr-cancel-save">Cancel request</Button></div>
    </div>
  );
}
