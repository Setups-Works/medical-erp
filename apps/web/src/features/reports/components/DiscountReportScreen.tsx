"use client";

import { useEffect, useState } from "react";
import { isApiError, type DiscountItemRow, type DiscountUserRow } from "@meno/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Icon, Input, Pagination, ReportPage, Segmented, formatMoney, type TableColumn } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "./ExportButton";
import { isHistoryFilterProblem } from "../purchaseHistoryUtils";
import { DISCOUNT_PAGE_SIZE, useDiscountItems, useDiscountUsers } from "../queries";

const PERMISSION = "reporting.discount.view";

type View = "ITEMS" | "USERS";
const VIEW_OPTIONS = [
  { value: "ITEMS", label: "By medicine" },
  { value: "USERS", label: "By user" },
] as const;

const pct = (v: string | undefined) => (v ? `${v}%` : "");

const ITEM_COLUMNS: TableColumn<DiscountItemRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
  { key: "lines", header: "Discounted lines", numeric: true, cell: (r) => r.lineCount },
  { key: "bills", header: "Bills", numeric: true, cell: (r) => r.invoiceCount },
  { key: "gross", header: "Before discount", numeric: true, cell: (r) => formatMoney(r.gross) },
  { key: "discount", header: "Discount", numeric: true, cell: (r) => formatMoney(r.discount) },
  { key: "pct", header: "Share", numeric: true, cell: (r) => pct(r.discountPct) },
];

const USER_COLUMNS: TableColumn<DiscountUserRow>[] = [
  { key: "user", header: "User", cell: (r) => r.userName ?? <span className="text-ink-3">No user recorded</span> },
  { key: "bills", header: "Bills with a discount", numeric: true, cell: (r) => r.invoiceCount },
  { key: "gross", header: "Before discount", numeric: true, cell: (r) => formatMoney(r.gross) },
  { key: "discount", header: "Discount", numeric: true, cell: (r) => formatMoney(r.discount) },
  { key: "pct", header: "Share", numeric: true, cell: (r) => pct(r.discountPct) },
];

/**
 * Discount report (/reports/discounts, RPT-15): how much discount was given, by medicine (line discounts) and by the
 * user who made the bill (bill discounts), biggest first, over posted bills only. "Share" is discount over the value
 * before discount. There is no discount reason on a bill yet, so there is no by-reason view. Read-only; needs
 * reporting.discount.view and the API checks every call. Nothing writes sales invoices yet, so for now it is empty.
 */
export function DiscountReportScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<View>("ITEMS");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  const filter = rangeBad ? {} : { q, from: from || undefined, to: to || undefined };
  const items = useDiscountItems(filter, page, !rangeBad && view === "ITEMS");
  const users = useDiscountUsers(filter, page, !rangeBad && view === "USERS");
  const active = view === "ITEMS" ? items : users;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (active.isError && isApiError(active.error) && active.error.status === 403);

  useEffect(() => setPage(0), [q, from, to, view]);

  const header = { eyebrow: "Reports", title: "Discount report" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the discount report. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q || from || to);
  const failed = active.isError && !rangeBad;
  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="View" value={view} onValueChange={(v) => setView(v as View)} options={VIEW_OPTIONS} />
      <div className="flex flex-col gap-1.5">
        <div className="relative flex items-center sm:w-[380px]">
          <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder={view === "ITEMS" ? "Search medicine name or code" : "Search user name"} aria-label="Search discounts" className="pr-3 pl-9" data-testid="discount-search" />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>
      <FilterBar
        onClear={() => {
          setSearch("");
          setFrom("");
          setTo("");
        }}
        canClear={filtered || Boolean(search)}
        data-testid="discount-filters"
      >
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const empty = filtered ? "No discounts match." : "No discount has been given yet. Billing is not built yet.";
  const body = failed ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void active.refetch()} data-testid="discount-retry">Try again</Button>}>
      {isApiError(active.error) && isHistoryFilterProblem(active.error.code) ? problemMessage(active.error) : problemMessage(active.error, "Couldn't load the discount report.")}
    </Callout>
  ) : view === "ITEMS" ? (
    <DataTable label="Discount by medicine" rows={rangeBad ? [] : (items.data?.items ?? [])} getKey={(r) => r.itemId ?? r.itemName ?? ""} columns={ITEM_COLUMNS} loading={!rangeBad && items.isPending} emptyTitle={empty} data-testid="discount-items" />
  ) : (
    <DataTable label="Discount by user" rows={rangeBad ? [] : (users.data?.items ?? [])} getKey={(r) => r.userId ?? "none"} columns={USER_COLUMNS} loading={!rangeBad && users.isPending} emptyTitle={empty} data-testid="discount-users" />
  );

  return (
    <ReportPage
      {...header}
      description="How much discount was given, medicine by medicine or user by user. Cancelled bills are not counted."
      actions={<ExportButton permission="reporting.discount.export" disabled={rangeBad} request={{ path: view === "ITEMS" ? "/api/v1/reports/discounts/export/items" : "/api/v1/reports/discounts/export/users", query: { q, from: from || undefined, to: to || undefined }, fallbackName: view === "ITEMS" ? "discount-items.csv" : "discount-users.csv" }} data-testid="discount-export" />}
      filters={filters}
      footer={<Pagination page={page} size={DISCOUNT_PAGE_SIZE} totalItems={rangeBad ? 0 : (active.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (active.data?.totalPages ?? 0)} onPageChange={setPage} busy={active.isFetching} noun={view === "ITEMS" ? "medicines" : "users"} />}
    >
      {body}
    </ReportPage>
  );
}
