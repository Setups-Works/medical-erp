"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { SalesOrderDetail, SalesOrderSummary } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select, formatCount, StatStrip } from "@marunthagam/ui";
import { SALES_ORDER_DEFAULT_REASON_MAX } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { SALES_ORDER_PAGE_SIZE, useConfirmSalesOrder, useSalesOrderOptions, useSalesOrderSources, useSalesOrders, usePendingOrders } from "../queries";
import { NEW_SALES_ORDER_HREF, salesOrderErrorMessage, salesOrderStatus, statusFromQuery } from "../utils";
import { CancelSalesOrderDialog, type SalesOrderRef } from "./CancelSalesOrderDialog";
import { SalesOrderDrawer } from "./SalesOrderDrawer";
import { SalesOrdersList } from "./SalesOrdersList";

const ALL = "ALL";
/** The statuses the API sends (GET /sales-orders/options lists them for managers); a person who can only view uses the same three. */
const FALLBACK_STATUSES = ["DRAFT", "CONFIRMED", "CANCELLED"];

/**
 * Sales orders (/sales/orders, WHS-01): orders of every branch newest first, filtered by status, text (order number or
 * customer name, 2+ letters) and order date, with server paging. `?status=pending` (WHS-02) opens it on the confirmed
 * orders. A row opens a read-only drawer. People with sales.order.manage can create an order, confirm a draft (the
 * customer's credit limit is checked) and cancel a draft or confirmed order (reason). Needs sales.order.view; the API
 * checks every call. A draft is changed from its drawer; confirmed orders are dispatched from Delivery challans.
 */
export function SalesOrdersScreen({ inbox = false }: { inbox?: boolean } = {}) {
  const router = useRouter();
  const fromQuery = statusFromQuery(useSearchParams().get("status"));
  const permissions = usePermissions();
  const area = useDocEyebrow("Sales");
  const canView = permissions.has("sales.order.view");
  const canManage = permissions.has("sales.order.manage");
  const [status, setStatus] = useState(fromQuery ?? (inbox ? "DRAFT" : ALL));
  const [source, setSource] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined, incoming: inbox, source: inbox && source !== ALL ? source : undefined };
  const sources = useSalesOrderSources(inbox && (canView || permissions.isPending));
  const orders = useSalesOrders(filter, page, canView || permissions.isPending);
  const options = useSalesOrderOptions(canManage);
  const confirm = useConfirmSalesOrder();
  const nAll = useSalesOrders({ incoming: inbox }, 0, canView);
  const nDraft = useSalesOrders({ status: "DRAFT", incoming: inbox }, 0, canView);
  const nConfirmed = useSalesOrders({ status: "CONFIRMED", incoming: inbox }, 0, canView);
  const nCancelled = useSalesOrders({ status: "CANCELLED", incoming: inbox }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, CONFIRMED: nConfirmed.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const pending = usePendingOrders({}, 0, canView);
  const [openId, setOpenId] = useState<string | null>(null);
  const [confirming, setConfirming] = useState<SalesOrderRef | null>(null);
  const [confirmError, setConfirmError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<SalesOrderRef | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (orders.isError && isApiError(orders.error) && orders.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to, source]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: salesOrderStatus(s).label }))];
  const rows = orders.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== (inbox ? "DRAFT" : ALL) || from || to || source !== ALL);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const ref = (o: SalesOrderSummary | SalesOrderDetail): SalesOrderRef => ({ id: o.id ?? "", docNo: o.docNo ?? "", version: o.version ?? 0 });

  const header = {
    eyebrow: inbox ? "Wholesale" : area,
    title: inbox ? "Retailer orders" : "Sales orders",
    actions: canManage ? (
      <NewButton onClick={() => router.push(NEW_SALES_ORDER_HREF)} data-testid="so-new">
        New sales order
      </NewButton>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header} actions={undefined}>
        <div data-testid="so-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see sales orders. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        figures={
          <StatStrip
            data-testid="so-figures"
            stats={[
              { label: "Drafts", value: counts.DRAFT === undefined ? undefined : formatCount(counts.DRAFT), hint: "waiting to be confirmed" },
              { label: "Confirmed", value: counts.CONFIRMED === undefined ? undefined : formatCount(counts.CONFIRMED), hint: "accepted orders" },
              ...(inbox ? [] : [{ label: "To dispatch", value: pending.data && formatCount(pending.data.totalItems ?? 0), hint: "orders with goods pending" }]),
              { label: "All orders", value: counts.ALL === undefined ? undefined : formatCount(counts.ALL), hint: "every branch" },
            ]}
          />
        }
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search order number or customer" label={inbox ? "Search retailer orders" : "Search sales orders"} data-testid="so-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
            {inbox && (
              <Select value={source} onValueChange={setSource} options={[{ value: ALL, label: "Any way" }, ...(sources.data ?? []).filter((s) => s.incoming).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))]} className="sm:w-48" aria-label="How it came in" data-testid="inbox-source" />
            )}
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={SALES_ORDER_PAGE_SIZE} totalItems={orders.data?.totalItems ?? 0} totalPages={orders.data?.totalPages ?? 0} onPageChange={setPage} busy={orders.isFetching} noun="orders" />}
        note={
          <span data-testid="so-how">
          Pack and dispatch confirmed orders from Delivery challans. Open a draft to change it.
          </span>
        }
      >
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="so-dates">
          <Field label="Ordered from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Ordered to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {orders.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void orders.refetch()}>
                Try again
              </Button>
            }
          >
            {salesOrderErrorMessage(orders.error, "Couldn't load the sales orders.")}
          </Callout>
        ) : (
          <SalesOrdersList
            rows={rows}
            loading={orders.isPending}
            filtered={filtered}
            showBranch={showBranch}
            canManage={canManage}
            onOpen={(r) => setOpenId(r.id ?? null)}
            onConfirm={(r) => { setConfirmError(null); setConfirming(ref(r)); }}
            onCancel={(r) => setCancelling(ref(r))}
          />
        )}
      </ListPage>

      <SalesOrderDrawer
        id={openId}
        onClose={() => setOpenId(null)}
        canManage={canManage}
        onConfirm={(o) => { setConfirmError(null); setConfirming(ref(o)); }}
        onCancel={(o) => setCancelling(ref(o))}
      />
      <ConfirmDialog
        open={confirming !== null}
        onOpenChange={(o) => !o && setConfirming(null)}
        title={`Confirm ${confirming?.docNo ?? "this order"}?`}
        description={
          <>
            {confirmError && <span className="mb-2 block text-critical" data-testid="so-confirm-error">{confirmError}</span>}
            The customer&rsquo;s credit is checked: what they owe, plus their other confirmed orders, plus this one, against their limit. A draft can&rsquo;t be edited yet, so check it first.
          </>
        }
        confirmLabel="Confirm order"
        pending={confirm.isPending}
        onConfirm={async () => {
          if (!confirming) return;
          try {
            await confirm.mutateAsync({ id: confirming.id, version: confirming.version });
            toast.success(`Sales order ${confirming.docNo} confirmed.`);
            setConfirming(null);
          } catch (e) {
            setConfirmError(salesOrderErrorMessage(e, "Couldn't confirm the order. Try again."));
          }
        }}
      />
      <CancelSalesOrderDialog
        order={cancelling}
        reasonMax={options.data?.reasonMaxLength ?? SALES_ORDER_DEFAULT_REASON_MAX}
        onClose={() => setCancelling(null)}
        onDone={(docNo) => {
          setCancelling(null);
          toast.success(`Sales order ${docNo} cancelled.`);
        }}
      />
    </>
  );
}
