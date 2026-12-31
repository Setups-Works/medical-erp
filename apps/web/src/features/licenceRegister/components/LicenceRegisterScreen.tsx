"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { OwnLicenceRow, PartyLicenceRow } from "@marunthagam/api-client";
import { Badge, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { LICENCE_PAGE_SIZE, useOwnLicences, usePartyLicences } from "../queries";

const ALL = "ALL";
const STATUS_OPTIONS = [{ value: ALL, label: "Any" }, { value: "EXPIRED", label: "Expired" }, { value: "EXPIRING", label: "Expiring" }, { value: "VALID", label: "Valid" }];
const TINT: Record<string, "red" | "amber" | "green"> = { EXPIRED: "red", EXPIRING: "amber", VALID: "green" };
const LABEL: Record<string, string> = { EXPIRED: "Expired", EXPIRING: "Expiring", VALID: "Valid" };

function when(daysLeft: number | undefined | null) {
  if (daysLeft === undefined || daysLeft === null) return "";
  if (daysLeft < 0) return `${-daysLeft} ${daysLeft === -1 ? "day" : "days"} ago`;
  return daysLeft === 0 ? "today" : `in ${daysLeft} ${daysLeft === 1 ? "day" : "days"}`;
}

/** Where a party's own page is: customers and retailers share the customer page, suppliers have theirs. */
const partyHref = (r: PartyLicenceRow) => (r.partyType === "SUPPLIER" ? `/masters/suppliers/detail/?id=${r.partyId}` : `/masters/customers/detail/?id=${r.partyId}`);

/**
 * Drug licence management (/compliance/licences, CMP-05, PTY-04): the business's own licences (company and the branches the viewer works at) and its suppliers', retailers' and customers'
 * licences, each with its expiry status (expired, expiring within the window the server reports, valid), soonest first. The expiry alerts are in the notification centre; whether a sale to a
 * retailer with an expired licence is refused is the tenant setting under Settings. Read-only; needs compliance.licence.view. Licences are edited on the branch or party page.
 */
export function LicenceRegisterScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("compliance.licence.view");
  const header = { eyebrow: "Prescription & pharmacy compliance", title: "Drug licences", description: "Your licences and your suppliers', retailers' and customers' licences, with their expiry." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the licence register. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="own">
        <TabsList>
          <TabsTrigger value="own">Our licences</TabsTrigger>
          <TabsTrigger value="parties">Suppliers and customers</TabsTrigger>
        </TabsList>
        <TabsContent value="own"><OwnTab enabled={canView} /></TabsContent>
        <TabsContent value="parties"><PartiesTab enabled={canView} /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}

function OwnTab({ enabled }: { enabled: boolean }) {
  const [status, setStatus] = useState(ALL);
  const q = useOwnLicences(status === ALL ? "" : status, enabled);
  const d = q.data;
  const columns: DataColumn<OwnLicenceRow>[] = [
    { id: "kind", header: "Licence", track: "minmax(0,1.2fr)", cell: (r) => <><span className="block truncate font-medium text-ink">{r.kindLabel}</span><span className="block truncate font-mono text-[12.5px] text-ink-3">{r.number}</span></> },
    { id: "where", header: "Held by", track: "minmax(0,1.2fr)", className: "truncate text-ink-2", cell: (r) => (r.branchName ? `${r.companyName}, ${r.branchName}` : r.companyName) },
    { id: "valid", header: "Valid until", track: "150px", className: "text-ink-2", cell: (r) => (r.validTo ? <>{formatDate(r.validTo)}<span className="block text-[12px] text-ink-3">{when(r.daysLeft)}</span></> : "No end date") },
    { id: "status", header: "Status", track: "110px", cell: (r) => <Badge tint={TINT[r.status ?? "VALID"]}>{LABEL[r.status ?? "VALID"]}</Badge> },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="licences-own">
      {d && (d.expired ?? 0) > 0 && <Callout tone="critical" data-testid="licences-own-expired">{d.expired} of your licences {d.expired === 1 ? "has" : "have"} expired. Renew {d.expired === 1 ? "it" : "them"} on the branch page.</Callout>}
      {d && (d.expiring ?? 0) > 0 && <Callout tone="warning" data-testid="licences-own-expiring">{d.expiring} {d.expiring === 1 ? "licence ends" : "licences end"} within {d.expiringDays} days.</Callout>}
      <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={STATUS_OPTIONS} />
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the licences.")}</Callout> : q.isPending ? <Skeleton className="h-32" /> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns}
          stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-medium">{r.kindLabel}</span><Badge tint={TINT[r.status ?? "VALID"]}>{LABEL[r.status ?? "VALID"]}</Badge></span><span className="font-mono text-[12.5px] text-ink-3">{r.number}</span><span className="text-[12.5px] text-ink-3">{r.branchName ?? r.companyName}{r.validTo ? ` · ${formatDate(r.validTo)}` : ""}</span></>)}
          loading={false} emptyTitle="No licence matches." data-testid="licences-own-list" />
      )}
    </div>
  );
}

function PartiesTab({ enabled }: { enabled: boolean }) {
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const term = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const q = usePartyLicences({ status: status === ALL ? undefined : status, q: term }, page, enabled);
  useEffect(() => setPage(0), [status, term]);
  const d = q.data;
  const columns: DataColumn<PartyLicenceRow>[] = [
    { id: "party", header: "Party", track: "minmax(0,1.3fr)", cell: (r) => <Link href={partyHref(r)} className="block truncate font-medium text-ink underline-offset-2 hover:underline">{r.partyName}</Link> },
    { id: "kind", header: "Licence", track: "minmax(0,1.2fr)", cell: (r) => <><span className="block truncate text-ink-2">{r.kindLabel}{r.form ? ` · Form ${r.form}` : ""}</span><span className="block truncate font-mono text-[12.5px] text-ink-3">{r.number}</span></> },
    { id: "valid", header: "Valid until", track: "150px", className: "text-ink-2", cell: (r) => <>{formatDate(r.validTo ?? "")}<span className="block text-[12px] text-ink-3">{when(r.daysLeft)}</span></> },
    { id: "status", header: "Status", track: "110px", cell: (r) => <Badge tint={TINT[r.status ?? "VALID"]}>{LABEL[r.status ?? "VALID"]}</Badge> },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="licences-parties">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search party or licence number" label="Search licences" data-testid="licences-search" />
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={STATUS_OPTIONS} />
      </div>
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the licences.")}</Callout> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns}
          stacked={(r) => (<><span className="flex items-center gap-2"><Link href={partyHref(r)} className="font-medium">{r.partyName}</Link><Badge tint={TINT[r.status ?? "VALID"]}>{LABEL[r.status ?? "VALID"]}</Badge></span><span className="font-mono text-[12.5px] text-ink-3">{r.number}</span><span className="text-[12.5px] text-ink-3">{formatDate(r.validTo ?? "")}</span></>)}
          loading={q.isPending} emptyTitle="No licence matches." data-testid="licences-party-list" />
      )}
      <Pagination page={page} size={LICENCE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="licences" />
    </div>
  );
}
