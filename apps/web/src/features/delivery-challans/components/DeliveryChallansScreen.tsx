"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { DeliveryChallanDetail, DeliveryChallanSummary } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, StatStrip } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { CHALLAN_PAGE_SIZE, useChallanOptions, useChallans, useShipments } from "../queries";
import { NEW_CHALLAN_HREF, STATUSES, challanErrorMessage, challanStatus, statusFromQuery, type ChallanRef } from "../utils";
import { ChallanActionDialog, type ChallanAction } from "./ChallanActionDialog";
import { ChallanInvoiceSheet } from "./ChallanInvoiceSheet";
import { ChallanDrawer } from "./ChallanDrawer";
import { ChallansList, type ChallanRowAction } from "./ChallansList";
import { PodReport } from "./PodReport";

const ALL = "ALL";
/** The dispatch register speaks in stages; the challan list in statuses. Same API values underneath. */
const STAGE_LABEL: Record<string, string> = { PACKED: "To dispatch", DISPATCHED: "In transit", DELIVERED: "Delivered", CANCELLED: "Cancelled" };

const ref = (c: DeliveryChallanSummary | DeliveryChallanDetail): ChallanRef => ({ id: c.id ?? "", docNo: c.docNo ?? "", version: c.version ?? 0, docDate: c.docDate ?? "", lrNo: c.lrNo, lrDate: "lrDate" in c ? c.lrDate : undefined, customerId: (c as DeliveryChallanSummary).customerId ?? (c as DeliveryChallanDetail).customer?.id });

/**
 * Delivery challans (/sales/challans, DOC-01) and the dispatch register (/wholesale/dispatch, WHS-05, WHS-20): the same
 * list and actions, seen as a document list or as stages (to dispatch, in transit, delivered). Filters: status, text
 * (challan number, order number, customer or L.R., 2+ letters) and date. A row opens the packing slip drawer. People with
 * sales.challan.manage can pack a confirmed order, dispatch, add or correct the L.R., mark delivered and cancel a packed
 * challan. Needs sales.challan.view; the API checks every call.
 */
export function DeliveryChallansScreen({ variant }: { variant: "challans" | "dispatch" }) {
  const register = variant === "dispatch";
  const router = useRouter();
  const fromQuery = statusFromQuery(useSearchParams().get("status"));
  const permissions = usePermissions();
  const area = useDocEyebrow("Sales");
  const canView = permissions.has("sales.challan.view");
  const canManage = permissions.has("sales.challan.manage");
  const canInvoice = permissions.has("sales.order.fulfil");
  const [invoicing, setInvoicing] = useState<DeliveryChallanDetail | null>(null);
  const [view, setView] = useState("register");
  const [status, setStatus] = useState(fromQuery ?? (register ? "PACKED" : ALL));
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const challans = useChallans({ status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page, canView || permissions.isPending);
  const options = useChallanOptions(canManage);
  const nAll = useChallans({}, 0, canView);
  const nPacked = useChallans({ status: "PACKED" }, 0, canView);
  const nDispatched = useChallans({ status: "DISPATCHED" }, 0, canView);
  const nDelivered = useChallans({ status: "DELIVERED" }, 0, canView);
  const nCancelled = useChallans({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, PACKED: nPacked.data?.totalItems, DISPATCHED: nDispatched.data?.totalItems, DELIVERED: nDelivered.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const tracking = useShipments({}, 0, canView);
  const [openId, setOpenId] = useState<string | null>(null);
  const [action, setAction] = useState<ChallanAction | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (challans.isError && isApiError(challans.error) && challans.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: register ? (STAGE_LABEL[s] ?? s) : challanStatus(s).label }))];
  const rows = challans.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || from || to || (register ? status !== "PACKED" : status !== ALL));
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const act = (kind: ChallanRowAction, row: DeliveryChallanSummary | DeliveryChallanDetail) => setAction({ kind, challan: ref(row) });

  const header = register
    ? { eyebrow: "Wholesale", title: "Dispatch", description: "Packed parcels waiting to go, what is on the road with its L.R. number, and what has reached the customer." }
    : { eyebrow: area, title: "Delivery challans" };
  const actions = canManage ? (
    <NewButton onClick={() => router.push(NEW_CHALLAN_HREF)} data-testid="dc-new">
      New delivery challan
    </NewButton>
  ) : undefined;

  const summary = tracking.data?.summary;
  const figures = (
    <StatStrip
      data-testid="dc-figures"
      stats={[
        { label: "To dispatch", value: summary && formatCount(summary.packed ?? 0), hint: "packed, waiting" },
        { label: "In transit", value: summary && formatCount(summary.inTransit ?? 0), hint: "on the road" },
        { label: "Delivered this week", value: summary && formatCount(summary.deliveredThisWeek ?? 0), hint: "reached the customer" },
        { label: "Late", value: summary && formatCount(summary.late ?? 0), hint: "past the usual days" },
      ]}
    />
  );
  const viewToggle = register ? <Segmented aria-label="View" value={view} onValueChange={setView} options={[{ value: "register", label: "Dispatch register" }, { value: "pod", label: "Acknowledgements (POD)" }]} /> : null;
  if (!denied && register && view === "pod") {
    return (
      <ListPage {...header} actions={actions} toolbar={viewToggle}>
        <PodReport />
      </ListPage>
    );
  }
  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="dc-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see delivery challans. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        actions={actions}
        figures={figures}
        toolbar={
          <>
            {viewToggle}
            <SearchInput value={search} onChange={setSearch} placeholder="Search challan, order, customer or L.R." label="Search delivery challans" data-testid="dc-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={CHALLAN_PAGE_SIZE} totalItems={challans.data?.totalItems ?? 0} totalPages={challans.data?.totalPages ?? 0} onPageChange={setPage} busy={challans.isFetching} noun="challans" />}
        note={
          <span data-testid="dc-not-built">
          Scan the packed items before they leave under <Link href="/wholesale/dispatch/check/" className="underline underline-offset-2 hover:text-ink">Dispatch checking</Link>. Open a sent challan to raise its tax invoice.
          </span>
        }
      >
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="dc-dates">
          <Field label="Challan from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Challan to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {challans.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void challans.refetch()}>
                Try again
              </Button>
            }
          >
            {challanErrorMessage(challans.error, "Couldn't load the delivery challans.")}
          </Callout>
        ) : (
          <ChallansList rows={rows} loading={challans.isPending} filtered={filtered} showBranch={showBranch} canManage={canManage} register={register} onOpen={(r) => setOpenId(r.id ?? null)} onAction={act} />
        )}
      </ListPage>

      <ChallanDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} onDispatch={(c) => act("dispatch", c)} onLr={(c) => act("lr", c)} onDeliver={(c) => act("deliver", c)} onCancel={(c) => act("cancel", c)} onInvoice={canInvoice ? (c) => { setOpenId(null); setInvoicing(c); } : undefined} />
      <ChallanInvoiceSheet challan={invoicing} onClose={() => setInvoicing(null)} />
      <ChallanActionDialog
        action={action}
        reasonMax={options.data?.reasonMaxLength}
        onClose={() => setAction(null)}
        onDone={(message) => {
          setAction(null);
          setOpenId(null);
          toast.success(message);
        }}
      />
    </>
  );
}
