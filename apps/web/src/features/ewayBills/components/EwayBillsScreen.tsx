"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { EwayRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, DatePicker, Field, Icon, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { EWAY_PAGE_SIZE, useEwayList, useEwayOptions, useExportEway, useGspConnection, useSendEway } from "../queries";
import { EWAY_MANAGE, EWAY_NOTE, EWAY_VIEW, ewayStatus } from "../utils";
import { EwayDialog, type EwayAction } from "./EwayDialog";

const STATUSES = [{ value: "TO_PREPARE", label: "To prepare" }, { value: "PREPARED", label: "Prepared" }, { value: "GENERATED", label: "Generated" }, { value: "CANCELLED", label: "Cancelled" }, { value: "ALL", label: "All" }];

/**
 * E-way bill workflow (/gst/eway-bills, WHS-07): posted invoices above the limit, and the bill data prepared for each. Marunthagam prepares the data and the portal's
 * upload file; the person generates the bill on the e-way bill portal and records its number here. It never files, generates or cancels anything on the portal.
 * Needs sales.eway.view; preparing, exporting and recording need sales.eway.manage.
 */
export function EwayBillsScreen() {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(EWAY_VIEW);
  const canManage = permissions.has(EWAY_MANAGE);
  const [status, setStatus] = useState("TO_PREPARE");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<string[]>([]);
  const [action, setAction] = useState<EwayAction | null>(null);
  const options = useEwayOptions(!denied);
  const list = useEwayList({ status: status === "ALL" ? undefined : status, q, from: from || undefined, to: to || undefined }, page, !denied);
  const exporter = useExportEway();
  const provider = useGspConnection(permissions.has("sales.gsp.manage"));
  const send = useSendEway();
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
    setPicked([]);
  };
  const header = { eyebrow: "GST & compliance", title: "E-way bills", description: "Invoices above the e-way bill limit, the transport data for each, and the number the portal gave." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see e-way bills. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const s = d?.summary;
  const today = options.data?.today ?? "";
  const toggle = (id: string) => setPicked((p) => (p.includes(id) ? p.filter((x) => x !== id) : [...p, id]));
  const exportable = (r: EwayRow) => r.status === "PREPARED" || r.status === "GENERATED";
  const open = async (r: EwayRow, kind: "edit" | "generated" | "cancel") => {
    try {
      const bill = await api.get("/api/v1/eway-bills/{id}", { params: { id: r.billId ?? "" } });
      setAction({ kind, bill });
    } catch (e) {
      toast.error(problemMessage(e, "Couldn’t open the bill."));
    }
  };
  const actions = (r: EwayRow) =>
    canManage ? (
      <span className="flex flex-wrap gap-1.5">
        {r.status === "TO_PREPARE" && <Button size="sm" onClick={() => setAction({ kind: "prepare", row: r })} data-testid="ew-prepare">Prepare</Button>}
        {r.status === "PREPARED" && (
          <>
            <Button size="sm" variant="outline" onClick={() => void open(r, "edit")} data-testid="ew-edit">Transport</Button>
            <Button size="sm" onClick={() => void open(r, "generated")} data-testid="ew-record">Record number</Button>
            {provider.data?.ewayUrl && (
              <Button size="sm" variant="outline" loading={send.isPending} data-testid="ew-send"
                onClick={() => send.mutate(r.billId ?? "", { onSuccess: (bill) => toast.success(`E-way bill ${bill.ewbNo} made.`), onError: (e) => toast.error(problemMessage(e, "Couldn’t send it.")) })}>
                Send to GST provider
              </Button>
            )}
          </>
        )}
        {(r.status === "PREPARED" || r.status === "GENERATED") && <Button size="sm" variant="ghost" onClick={() => void open(r, "cancel")} data-testid="ew-cancel">Cancel</Button>}
      </span>
    ) : null;
  const key = (r: EwayRow) => r.billId ?? r.invoiceId ?? "";
  const columns: DataColumn<EwayRow>[] = [
    ...(canManage ? [{ id: "pick", header: "", track: "40px", cell: (r: EwayRow) => (exportable(r) ? <Checkbox checked={picked.includes(r.billId ?? "")} onChange={() => toggle(r.billId ?? "")} aria-label={`Select ${r.docNo}`} data-testid="ew-pick" /> : null) }] : []),
    { id: "no", header: "Invoice", track: "150px", cell: (r) => <Link href={`/wholesale/invoices/detail/?id=${encodeURIComponent(r.invoiceId ?? "")}`} className="font-mono text-[13px] text-ink underline underline-offset-4">{r.docNo}</Link> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.docDate ?? "") },
    { id: "customer", header: "Customer", track: "minmax(0,1.4fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.customerName ?? "Walk-in"}</span><span className="block font-mono text-[12px] text-ink-3">{r.buyerGstin}</span></> },
    { id: "value", header: "Value", track: "120px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.value) },
    { id: "status", header: "E-way bill", track: "minmax(0,1.1fr)", cell: (r) => (<><Badge tint={ewayStatus(r.status).tint}>{ewayStatus(r.status).label}</Badge>{r.ewbNo && <span className="mt-0.5 block font-mono text-[11.5px] text-ink-3">{r.ewbNo}{r.validUntil ? ` · till ${formatDate(r.validUntil)}` : ""}</span>}</>) },
    ...(canManage ? [{ id: "act", header: "", track: "minmax(0,1.3fr)", cell: actions }] : []),
  ];
  const stacked = (r: EwayRow) => (
    <>
      <span className="flex items-center gap-2">
        {canManage && exportable(r) && <Checkbox checked={picked.includes(r.billId ?? "")} onChange={() => toggle(r.billId ?? "")} aria-label={`Select ${r.docNo}`} data-testid="ew-pick" />}
        <span className="font-mono text-[13px]">{r.docNo}</span>
        <Badge tint={ewayStatus(r.status).tint}>{ewayStatus(r.status).label}</Badge>
      </span>
      <span className="text-[12.5px] text-ink-2">{r.customerName ?? "Walk-in"} · {formatDate(r.docDate ?? "")} · {formatMoney(r.value)}{r.ewbNo ? ` · ${r.ewbNo}` : ""}</span>
      {actions(r)}
    </>
  );
  const download = () =>
    exporter.mutate(picked, { onSuccess: (name) => { toast.success(`Downloaded ${name}. Upload it on the e-way bill portal.`); setPicked([]); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t make the file.")) });
  return (
    <ReportPage
      {...header}
      actions={canManage ? <Button variant="outline" size="sm" onClick={download} loading={exporter.isPending} disabled={picked.length === 0 || picked.length > (options.data?.bulkMax ?? 50)} data-testid="ew-export"><Icon name="download" />{picked.length ? `Download file for ${picked.length}` : "Download portal file"}</Button> : undefined}
      filters={
        <div className="flex flex-col gap-2">
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search invoice number or customer" label="Search e-way bills" data-testid="ew-search" />
            <Segmented aria-label="State" value={status} onValueChange={reset(setStatus)} options={STATUSES} />
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <Field label="From"><DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" /></Field>
            <Field label="To"><DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" /></Field>
          </div>
        </div>
      }
      figures={s ? [{ label: "To prepare", value: String(s.toPrepare ?? 0), hint: `Invoices above ${formatMoney(s.threshold)}` }, { label: "Prepared", value: String(s.prepared ?? 0) }, { label: "Generated", value: String(s.generated ?? 0) }, { label: "Cancelled", value: String(s.cancelled ?? 0) }] : undefined}
      footer={<Pagination page={page} size={EWAY_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="invoices" />}
    >
      <div className="flex flex-col gap-3">
        <Callout tone="info" data-testid="ew-note">{EWAY_NOTE}</Callout>
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the e-way bills.")}</Callout> : <DataList items={d?.items ?? []} getKey={key} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={status === "TO_PREPARE" ? "No invoice needs an e-way bill." : "No invoice matches."} data-testid="ew-list" />}
      </div>
      <EwayDialog action={action} today={today} onClose={() => setAction(null)} />
    </ReportPage>
  );
}
