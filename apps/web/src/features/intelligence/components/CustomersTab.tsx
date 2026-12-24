"use client";

import { useState } from "react";
import type { IntelligenceCustomer } from "@marunthagam/api-client";
import { Badge, Callout, DataTable, Pagination, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { problemMessage } from "@/lib/problem";
import { INTELLIGENCE_PAGE_SIZE, useFlaggedCustomers } from "../queries";
import { useListState } from "../useListState";
import { CUSTOMER_FLAG, customerReason, flagOptions } from "../utils";
import { CustomerSheet } from "./CustomerSheet";
import { ListControls } from "./ListControls";

export function CustomersTab({ mayOpen }: { mayOpen: boolean }) {
  const s = useListState();
  const [open, setOpen] = useState<IntelligenceCustomer | null>(null);
  const filter = { branchId: s.branchId, flag: s.chosen, q: s.q };
  const list = useFlaggedCustomers(filter, s.page);
  const d = list.data;
  const rules = d?.rules;
  const columns: TableColumn<IntelligenceCustomer>[] = [
    { key: "name", header: "Customer", className: "py-2 min-w-[130px]", cell: (r) => <span className="flex flex-col"><span className="font-medium text-ink">{r.name}</span>{r.code && <span className="text-[12px] text-ink-3">{r.code}</span>}</span> },
    { key: "why", header: "Why", className: "py-2 min-w-[240px]", cell: (r) => <span className="flex flex-col items-start gap-1"><span className="flex flex-wrap gap-1">{(r.flags ?? []).map((f) => <Badge key={f} tint={CUSTOMER_FLAG[f]?.tint ?? "slate"}>{CUSTOMER_FLAG[f]?.label ?? f}</Badge>)}</span><span className="text-[12.5px] text-ink-2">{customerReason(r, rules)}</span></span> },
    { key: "last", header: "Last bill", className: "whitespace-nowrap", cell: (r) => (r.lastBill ? formatDate(r.lastBill) : "None lately") },
    { key: "gap", header: "Usual gap", numeric: true, cell: (r) => (r.usualGapDays == null ? "Not known" : `${r.usualGapDays} days`) },
    { key: "recent", header: `Last ${rules?.compareDays ?? ""} days`, numeric: true, cell: (r) => formatMoney(r.recent ?? "0") },
    { key: "previous", header: "Before", numeric: true, cell: (r) => formatMoney(r.previous ?? "0") },
  ];
  return (
    <div className="flex flex-col gap-3">
      <ListControls search={s.search} onSearch={s.setSearch} placeholder="Search customer name or code" branch={s.branch} onBranch={s.setBranch} branches={d?.branches} flag={s.flag} onFlag={s.setFlag} flagLabel="Reason"
        options={flagOptions(CUSTOMER_FLAG, d?.counts, d?.creditVisible === false ? ["OVER_LIMIT", "NEAR_LIMIT"] : [])}
        action={<ExportButton permission="reporting.intelligence.export" request={{ path: "/api/v1/reports/intelligence/customers/export", query: filter, fallbackName: "customer-flags.csv" }} data-testid="intel-export" />} />
      {rules && (
        <p className="text-[12.5px] text-ink-3" data-testid="intel-rules">
          Stopped coming: no bill for over {rules.lapsedDays} days. May be leaving: away longer than {rules.churnGapPct}% of their usual gap. Buying less: down {rules.declinePct}% or more on the {rules.compareDays} days before.
          {d?.creditVisible ? ` Near the limit: ${rules.nearLimitPct}% used.` : " Credit limits show only to people who may see what customers owe at every branch."}
        </p>
      )}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the customers.")}</Callout> : (
        <DataTable label="Customers who need attention" rows={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={list.isPending} onRowClick={mayOpen ? setOpen : undefined} emptyTitle="No customer needs attention." data-testid="intel-customers" />
      )}
      <Pagination page={s.page} size={INTELLIGENCE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={s.setPage} busy={list.isFetching} noun="customers" />
      <CustomerSheet row={open} branchId={s.branchId} rules={rules} onClose={() => setOpen(null)} />
    </div>
  );
}
