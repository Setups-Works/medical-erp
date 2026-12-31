"use client";

import { useState } from "react";
import type { GiftVoucher } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, SearchInput, Segmented, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { VOUCHER_PAGE_SIZE, useVouchers } from "../queries";
import { ALL, STATE_OPTIONS, voucherBadge } from "../utils";

/** The vouchers sold at the person's branches, with what is still owed to customers. The list never shows a whole code. */
export function VoucherList({ enabled, onOpen }: { enabled: boolean; onOpen: (id: string) => void }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [state, setState] = useState(ALL);
  const [page, setPage] = useState(0);
  const vouchers = useVouchers({ q, state }, page, enabled);
  const data = vouchers.data;
  return (
    <div className="flex flex-col gap-4">
      <dl className="flex flex-wrap gap-x-10 gap-y-3 text-[13px]" data-testid="voucher-totals">
        <div>
          <dt className="text-ink-3">Customers can still spend</dt>
          <dd className="text-[20px] font-medium tabular-nums text-ink">{data ? formatMoney(data.outstanding) : "—"}</dd>
        </div>
        <div>
          <dt className="text-ink-3">Left on expired vouchers</dt>
          <dd className="text-[20px] font-medium tabular-nums text-ink">{data ? formatMoney(data.expiredBalance) : "—"}</dd>
        </div>
      </dl>
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
        <SearchInput
          value={search}
          onChange={(v) => {
            setSearch(v);
            setPage(0);
          }}
          placeholder="Search name or code"
          label="Search vouchers"
          data-testid="voucher-search"
        />
        <Segmented
          aria-label="State"
          value={state}
          onValueChange={(v) => {
            setState(v);
            setPage(0);
          }}
          options={STATE_OPTIONS}
        />
      </div>
      {vouchers.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void vouchers.refetch()}>Try again</Button>}>
          {problemMessage(vouchers.error, "Couldn't load the vouchers.")}
        </Callout>
      ) : (
        <DataList
          items={data?.items ?? []}
          getKey={(v) => v.id ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          onSelect={(v) => v.id && onOpen(v.id)}
          loading={vouchers.isPending}
          emptyTitle={q || state !== ALL ? "No voucher matches. Try another search or state." : "No vouchers yet. Sell one and the customer can pay with its code."}
        />
      )}
      <Pagination page={page} size={VOUCHER_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={vouchers.isFetching} noun="vouchers" />
    </div>
  );
}

const who = (v: GiftVoucher) => v.recipient ?? v.partyName ?? "No name";

function StateBadge({ voucher }: { voucher: GiftVoucher }) {
  const badge = voucherBadge(voucher.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

const COLUMNS: DataColumn<GiftVoucher>[] = [
  {
    id: "voucher",
    header: "Voucher",
    track: "minmax(0,1.6fr)",
    cell: (v) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{who(v)}</span>
        <span className="block truncate font-mono text-[12px] text-ink-3">…{v.last4}</span>
      </>
    ),
  },
  { id: "left", header: "Left", track: "minmax(0,1.2fr)", cell: (v) => <span className="tabular-nums text-ink">{formatMoney(v.balance)} <span className="text-ink-3">of {formatMoney(v.value)}</span></span> },
  { id: "sold", header: "Sold", track: "minmax(0,1.2fr)", cell: (v) => (
    <>
      <span className="block truncate tabular-nums text-ink-2">{formatDate(v.soldOn ?? "")}</span>
      <span className="block truncate text-[12px] text-ink-3">{v.branchName}</span>
    </>
  ) },
  { id: "until", header: "Last day", track: "minmax(0,1fr)", cell: (v) => <span className="tabular-nums text-ink-2">{formatDate(v.expiresOn ?? "")}</span> },
  { id: "state", header: "State", track: "96px", cell: (v) => <StateBadge voucher={v} /> },
];

function stacked(v: GiftVoucher) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{who(v)}</span>
        <StateBadge voucher={v} />
      </span>
      <span className="text-[12.5px] tabular-nums text-ink-2">{formatMoney(v.balance)} left of {formatMoney(v.value)}</span>
      <span className="flex flex-wrap gap-x-3 gap-y-1 text-[12px] tabular-nums text-ink-3">
        <span className="font-mono">…{v.last4}</span>
        <span>Until {formatDate(v.expiresOn ?? "")}</span>
        <span>{v.branchName}</span>
      </span>
    </>
  );
}
