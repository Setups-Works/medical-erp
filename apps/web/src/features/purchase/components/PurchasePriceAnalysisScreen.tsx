"use client";

import { useEffect, useState } from "react";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Select, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { purchasePriceAnalysisFilter } from "@marunthagam/validation";
import { useBranches } from "@/features/branches/queries";
import { useSuppliers } from "@/features/party/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PRICE_ANALYSIS_PAGE_SIZE, usePriceAnalysisDetail, usePriceAnalysisItems } from "../queries";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const VIEW_PERMISSION = "purchase.supplierprice.view";
const ALL = "all";

export function PurchasePriceAnalysisScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const canView = permissions.has(VIEW_PERMISSION);
  const [search, setSearch] = useState("");
  const [supplierId, setSupplierId] = useState(ALL);
  const [branchId, setBranchId] = useState(ALL);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);

  const suppliers = useSuppliers({ q: "", active: true }, 0);
  const branches = useBranches(undefined, 0);
  const check = purchasePriceAnalysisFilter.safeParse({ q: search, supplierId, from, to });
  const rangeIssue = check.success ? undefined : check.error.issues.find((i) => i.path[0] === "from")?.message;
  const filter = {
    q: search.trim() || undefined,
    supplierId: supplierId === ALL ? undefined : supplierId,
    branchId: branchId === ALL ? undefined : branchId,
    from: from || undefined,
    to: to || undefined,
  };
  const query = usePriceAnalysisItems(filter, page, canView && !rangeIssue);
  const detail = usePriceAnalysisDetail(selectedId, filter, 0);

  useEffect(() => setPage(0), [search, supplierId, branchId, from, to]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "/" && !event.defaultPrevented) {
        event.preventDefault();
        document.querySelector<HTMLInputElement>("[data-testid='price-analysis-search']")?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const header = { eyebrow, title: "Purchase price analysis", };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see purchase price analysis. Ask the business owner if you need it.</Callout></ReportPage>;
  }

  const supplierOptions = [
    { value: ALL, label: "All suppliers" },
    ...(suppliers.data?.items ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" })),
  ];
  const branchOptions = [
    { value: ALL, label: "All branches" },
    ...(branches.data?.items ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" })),
  ];

  const filters = (
    <FilterBar
      canClear={Boolean(search || supplierId !== ALL || branchId !== ALL || from || to)}
      onClear={() => { setSearch(""); setSupplierId(ALL); setBranchId(ALL); setFrom(""); setTo(""); }}
      data-testid="price-analysis-filters"
    >
      <div className="sm:w-[280px]">
        <SearchInput className="sm:w-full" value={search} onChange={setSearch} placeholder="Medicine name or code" label="Search medicines" data-testid="price-analysis-search" />
      </div>
      <Field label="Supplier">
        <Select value={supplierId} onValueChange={setSupplierId} options={supplierOptions} />
      </Field>
      <Field label="Branch">
        <Select value={branchId} onValueChange={setBranchId} options={branchOptions} />
      </Field>
      <Field label="From" error={rangeIssue}>
        <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
      </Field>
      <Field label="To">
        <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
      </Field>
    </FilterBar>
  );

  type PriceRow = {
    itemId?: string;
    itemCode?: string;
    itemName?: string;
    lowestRate?: string;
    highestRate?: string;
    latestRate?: string;
    latestSupplierName?: string;
    latestDate?: string;
    changePct?: string;
  };
  const columns: TableColumn<PriceRow>[] = [
    { key: "medicine", header: "Medicine", cell: (r) => (
      <Button variant="ghost" size="sm" className="h-auto justify-start px-0 text-left" onClick={() => setSelectedId(r.itemId ?? null)}>
        <span>{r.itemName}<span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span></span>
      </Button>
    ) },
    { key: "lowest", header: "Lowest", numeric: true, cell: (r) => formatMoney(r.lowestRate) },
    { key: "highest", header: "Highest", numeric: true, cell: (r) => formatMoney(r.highestRate) },
    { key: "latest", header: "Latest", numeric: true, cell: (r) => formatMoney(r.latestRate) },
    { key: "supplier", header: "Latest supplier", cell: (r) => r.latestSupplierName ?? "—" },
    { key: "date", header: "Last bought", cell: (r) => r.latestDate ? formatDate(r.latestDate) : "—" },
    { key: "change", header: "Change", numeric: true, cell: (r) => r.changePct ? (
      <Badge tint={Number(r.changePct) > 0 ? "amber" : "green"}>{r.changePct}%</Badge>
    ) : "—" },
  ];

  const detailCard = selectedId ? (
    <Card className="flex flex-col gap-3" data-testid="price-analysis-detail">
      {detail.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void detail.refetch()}>Try again</Button>}>
          {problemMessage(detail.error, "Couldn't load this medicine's purchase history.")}
        </Callout>
      ) : detail.isPending ? (
        <p className="text-[13px] text-ink-3">Loading purchase history…</p>
      ) : (
        <>
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <h2 className="text-[14px] font-medium text-ink">{detail.data?.itemName ?? "Medicine"}</h2>
            <Button variant="ghost" size="sm" onClick={() => setSelectedId(null)}>Close</Button>
          </div>
          <p className="text-[12.5px] text-ink-3">
            Lowest {formatMoney(detail.data?.lowestRate)} · Highest {formatMoney(detail.data?.highestRate)} ·
            Latest {formatMoney(detail.data?.latestRate)} · {detail.data?.supplierCount ?? 0} suppliers
          </p>
          <DataTable
            label="Purchase rate history"
            rows={detail.data?.items ?? []}
            getKey={(r) => r.invoiceId ?? r.docNo ?? ""}
            columns={[
              { key: "supplier", header: "Supplier", cell: (r) => r.supplierName ?? "—" },
              { key: "invoice", header: "Invoice", cell: (r) => <span className="font-mono text-[12.5px]">{r.supplierInvoiceNo || r.docNo}</span> },
              { key: "date", header: "Date", cell: (r) => r.invoiceDate ? formatDate(r.invoiceDate) : "—" },
              { key: "qty", header: "Qty", numeric: true, cell: (r) => r.qty },
              { key: "rate", header: "Rate", numeric: true, cell: (r) => formatMoney(r.rate) },
              { key: "change", header: "Vs previous", numeric: true, cell: (r) => r.changePct ? <Badge tint={Number(r.changePct) > 0 ? "amber" : "green"}>{r.changePct}%</Badge> : "First" },
            ]}
            emptyTitle="No posted purchase lines match."
            data-testid="price-analysis-history"
          />
          <Pagination
            page={detail.data?.page ?? 0}
            size={PRICE_ANALYSIS_PAGE_SIZE}
            totalItems={detail.data?.totalItems ?? 0}
            totalPages={detail.data?.totalPages ?? 0}
            onPageChange={() => undefined}
            noun="purchases"
          />
        </>
      )}
    </Card>
  ) : null;

  return (
    <ReportPage {...header} filters={filters}>
      {rangeIssue && <Callout tone="warning">{rangeIssue}</Callout>}
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
          {problemMessage(query.error, "Couldn't load purchase price analysis.")}
        </Callout>
      ) : (
        <>
          {detailCard}
          <DataTable
            label="Purchase prices"
            rows={query.data?.items ?? []}
            getKey={(r) => r.itemId ?? r.itemName ?? ""}
            columns={columns}
            loading={query.isPending}
            emptyTitle="No posted purchase prices match."
            data-testid="price-analysis-table"
          />
          <Pagination
            page={page}
            size={PRICE_ANALYSIS_PAGE_SIZE}
            totalItems={query.data?.totalItems ?? 0}
            totalPages={query.data?.totalPages ?? 0}
            onPageChange={setPage}
            busy={query.isFetching}
            noun="medicines"
          />
        </>
      )}
    </ReportPage>
  );
}
