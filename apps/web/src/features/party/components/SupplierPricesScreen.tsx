"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type SupplierPrice } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, PageHeader, Pagination, SearchInput, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PRICE_PAGE_SIZE, useRemoveAgreedRate, useSupplierPrices } from "../queries";
import { supplierHref } from "../utils";
import { AgreedRateDialog } from "./AgreedRateDialog";

const LIST = "/masters/suppliers/";

/**
 * Supplier price list (/masters/suppliers/[id]/prices, PTY-11): per medicine, the rate agreed with the supplier next to
 * the last rate actually bought at (from posted purchases). Search (2+ letters) and server paging. Owner and inventory
 * manager can set, change and remove an agreed rate. Purchase entry will show these rates (PUR-xx, later). Served at
 * /masters/suppliers/prices?id= (static export, ADR-0003). Needs purchase.supplierprice.view; the API checks every call.
 * "/" focuses search, Esc goes back to the supplier.
 */
export function SupplierPricesScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const canManage = permissions.has("purchase.supplierprice.manage");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const prices = useSupplierPrices(id, q, page);
  const remove = useRemoveAgreedRate(id);
  const [editing, setEditing] = useState<SupplierPrice | null>(null);
  const [dialog, setDialog] = useState(false);
  const [removing, setRemoving] = useState<SupplierPrice | null>(null);
  const [removeError, setRemoveError] = useState<string | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("purchase.supplierprice.view")) || (prices.isError && isApiError(prices.error) && prices.error.status === 403);

  useEffect(() => setPage(0), [q]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented && !dialog && !removing) router.push(id ? supplierHref(id) : LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id, dialog, removing]);

  const supplier = prices.data?.supplier;
  const header = (
    <PageHeader
      eyebrow={
        <>
          Masters /{" "}
          <Link href={LIST} className="hover:text-ink">
            Suppliers
          </Link>
          {id && (
            <>
              {" "}
              /{" "}
              <Link href={supplierHref(id)} className="hover:text-ink" data-testid="prices-back">
                {supplier?.name ?? "Supplier"}
              </Link>
            </>
          )}
        </>
      }
      title={supplier ? `Price list: ${supplier.name}` : "Supplier price list"}
      description="The rate agreed with this supplier for each medicine, next to the rate you last bought it at."
      actions={
        canManage && id ? (
          <Button size="sm" onClick={() => { setEditing(null); setDialog(true); }} data-testid="add-agreed-rate">
            Add agreed rate
          </Button>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see supplier prices. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">
          Pick a supplier from the <Link href={LIST} className="underline">list</Link> to see its price list.
        </Callout>
      </div>
    );
  }
  if (prices.isError && isApiError(prices.error) && (prices.error.status === 404 || (prices.error.status === 400 && prices.error.code !== "PURCHASE_SEARCH_TOO_SHORT"))) {
    return (
      <div className="flex flex-col gap-4" data-testid="supplier-not-found">
        {header}
        <Callout
          tone="critical"
          action={
            <Link href={LIST} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
              Back to suppliers
            </Link>
          }
        >
          This supplier doesn&rsquo;t exist. It may have been removed, or the link is wrong.
        </Callout>
      </div>
    );
  }

  const columns: TableColumn<SupplierPrice>[] = [
    { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
    { key: "agreed", header: "Agreed rate", numeric: true, cell: (r) => (r.agreedRate ? formatMoney(r.agreedRate) : <span className="text-ink-4">Not set</span>) },
    {
      key: "last",
      header: "Last bought at",
      numeric: true,
      cell: (r) => (r.lastRate ? <span>{formatMoney(r.lastRate)}<span className="ml-2 font-sans text-[12px] text-ink-3">{formatDate(r.lastDate)} · {r.lastDocNo}</span></span> : <span className="text-ink-4">Never</span>),
    },
  ];
  if (canManage) {
    columns.push({
      key: "actions",
      header: <span className="sr-only">Actions</span>,
      cell: (r) => (
        <span className="flex justify-end gap-1">
          <Button variant="ghost" size="sm" onClick={() => { setEditing(r); setDialog(true); }} aria-label={`${r.agreedRate ? "Change" : "Set"} the agreed rate of ${r.itemName}`} data-testid="price-edit">
            {r.agreedRate ? "Change" : "Set rate"}
          </Button>
          {r.agreedRate && (
            <Button variant="ghost" size="sm" onClick={() => { setRemoveError(null); setRemoving(r); }} aria-label={`Remove the agreed rate of ${r.itemName}`} data-testid="price-remove">
              Remove
            </Button>
          )}
        </span>
      ),
    });
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const failed = prices.isError && !(isApiError(prices.error) && prices.error.code === "PURCHASE_SEARCH_TOO_SHORT");

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-2">
        <SearchInput value={search} onChange={setSearch} placeholder="Search name or code" label="Search the price list" data-testid="price-search" />
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>
      {failed ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void prices.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(prices.error, "Couldn't load the price list.")}
        </Callout>
      ) : (
        <DataTable
          label="Supplier price list"
          rows={prices.data?.items ?? []}
          getKey={(r) => r.itemId ?? r.itemName ?? ""}
          columns={columns}
          loading={prices.isPending}
          emptyTitle={q ? "No medicine matches." : "No rates yet. Add an agreed rate, or buy from this supplier."}
          data-testid="price-table"
        />
      )}
      <p className="text-[12.5px] text-ink-3">
        <Badge tint="slate">Note</Badge> Rates are before GST. Purchase entry will show them when it is built.
      </p>
      <Pagination page={page} size={PRICE_PAGE_SIZE} totalItems={prices.data?.totalItems ?? 0} totalPages={prices.data?.totalPages ?? 0} onPageChange={setPage} busy={prices.isFetching} noun="medicines" />

      <AgreedRateDialog supplierId={id} row={editing} open={dialog} onOpenChange={setDialog} />
      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => !o && setRemoving(null)}
        title="Remove the agreed rate?"
        description={
          <>
            {removeError && <span className="mb-2 block text-critical">{removeError}</span>}
            The agreed rate for {removing?.itemName} goes away. The last rate you bought it at stays. This is kept in the audit trail.
          </>
        }
        confirmLabel="Remove rate"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={async () => {
          if (!removing?.itemId || removing.version == null) return;
          try {
            await remove.mutateAsync({ itemId: removing.itemId, version: removing.version });
            setRemoving(null);
          } catch (e) {
            setRemoveError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this just now. The list has been refreshed; try again." : problemMessage(e, "Couldn't remove the rate."));
          }
        }}
      />
    </div>
  );
}
