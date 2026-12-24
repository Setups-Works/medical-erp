"use client";

import { Fragment, useEffect, useMemo, useState } from "react";
import { Button, Callout, EmptyState, Field, Pagination, ReportPage, SearchInput, Select, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate } from "@marunthagam/ui";
import { statementFilter } from "@marunthagam/validation";
import { useManufacturers } from "@/features/catalog/queries";
import { searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { STATEMENT_PAGE_SIZE, useStockStatement } from "../queries";
import { STATEMENT_NOTE, STATEMENT_SEND, STATEMENT_VIEW, groupByCompany, isSearchTooShort, monthLabel, monthOptions, qty } from "../utils";
import { EmailStatementDialog, type StatementCompany } from "./EmailStatementDialog";

/**
 * Stock and sales statement (/wholesale/stock-sales-statement, WHS-17): for a month, per company and medicine, opening
 * stock, purchase, purchase return, sales, sales return, free, other movements and closing stock, with totals for the whole
 * filter. Filters: month (this month or earlier), company (search), medicine text (2+ letters). Download CSV (Excel opens
 * it), print the page, and email one company its statement (to the address on its record). Read only; needs
 * inventory.statement.view, emailing needs inventory.statement.send. The API checks every call.
 */
export function StockStatementScreen() {
  const permissions = usePermissions();
  const canView = permissions.has(STATEMENT_VIEW);
  const canSend = permissions.has(STATEMENT_SEND);
  const today = indiaToday();
  const currentMonth = today.slice(0, 7);
  const [month, setMonth] = useState(currentMonth);
  const [company, setCompany] = useState<StatementCompany | null>(null);
  const [companyText, setCompanyText] = useState("");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const companyQ = searchTerm(useDebouncedValue(companyText));
  const [page, setPage] = useState(0);
  const [emailing, setEmailing] = useState(false);
  const check = statementFilter(currentMonth).safeParse({ month });
  const statement = useStockStatement({ month, manufacturerId: company?.id, q }, page, check.success && (canView || permissions.isPending));
  const companies = useManufacturers({ q: companyQ, active: true }, 0);
  const denied = !permissions.isPending && !permissions.isError && !canView;

  useEffect(() => setPage(0), [month, company?.id, q]);

  const header = { eyebrow: "Wholesale", title: "Stock & sales statement", description: "What each company's medicines did in a month: stock at the start, purchases, sales, returns, free and stock at the end." };
  const months = useMemo(() => monthOptions(currentMonth), [currentMonth]);
  const data = statement.data;
  const groups = groupByCompany(data?.items ?? []);
  const totals = data?.totals;

  if (denied) {
    return (
      <ReportPage {...header}>
        <div data-testid="stmt-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see the stock and sales statement. Ask the business owner if you need it.</Callout>
        </div>
      </ReportPage>
    );
  }

  const filters = (
    <div className="flex flex-col gap-2 print:hidden">
      <div className="flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-end" data-testid="stmt-filters">
        <Field label="Month" error={check.success ? undefined : check.error.issues[0]?.message} className="sm:w-52">
          <Select value={month} onValueChange={setMonth} options={months} data-testid="stmt-month" />
        </Field>
        {company ? (
          <div className="flex items-center gap-2 pb-1">
            <span className="text-[12.5px] text-ink-3">Company</span>
            <span className="text-[13.5px] font-medium text-ink" data-testid="stmt-company">{company.name}</span>
            <Button type="button" variant="ghost" size="sm" onClick={() => { setCompany(null); setCompanyText(""); }} data-testid="stmt-company-clear">All companies</Button>
          </div>
        ) : (
          <div className="sm:w-72">
            <SearchPicker
              label="Company"
              placeholder="Search a company, or leave for all"
              testId="stmt-company-picker"
              text={companyText}
              onTextChange={setCompanyText}
              hits={companies.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", detail: c.email }))}
              searching={companies.isFetching}
              active={Boolean(companyQ)}
              error={companies.isError ? problemMessage(companies.error, "Couldn't search the companies.") : null}
              emptyText="No company matches."
              onPick={(id) => {
                const c = companies.data?.items?.find((x) => x.id === id);
                setCompany({ id, name: c?.name ?? "", email: c?.email });
              }}
            />
          </div>
        )}
        <SearchInput value={search} onChange={setSearch} placeholder="Search medicine name or code" label="Search the statement" data-testid="stmt-search" />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const actions = (
    <span className="flex flex-wrap gap-2 print:hidden">
      <Button variant="outline" size="sm" onClick={() => window.print()} data-testid="stmt-print">Print</Button>
      <ExportButton permission={STATEMENT_VIEW} disabled={!check.success} request={{ path: "/api/v1/stock-statements", query: { month, manufacturerId: company?.id, q }, fallbackName: `stock-sales-statement-${month}.csv` }} data-testid="stmt-export" />
      {canSend && (
        <Button size="sm" disabled={!company || !check.success} onClick={() => setEmailing(true)} title={company ? undefined : "Choose a company first"} data-testid="stmt-email">Email to company</Button>
      )}
    </span>
  );

  const body = !check.success ? (
    <Callout tone="warning">{check.error.issues[0]?.message}</Callout>
  ) : statement.isError ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void statement.refetch()} data-testid="stmt-retry">Try again</Button>}>
      {problemMessage(statement.error, "Couldn't load the statement.")}
    </Callout>
  ) : statement.isPending ? (
    <Skeleton className="h-48" />
  ) : groups.length === 0 ? (
    <div data-testid="stmt-empty"><EmptyState title={q || company ? "No medicines match." : `No stock or movement in ${monthLabel(month)}.`} /></div>
  ) : (
    <Table aria-label="Stock and sales statement" data-testid="stmt-table">
      <THead>
        <tr>
          <Th>Medicine</Th>
          <Th numeric>Opening</Th>
          <Th numeric>Purchase</Th>
          <Th numeric>Purchase return</Th>
          <Th numeric>Sales</Th>
          <Th numeric>Sales return</Th>
          <Th numeric>Free</Th>
          <Th numeric>Other</Th>
          <Th numeric>Closing</Th>
        </tr>
      </THead>
      <TBody>
        {groups.map((g) => (
          <Fragment key={g.key}>
            <Tr data-testid="stmt-company-row">
              <Td colSpan={9} className="bg-sunken text-[12.5px] font-medium text-ink-2">{g.name}</Td>
            </Tr>
            {g.rows.map((r) => (
              <Tr key={r.itemId} data-testid="stmt-row">
                <Td>
                  {r.itemName}
                  {r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}
                </Td>
                <Td numeric>{qty(r.opening)}</Td>
                <Td numeric>{qty(r.purchase)}</Td>
                <Td numeric>{qty(r.purchaseReturn)}</Td>
                <Td numeric>{qty(r.sales)}</Td>
                <Td numeric>{qty(r.salesReturn)}</Td>
                <Td numeric>{qty(r.free)}</Td>
                <Td numeric>{qty(r.other)}</Td>
                <Td numeric className="font-medium">{qty(r.closing)}</Td>
              </Tr>
            ))}
          </Fragment>
        ))}
        {totals && (
          <Tr data-testid="stmt-totals">
            <Td className="font-medium">All medicines ({totals.itemCount})</Td>
            <Td numeric>{qty(totals.opening)}</Td>
            <Td numeric>{qty(totals.purchase)}</Td>
            <Td numeric>{qty(totals.purchaseReturn)}</Td>
            <Td numeric>{qty(totals.sales)}</Td>
            <Td numeric>{qty(totals.salesReturn)}</Td>
            <Td numeric>{qty(totals.free)}</Td>
            <Td numeric>{qty(totals.other)}</Td>
            <Td numeric className="font-medium">{qty(totals.closing)}</Td>
          </Tr>
        )}
      </TBody>
    </Table>
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={actions}
        filters={filters}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={STATEMENT_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={statement.isFetching} noun="medicines" />
            <p className="text-[12.5px] text-ink-3" data-testid="stmt-note">
              {data?.inProgress ? `${monthLabel(month)} is still running: figures are up to ${formatDate(today)}. ` : ""}
              {STATEMENT_NOTE}
            </p>
          </div>
        }
      >
        <div data-testid="stmt">{body}</div>
      </ReportPage>
      <EmailStatementDialog company={emailing ? company : null} month={month} onClose={() => setEmailing(false)} />
    </>
  );
}
