"use client";

import { useEffect, useState } from "react";
import type { ShipmentRow } from "@marunthagam/api-client";
import { Badge, Callout, Checkbox, DataList, Pagination, ReportPage, SearchInput, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { TRACK_PAGE_SIZE, useShipments } from "../queries";
import { challanStatus } from "../utils";
import { ChallanDrawer } from "./ChallanDrawer";

const OPEN = "OPEN";
const STAGE_LABEL: Record<string, string> = { PACKED: "Waiting to leave", DISPATCHED: "In transit", DELIVERED: "Delivered" };
const noop = () => undefined;

/**
 * Delivery tracking (/wholesale/delivery, WHS-05): where every delivery challan stands (waiting to leave, in transit, delivered) and for how long, with the
 * ones that have waited too long flagged late (configuration, 3 days by default). Search by challan, order, customer or L.R. A row opens the challan to read;
 * dispatching and acknowledging are done on the dispatch page. Needs sales.challan.view. The delivery app with photo / signature proof (MOB-04) is the mobile app.
 */
export function DeliveryTrackingScreen() {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.challan.view");
  const [stage, setStage] = useState(OPEN);
  const [lateOnly, setLateOnly] = useState(false);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  const list = useShipments({ stage: stage === OPEN ? undefined : stage, lateOnly: lateOnly || undefined, q }, page, !denied);
  useEffect(() => setPage(0), [stage, lateOnly, q]);
  const header = { eyebrow: "Wholesale", title: "Delivery tracking", description: "Where each delivery stands, and which ones have waited too long." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see deliveries. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const s = d?.summary;
  const columns: DataColumn<ShipmentRow>[] = [
    { id: "no", header: "Challan", track: "minmax(0,1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.docNo },
    { id: "customer", header: "Customer", track: "minmax(0,1.4fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.customerName}</span><span className="block font-mono text-[12px] text-ink-3">{r.orderNo}</span></> },
    { id: "stage", header: "Stage", track: "minmax(0,1fr)", cell: (r) => <Badge tint={challanStatus(r.stage === "PACKED" ? "PACKED" : r.stage).tint}>{STAGE_LABEL[r.stage ?? ""] ?? r.stage}</Badge> },
    { id: "how", header: "L.R. / transporter", track: "minmax(0,1.2fr)", className: "truncate text-ink-2", cell: (r) => [r.lrNo, r.transporterName, r.vehicleNo].filter(Boolean).join(" · ") || (r.stage === "PACKED" ? "—" : "Own delivery") },
    { id: "since", header: "Since", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.since ?? "") },
    { id: "days", header: "Days", track: "minmax(0,0.8fr)", className: "tabular-nums", cell: (r) => (<span className="flex items-center gap-2">{r.days}{r.late && <Badge tint="red">Late</Badge>}</span>) },
  ];
  return (
    <>
      <ReportPage
        {...header}
        filters={
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <SearchInput value={search} onChange={setSearch} placeholder="Search challan, order, customer or L.R." label="Search deliveries" data-testid="track-search" />
            <Segmented aria-label="Stage" value={stage} onValueChange={setStage} options={[{ value: OPEN, label: "Open" }, { value: "PACKED", label: "Waiting to leave" }, { value: "DISPATCHED", label: "In transit" }, { value: "DELIVERED", label: "Delivered" }]} />
            <label className="flex items-center gap-2 text-[13.5px] text-ink"><Checkbox checked={lateOnly} onChange={(e) => setLateOnly(e.target.checked)} data-testid="track-late" />Late only</label>
          </div>
        }
        figures={s ? [{ label: "Waiting to leave", value: String(s.packed ?? 0) }, { label: "In transit", value: String(s.inTransit ?? 0) }, { label: "Late", value: String(s.late ?? 0), hint: `Open ${s.lateAfterDays}+ days` }, { label: "Delivered, last 7 days", value: String(s.deliveredThisWeek ?? 0) }] : undefined}
        footer={<Pagination page={page} size={TRACK_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="deliveries" />}
      >
        {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        {list.isError ? (
          <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the deliveries.")}</Callout>
        ) : (
          <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-mono text-[13px] font-medium">{r.docNo}</span><Badge tint={challanStatus(r.stage).tint}>{STAGE_LABEL[r.stage ?? ""] ?? r.stage}</Badge>{r.late && <Badge tint="red">Late</Badge>}</span><span className="text-[12.5px] text-ink-2">{r.customerName} · {r.days} days</span></>)} onSelect={(r) => setOpenId(r.id ?? null)} selectedKey={openId} loading={list.isPending} emptyTitle={stage === OPEN ? "Nothing is waiting or on the road." : "No delivery matches."} data-testid="track-list" />
        )}
      </ReportPage>
      <ChallanDrawer id={openId} onClose={() => setOpenId(null)} canManage={false} onDispatch={noop} onLr={noop} onDeliver={noop} onCancel={noop} />
    </>
  );
}
