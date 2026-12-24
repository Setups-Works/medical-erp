"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { TradeConnections } from "@marunthagam/api-client";
import { Badge, Button, DataTable, formatDate, type Tint } from "@marunthagam/ui";
import { PortalAccessSection } from "@/features/portal/components/PortalAccessSection";
import { problemMessage } from "@/lib/problem";
import { useSetStockView } from "../queries";
import { EndLinkDialog, type LinkRef } from "./EndLinkDialog";
import { InviteRetailerDialog } from "./InviteRetailerDialog";

const STATUS: Record<string, { label: string; tint: Tint }> = {
  INVITED: { label: "Code not used yet", tint: "amber" },
  EXPIRED: { label: "Code expired", tint: "slate" },
  ACTIVE: { label: "Linked", tint: "green" },
  ENDED: { label: "Ended", tint: "slate" },
};

/** The customers who may order online from this business, and whether they see quantities or only "in stock". */
export function RetailersTab({ connections, loading }: { connections?: TradeConnections; loading: boolean }) {
  const [inviting, setInviting] = useState(false);
  const [ending, setEnding] = useState<LinkRef | null>(null);
  const stockView = useSetStockView();
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-[13px] text-ink-3">
          Their orders arrive as drafts under{" "}
          <Link href="/wholesale/retailer-orders/" className="underline underline-offset-2">
            Retailer orders
          </Link>
          , at the rates on their price list.
        </p>
        <Button size="sm" onClick={() => setInviting(true)} data-testid="trade-invite">
          Invite a retailer
        </Button>
      </div>
      <DataTable
        label="Retailers"
        rows={connections?.retailers ?? []}
        getKey={(r) => r.id ?? ""}
        loading={loading}
        emptyTitle="No retailers invited yet."
        columns={[
          { key: "customer", header: "Customer", cell: (r) => r.customerName },
          { key: "business", header: "Business on Marunthagam", cell: (r) => r.retailerName ?? "" },
          { key: "branch", header: "Orders go to", cell: (r) => r.branchName ?? "" },
          {
            key: "stock",
            header: "They see",
            cell: (r) =>
              r.status === "ENDED" || r.status === "EXPIRED" ? (
                ""
              ) : (
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={stockView.isPending}
                  aria-label={`${r.customerName}: ${r.showStockQty ? "show only whether there is stock" : "show the quantity in stock"}`}
                  onClick={() => stockView.mutate({ id: r.id ?? "", version: r.version ?? 0, showStockQty: !r.showStockQty }, { onError: (e) => toast.error(problemMessage(e)) })}
                >
                  {r.showStockQty ? "Stock quantity" : "In stock or not"}
                </Button>
              ),
          },
          {
            key: "status",
            header: "Status",
            cell: (r) => (
              <span className="flex flex-wrap items-center gap-2">
                <Badge tint={STATUS[r.status ?? ""]?.tint}>{STATUS[r.status ?? ""]?.label}</Badge>
                {r.status === "INVITED" && r.codeExpiresAt && <span className="text-[12px] text-ink-3">until {formatDate(r.codeExpiresAt)}</span>}
              </span>
            ),
          },
          {
            key: "end",
            header: "",
            cell: (r) =>
              r.status === "ENDED" ? null : (
                <Button size="sm" variant="ghost" onClick={() => setEnding({ id: r.id ?? "", version: r.version ?? 0, name: r.customerName ?? "", invite: r.status !== "ACTIVE" })}>
                  {r.status === "ACTIVE" ? "End link" : "Cancel code"}
                </Button>
              ),
          },
        ]}
      />
      <InviteRetailerDialog open={inviting} branches={connections?.branches ?? []} days={connections?.inviteDays} onClose={() => setInviting(false)} />
      <EndLinkDialog link={ending} onClose={() => setEnding(null)} />
      <div className="mt-4">
        <PortalAccessSection branches={connections?.branches ?? []} />
      </div>
    </div>
  );
}
