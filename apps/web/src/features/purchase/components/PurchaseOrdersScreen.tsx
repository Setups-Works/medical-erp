"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@meno/api-client";
import type { PurchaseOrderDetail, PurchaseOrderSummary } from "@meno/api-client";
import { Button, Callout, ConfirmDialog, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, StatStrip } from "@meno/ui";
import { ORDER_DEFAULT_REASON_MAX } from "@meno/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePendingOrderLines } from "../mergeQueries";
import { usePermissions } from "@/hooks/usePermissions";
import { ORDER_PAGE_SIZE, useIssueOrder, useOrderOptions, useOrders } from "../queries";
import { NEW_ORDER_HREF, orderErrorMessage, orderStatus } from "../utils";
import { CancelOrderDialog, type OrderRef } from "./CancelOrderDialog";
import { OrderDrawer } from "./OrderDrawer";
import { OrdersList } from "./OrdersList";

const ALL = "ALL";
import { MERGE_HREF } from "../mergeUtils";

/** The statuses the API sends (GET /purchase-orders/options lists them for managers); a person who can only view uses the same three. */
const FALLBACK_STATUSES = ["DRAFT", "ISSUED", "CANCELLED"];

/**
 * Purchase orders (/purchase/orders, PUR-01): orders of every branch newest first, filtered by status, text (order number
 * or supplier name, 2+ letters) and order date, with server paging. A row opens a read-only drawer. People with
 * purchase.order.manage can create an order, issue a draft (confirm) and cancel a draft or issued order (reason). Needs
 * purchase.order.view; the API checks every call. "/" focuses search. Not built yet: sending by email or WhatsApp,
 * editing a draft, receiving goods.
 */
export function PurchaseOrdersScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow("Purchase");
  const canView = permissions.has("purchase.order.view");
  const canManage = permissions.has("purchase.order.manage");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined };
  const orders = useOrders(filter, page, canView || permissions.isPending);
  const options = useOrderOptions(canManage);
  const issue = useIssueOrder();
  const nAll = useOrders({}, 0, canView);
  const nDraft = useOrders({ status: "DRAFT" }, 0, canView);
  const nIssued = useOrders({ status: "ISSUED" }, 0, canView);
  const nCancelled = useOrders({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, ISSUED: nIssued.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const pending = usePendingOrderLines({}, 0, 1, canView);
  const [openId, setOpenId] = useState<string | null>(null);
  const [issuing, setIssuing] = useState<OrderRef | null>(null);
  const [issueError, setIssueError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<OrderRef | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (orders.isError && isApiError(orders.error) && orders.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: orderStatus(s).label }))];
  const rows = orders.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const ref = (o: PurchaseOrderSummary | PurchaseOrderDetail): OrderRef => ({ id: o.id ?? "", docNo: o.docNo ?? "", version: o.version ?? 0 });

  const header = {
    eyebrow: area,
    title: "Purchase orders",
    actions: (
      <>
        <Button variant="outline" onClick={() => router.push(MERGE_HREF)} data-testid="po-merge">
          Pending lines and merge
        </Button>
        {canManage && (
          <NewButton onClick={() => router.push(NEW_ORDER_HREF)} data-testid="po-new">
            New purchase order
          </NewButton>
        )}
      </>
    ),
  };

  if (denied) {
    return (
      <ListPage {...header} actions={undefined}>
        <div data-testid="po-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see purchase orders. Ask the business owner if you need it.</Callout>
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
            data-testid="po-figures"
            stats={[
              { label: "Open orders", value: counts.ISSUED === undefined ? undefined : formatCount(counts.ISSUED), hint: "issued to the supplier" },
              { label: "Pending lines", value: pending.data && formatCount(pending.data.totalItems ?? 0), hint: "still to be received" },
              { label: "Drafts", value: counts.DRAFT === undefined ? undefined : formatCount(counts.DRAFT), hint: "not issued yet" },
              { label: "All orders", value: counts.ALL === undefined ? undefined : formatCount(counts.ALL), hint: "every branch" },
            ]}
          />
        }
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search order number or supplier" label="Search purchase orders" data-testid="po-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={ORDER_PAGE_SIZE} totalItems={orders.data?.totalItems ?? 0} totalPages={orders.data?.totalPages ?? 0} onPageChange={setPage} busy={orders.isFetching} noun="orders" />}
        note={
          <span data-testid="po-not-built">
          Open an issued order to send it on WhatsApp. Editing a draft and sending by email are not built yet. See <Link href="/masters/suppliers/" className="underline">Suppliers</Link> for each supplier&rsquo;s agreed rates.
          </span>
        }
      >
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="po-dates">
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
            {orderErrorMessage(orders.error, "Couldn't load the purchase orders.")}
          </Callout>
        ) : (
          <OrdersList
            rows={rows}
            loading={orders.isPending}
            filtered={filtered}
            showBranch={showBranch}
            canManage={canManage}
            onOpen={(r) => setOpenId(r.id ?? null)}
            onIssue={(r) => { setIssueError(null); setIssuing(ref(r)); }}
            onCancel={(r) => setCancelling(ref(r))}
          />
        )}
      </ListPage>

      <OrderDrawer
        id={openId}
        onClose={() => setOpenId(null)}
        canManage={canManage}
        onIssue={(o) => { setIssueError(null); setIssuing(ref(o)); }}
        onCancel={(o) => setCancelling(ref(o))}
      />
      <ConfirmDialog
        open={issuing !== null}
        onOpenChange={(o) => !o && setIssuing(null)}
        title={`Issue ${issuing?.docNo ?? "this order"}?`}
        description={
          <>
            {issueError && <span className="mb-2 block text-critical" data-testid="po-issue-error">{issueError}</span>}
            The order is marked Issued, ready to send to the supplier. A draft can&rsquo;t be edited yet, so check it first. Open it afterwards to send it on WhatsApp.</>
        }
        confirmLabel="Issue order"
        pending={issue.isPending}
        onConfirm={async () => {
          if (!issuing) return;
          try {
            await issue.mutateAsync({ id: issuing.id, version: issuing.version });
            toast.success(`Purchase order ${issuing.docNo} issued.`);
            setIssuing(null);
          } catch (e) {
            setIssueError(orderErrorMessage(e, "Couldn't issue the order. Try again."));
          }
        }}
      />
      <CancelOrderDialog
        order={cancelling}
        reasonMax={options.data?.reasonMaxLength ?? ORDER_DEFAULT_REASON_MAX}
        onClose={() => setCancelling(null)}
        onDone={(docNo) => {
          setCancelling(null);
          toast.success(`Purchase order ${docNo} cancelled.`);
        }}
      />
    </>
  );
}
