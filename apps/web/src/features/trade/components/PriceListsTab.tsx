"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SupplierOfferList } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useOfferLists, useRemoveOfferList } from "../marketplaceQueries";
import { LoadPriceListDialog } from "./LoadPriceListDialog";
import { PriceListLines } from "./PriceListLines";

/** The price lists of distributors who are not on Marunthagam: load, match what is unknown, remove. */
export function PriceListsTab() {
  const lists = useOfferLists(true);
  const remove = useRemoveOfferList();
  const [loading, setLoading] = useState(false);
  const [open, setOpen] = useState<SupplierOfferList | null>(null);
  const [removing, setRemoving] = useState<SupplierOfferList | null>(null);
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-[13px] text-ink-3">For distributors who are not on Marunthagam. A new list replaces the old one.</p>
        <Button size="sm" onClick={() => setLoading(true)} disabled={!lists.data} data-testid="lists-load">
          Load a price list
        </Button>
      </div>
      {lists.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void lists.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(lists.error, "Couldn't load the price lists.")}
        </Callout>
      ) : (
        <DataTable
          label="Price lists"
          data-testid="lists-table"
          rows={lists.data?.lists ?? []}
          getKey={(l) => l.supplierId ?? ""}
          loading={lists.isPending}
          emptyTitle="No price lists yet."
          columns={[
            { key: "who", header: "Distributor", cell: (l) => l.supplierName },
            { key: "asOf", header: "List of", cell: (l) => (l.asOf ? formatDate(l.asOf) : "") },
            { key: "until", header: "Counts until", cell: (l) => (l.expired ? <Badge tint="amber">{`Ended ${l.validTo ? formatDate(l.validTo) : ""}`}</Badge> : l.validTo ? formatDate(l.validTo) : "") },
            { key: "lines", header: "Medicines", numeric: true, cell: (l) => l.lineCount },
            { key: "unmatched", header: "To match", numeric: true, cell: (l) => l.unmatched },
            {
              key: "do",
              header: <span className="sr-only">Actions</span>,
              cell: (l) => (
                <span className="flex justify-end gap-1">
                  <Button size="sm" variant="ghost" onClick={() => setOpen(l)} aria-label={`Open the price list of ${l.supplierName}`} data-testid="lists-open">
                    Open
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setRemoving(l)} aria-label={`Remove the price list of ${l.supplierName}`}>
                    Remove
                  </Button>
                </span>
              ),
            },
          ]}
        />
      )}
      {open && <PriceListLines list={open} onClose={() => setOpen(null)} />}
      {lists.data && (
        <LoadPriceListDialog
          open={loading}
          lists={lists.data}
          onClose={() => setLoading(false)}
          onLoaded={(l) => {
            setLoading(false);
            if (l.unmatched) setOpen(l);
          }}
        />
      )}
      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => !o && setRemoving(null)}
        title={`Remove the price list of ${removing?.supplierName ?? ""}?`}
        description="Their offers are no longer compared. Orders already made stay."
        confirmLabel="Remove"
        cancelLabel="Keep it"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() =>
          removing &&
          remove.mutate(
            { supplierId: removing.supplierId ?? "", version: removing.version ?? 0 },
            {
              onSuccess: () => {
                toast.success("Price list removed.");
                if (open?.supplierId === removing.supplierId) setOpen(null);
              },
              onError: (e) => toast.error(problemMessage(e, "Couldn't remove the price list.")),
              onSettled: () => setRemoving(null),
            },
          )
        }
      />
    </div>
  );
}
