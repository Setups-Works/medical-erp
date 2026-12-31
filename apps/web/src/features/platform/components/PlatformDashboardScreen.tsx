"use client";

import { useEffect, useState } from "react";
import type { PlatformBusiness } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, PageHeader, Pagination, SearchInput, Segmented, Skeleton, formatCount, formatDate } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { BUSINESS_PAGE_SIZE, useBusinesses, usePlatformDashboard } from "../businessQueries";
import { usePlatformStaff } from "../session";
import { AnalyticsPanel } from "./AnalyticsPanel";
import { BusinessManage } from "./BusinessManage";

const STATUS = [
  { value: "", label: "All" },
  { value: "ACTIVE", label: "Active" },
  { value: "SUSPENDED", label: "Suspended" },
];
const CHANNEL: Record<string, string> = { STABLE: "Stable", EARLY_ACCESS: "Early access" };

/**
 * /platform (PLT-15, DSH-09): how many businesses use Marunthagam, how big they are and how far through set-up. Staff with
 * platform.customer.manage also give a business a plan (PLT-14) and suspend or resume it; plan, revenue, usage and health figures (DSH-09) sit above the list, and a business that allowed it can be looked at in a read-only support session (PLT-15). Licence keys and billing
 * arrive with LIC-02, LIC-08 and ADM-10. Marunthagam staff only: the API checks the permission on every call.
 */
export function PlatformDashboardScreen() {
  const staff = usePlatformStaff();
  const allowed = staff?.permissions?.includes("platform.customer.view") ?? false;
  const canManage = staff?.permissions?.includes("platform.customer.manage") ?? false;
  const [managing, setManaging] = useState<PlatformBusiness | null>(null);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [q, status]);
  const dashboard = usePlatformDashboard(allowed);
  const businesses = useBusinesses(q, status, page, allowed);
  const header = <PageHeader eyebrow="Platform" title="Platform dashboard" description="The businesses using Marunthagam, how big they are and how far set-up has got." className="mb-0" />;

  if (!allowed) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the businesses.</Callout>
      </div>
    );
  }

  const d = dashboard.data;
  const tiles: [string, number | undefined][] = [
    ["Businesses", d?.businesses],
    ["Active", d?.active],
    ["Suspended", d?.suspended],
    ["New in 30 days", d?.joinedLast30Days],
    ["Set-up complete", d?.setupComplete],
    ["Active users", d?.users],
    ["Branches", d?.branches],
  ];
  const list = businesses.data?.items ?? [];
  const total = businesses.data?.total ?? 0;

  return (
    <div className="flex flex-col gap-4" data-testid="platform-dashboard">
      {header}
      {dashboard.isError ? (
        <Callout tone="critical">{problemMessage(dashboard.error, "Couldn't load the totals.")}</Callout>
      ) : (
        <dl className="grid grid-cols-2 gap-px overflow-hidden rounded-card bg-line shadow-[inset_0_0_0_1px_var(--line)] sm:grid-cols-4 lg:grid-cols-7" data-testid="platform-tiles">
          {tiles.map(([label, value]) => (
            <div key={label} className="flex flex-col gap-1 bg-surface px-4 py-3">
              <dt className="text-[12.5px] text-ink-3">{label}</dt>
              <dd className="font-mono text-[20px] tabular-nums text-ink">{value === undefined ? "–" : formatCount(value)}</dd>
            </div>
          ))}
        </dl>
      )}
      <AnalyticsPanel enabled={allowed} />
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search by business name or code" label="Search businesses" className="sm:w-[340px]" data-testid="business-search" />
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={STATUS} />
      </div>
      <FormSheet open={managing !== null} title={managing?.name ?? "Business"} onClose={() => setManaging(null)}>
        {managing !== null && <BusinessManage business={managing} />}
      </FormSheet>
      {businesses.isError ? (
        <Callout tone="critical">{problemMessage(businesses.error, "Couldn't load the businesses.")}</Callout>
      ) : businesses.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title={q || status ? "No business matches." : "No businesses yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="business-list">
          {list.map((b) => (
            <BusinessRow key={b.id} business={b} onManage={canManage ? () => setManaging(b) : undefined} />
          ))}
        </ul>
      )}
      <Pagination page={page} size={BUSINESS_PAGE_SIZE} totalItems={total} totalPages={Math.ceil(total / BUSINESS_PAGE_SIZE)} onPageChange={setPage} busy={businesses.isFetching} noun="businesses" />
    </div>
  );
}

function BusinessRow({ business: b, onManage }: { business: PlatformBusiness; onManage?: () => void }) {
  const total = b.stepsTotal ?? 0;
  const done = b.stepsDone ?? 0;
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="business-row">
      <span className="min-w-0 flex-1 basis-56">
        <span className="flex flex-wrap items-center gap-2">
          <span className="break-words text-[13.5px] font-medium text-ink">{b.name}</span>
          {b.status === "SUSPENDED" && <Badge tint="amber">Suspended</Badge>}
          {b.channel === "EARLY_ACCESS" && <Badge tint="slate">{CHANNEL[b.channel]}</Badge>}
        </span>
        <span className="block font-mono text-[12px] text-ink-3">{b.code}</span>
      </span>
      <span className="text-[12.5px] tabular-nums text-ink-3">{`${b.users ?? 0} users · ${b.branches ?? 0} branches`}</span>
      <span className="text-[12.5px] tabular-nums text-ink-3">{done >= total && total > 0 ? "Set-up complete" : `Set-up ${done} of ${total}`}</span>
      <span className="text-[12.5px] text-ink-3">{`Joined ${formatDate(b.createdAt ?? "")}`}</span>
      {onManage && (
        <Button variant="outline" size="sm" onClick={onManage} aria-label={`Manage ${b.name}`} data-testid="business-manage-open">
          Manage
        </Button>
      )}
    </li>
  );
}
