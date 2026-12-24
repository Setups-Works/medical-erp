"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PortalAccess, PortalLink, TradeConnections } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, Dialog, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEndPortalAccess, useNewPortalLink, usePortalAccesses, useSetPortalStockView } from "../accessQueries";
import { accessStatus } from "../utils";
import { GivePortalAccessDialog, PortalLinkCard } from "./GivePortalAccessDialog";

const ref = (a: PortalAccess) => ({ id: a.id ?? "", version: a.version ?? 0 });

/** The distributor's side of /portal: which customers without Marunthagam may order in the browser. Needs trade.connection.manage. */
export function PortalAccessSection({ branches }: { branches: NonNullable<TradeConnections["branches"]> }) {
  const accesses = usePortalAccesses();
  const newLink = useNewPortalLink();
  const stockView = useSetPortalStockView();
  const end = useEndPortalAccess();
  const [giving, setGiving] = useState(false);
  const [made, setMade] = useState<PortalLink | null>(null);
  const [ending, setEnding] = useState<PortalAccess | null>(null);
  return (
    <section className="flex flex-col gap-3" aria-label="Retailer portal" data-testid="portal-accesses">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-[15px] font-medium text-ink">Customers without Marunthagam</h2>
          <p className="text-[13px] text-ink-3">They order in their browser at their own rates, and see their orders and what they owe you.</p>
        </div>
        <Button size="sm" variant="outline" onClick={() => setGiving(true)} data-testid="portal-give">
          Give portal access
        </Button>
      </div>
      {accesses.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void accesses.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(accesses.error, "Couldn't load the portal customers.")}
        </Callout>
      ) : (
        <DataTable
          label="Customers with portal access"
          rows={accesses.data?.items ?? []}
          getKey={(a) => a.id ?? ""}
          loading={accesses.isPending}
          emptyTitle="Nobody has portal access yet."
          columns={[
            { key: "customer", header: "Customer", cell: (a) => a.customerName },
            { key: "code", header: "Shop code", cell: (a) => <span className="font-mono">{a.shopCode}</span> },
            { key: "branch", header: "Orders go to", cell: (a) => a.branchName ?? "" },
            {
              key: "stock",
              header: "They see",
              cell: (a) =>
                a.status === "ENDED" ? (
                  ""
                ) : (
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={stockView.isPending}
                    aria-label={`${a.customerName}: ${a.showStockQty ? "show only whether there is stock" : "show the quantity in stock"}`}
                    onClick={() => stockView.mutate({ ...ref(a), showStockQty: !a.showStockQty }, { onError: (e) => toast.error(problemMessage(e)) })}
                  >
                    {a.showStockQty ? "Stock quantity" : "In stock or not"}
                  </Button>
                ),
            },
            {
              key: "status",
              header: "Status",
              cell: (a) => (
                <span className="flex flex-wrap items-center gap-2">
                  <Badge tint={accessStatus(a.status).tint}>{accessStatus(a.status).label}</Badge>
                  {a.lastSignInAt && a.status === "ACTIVE" && <span className="text-[12px] text-ink-3">{`last in ${formatDate(a.lastSignInAt)}`}</span>}
                </span>
              ),
            },
            {
              key: "do",
              header: <span className="sr-only">Actions</span>,
              cell: (a) =>
                a.status === "ENDED" ? null : (
                  <span className="flex justify-end gap-1">
                    <Button size="sm" variant="ghost" disabled={newLink.isPending} aria-label={`New link for ${a.customerName}`} onClick={() => newLink.mutate(ref(a), { onSuccess: setMade, onError: (e) => toast.error(problemMessage(e)) })}>
                      New link
                    </Button>
                    <Button size="sm" variant="ghost" aria-label={`End portal access of ${a.customerName}`} onClick={() => setEnding(a)}>
                      End
                    </Button>
                  </span>
                ),
            },
          ]}
        />
      )}
      <GivePortalAccessDialog open={giving} branches={branches} onClose={() => setGiving(false)} />
      <Dialog open={made !== null} onOpenChange={(o) => !o && setMade(null)}>
        {made && <PortalLinkCard link={made} onClose={() => setMade(null)} />}
      </Dialog>
      <ConfirmDialog
        open={ending !== null}
        onOpenChange={(o) => !o && setEnding(null)}
        title={`End portal access of ${ending?.customerName ?? ""}?`}
        description="They are signed out at once and can't order any more. Orders already placed stay."
        confirmLabel="End access"
        cancelLabel="Keep it"
        tone="destructive"
        pending={end.isPending}
        onConfirm={() =>
          ending &&
          end.mutate(ref(ending), {
            onSuccess: () => toast.success("Portal access ended."),
            onError: (e) => toast.error(problemMessage(e, "Couldn't end the access.")),
            onSettled: () => setEnding(null),
          })
        }
      />
    </section>
  );
}
