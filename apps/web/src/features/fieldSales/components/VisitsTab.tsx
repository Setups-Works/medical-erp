"use client";

import { useState } from "react";
import { Badge, Button, Callout, DataTable, Pagination, formatMoney } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { FIELD_PAGE_SIZE, useFieldVisits, type VisitFilter } from "../queries";
import { fieldOrderStatus } from "../utils";
import { VisitDialog } from "./VisitDialog";

/** Visits, newest first: the salesman's own, or the team's. Give it a `key` that changes with the filter to start at page 1. */
export function VisitsTab({ filter }: { filter: VisitFilter }) {
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  const visits = useFieldVisits(filter, page);
  if (visits.isError)
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void visits.refetch()}>
            Try again
          </Button>
        }
      >
        {problemMessage(visits.error, "Couldn't load the visits.")}
      </Callout>
    );
  return (
    <div className="flex flex-col gap-3">
      <DataTable
        label="Visits"
        data-testid="field-visits"
        rows={visits.data?.items ?? []}
        getKey={(v) => v.id ?? ""}
        loading={visits.isPending}
        emptyTitle="No visits yet."
        columns={[
          {
            key: "customer",
            header: "Customer",
            cell: (v) => (
              <Button size="sm" variant="ghost" onClick={() => setOpenId(v.id ?? null)} aria-label={`Open the visit to ${v.customerName}`}>
                {v.customerName}
              </Button>
            ),
          },
          ...(filter.team ? [{ key: "salesman", header: "Salesman", cell: (v: { salesmanName?: string }) => v.salesmanName }] : []),
          { key: "at", header: "Visited", cell: (v) => (v.visitedAt ? formatDateTime(v.visitedAt) : "") },
          { key: "result", header: "Result", cell: (v) => (v.order ? <span className="font-mono">{v.order.orderNo}</span> : v.outcomeLabel) },
          { key: "total", header: "Before GST", numeric: true, cell: (v) => (v.order?.total ? formatMoney(v.order.total) : "") },
          { key: "status", header: "Order", cell: (v) => v.order && <Badge tint={fieldOrderStatus(v.order.status).tint}>{fieldOrderStatus(v.order.status).label}</Badge> },
        ]}
      />
      {(visits.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={FIELD_PAGE_SIZE} totalItems={visits.data?.totalItems ?? 0} totalPages={visits.data?.totalPages ?? 0} onPageChange={setPage} busy={visits.isFetching} noun="visits" />}
      <VisitDialog id={openId} onClose={() => setOpenId(null)} />
    </div>
  );
}
