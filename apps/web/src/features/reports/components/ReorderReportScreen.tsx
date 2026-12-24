"use client";

import Link from "next/link";
import { useState } from "react";
import { isApiError, type ReorderRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, Field, FilterBar, ReportPage, Select, type TableColumn } from "@marunthagam/ui";
import { useReorderSuggestions } from "@/features/purchase/reorderQueries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "./ExportButton";

const PERMISSION = "purchase.reorder.view";

const COLUMNS: TableColumn<ReorderRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => r.itemName },
  { key: "onHand", header: "On hand", numeric: true, cell: (r) => r.onHand },
  { key: "onOrder", header: "On order", numeric: true, cell: (r) => r.onOrder },
  { key: "sale", header: "Average daily sale", numeric: true, cell: (r) => r.avgDailySale },
  { key: "point", header: "Reorder point", numeric: true, cell: (r) => r.reorderPoint },
  { key: "suggested", header: "Suggested quantity", numeric: true, cell: (r) => r.suggestedQty },
  { key: "supplier", header: "Supplier", cell: (r) => r.supplierName ?? "—" },
];

/** Reorder report (/reports/reorder, PUR-11): the purchase requirement of a branch, to read, print and download. */
export function ReorderReportScreen() {
  const permissions = usePermissions();
  const [branch, setBranch] = useState<string>();
  const query = useReorderSuggestions(branch, !permissions.isPending && permissions.has(PERMISSION));
  const header = { eyebrow: "Reports", title: "Reorder report" } as const;

  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the reorder report. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const data = query.data;
  const branches = data?.branches ?? [];
  const branchId = data?.branchId ?? "";

  return (
    <ReportPage
      {...header}
      description={data ? `Sales of the last ${data.velocityDays} days, ${data.leadTimeDays} days of lead time and ${data.coverDays} days of cover.` : "What to buy, from stock levels and recent sales."}
      actions={<ExportButton permission={PERMISSION} disabled={!branchId} request={{ path: "/api/v1/reorder/suggestions/export", query: { branchId: branchId || undefined }, fallbackName: "reorder.csv" }} data-testid="reorder-report-export" />}
      filters={
        branches.length > 1 ? (
          <FilterBar>
            <Field label="Branch">
              <Select value={branchId} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} data-testid="reorder-report-branch" />
            </Field>
          </FilterBar>
        ) : undefined
      }
      footer={
        <Link href="/inventory/reorder/" className="underline underline-offset-4">
          Order from the suggestions
        </Link>
      }
    >
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="reorder-report-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the reorder report.")}
        </Callout>
      ) : (
        <DataTable label="Purchase requirement" rows={data?.rows ?? []} getKey={(r) => r.itemId ?? ""} columns={COLUMNS} loading={query.isPending} emptyTitle="Nothing needs ordering in this branch." data-testid="reorder-report" />
      )}
    </ReportPage>
  );
}
