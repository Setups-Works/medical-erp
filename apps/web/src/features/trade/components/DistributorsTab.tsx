"use client";

import { useState } from "react";
import type { TradeDistributor } from "@marunthagam/api-client";
import { Badge, Button, DataTable, formatDate } from "@marunthagam/ui";
import { EndLinkDialog, type LinkRef } from "./EndLinkDialog";
import { JoinDistributorDialog } from "./JoinDistributorDialog";

/** The distributors this business orders from. */
export function DistributorsTab({ rows, loading, canLink }: { rows: TradeDistributor[]; loading: boolean; canLink: boolean }) {
  const [joining, setJoining] = useState(false);
  const [ending, setEnding] = useState<LinkRef | null>(null);
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-[13px] text-ink-3">Ask your distributor for a code, then enter it here.</p>
        {canLink && (
          <Button size="sm" onClick={() => setJoining(true)} data-testid="trade-join">
            Enter a code
          </Button>
        )}
      </div>
      <DataTable
        label="Distributors"
        rows={rows}
        getKey={(r) => r.id ?? ""}
        loading={loading}
        emptyTitle="No distributors linked yet."
        columns={[
          { key: "name", header: "Distributor", cell: (r) => r.name },
          { key: "supplier", header: "Your supplier", cell: (r) => r.supplierName ?? "" },
          { key: "since", header: "Linked on", cell: (r) => (r.joinedAt ? formatDate(r.joinedAt) : "") },
          { key: "status", header: "Status", cell: (r) => <Badge tint={r.status === "ACTIVE" ? "green" : "slate"}>{r.status === "ACTIVE" ? "Linked" : "Ended"}</Badge> },
          {
            key: "end",
            header: "",
            cell: (r) =>
              canLink && r.status === "ACTIVE" ? (
                <Button size="sm" variant="ghost" onClick={() => setEnding({ id: r.id ?? "", version: r.version ?? 0, name: r.name ?? "" })}>
                  End link
                </Button>
              ) : null,
          },
        ]}
      />
      <JoinDistributorDialog open={joining} onClose={() => setJoining(false)} />
      <EndLinkDialog link={ending} onClose={() => setEnding(null)} />
    </div>
  );
}
