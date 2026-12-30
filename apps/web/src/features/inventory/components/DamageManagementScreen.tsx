"use client";

import Link from "next/link";
import { useState } from "react";
import type { DamagedLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { BREAKAGE_CLAIM_TYPE, claimFromBatchHref } from "@/features/returns/claimUtils";
import { NEW_RETURN_HREF, SUPPLIER_CLAIMS_HREF } from "@/features/returns/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DamagedMoveDialog } from "./DamagedMoveDialog";
import { DAMAGED_PAGE_SIZE, useDamagedStock, useStockBranches, type DamagedView } from "../queries";
import { ANY, DAMAGED_PERMISSION, DAMAGED_VIEW_OPTIONS, NEW_ADJUSTMENT_HREF, batchHref, claimCoverage, countText, formatQty, isSearchTooShort, plainQty } from "../utils";

const DAMAGE_RETURN_HREF = `${NEW_RETURN_HREF}?type=damage`;

/**
 * Damage management (/inventory/damaged, MKT-04): goods that can't be sold but are still in the shop, apart from saleable stock. They come
 * from an approved adjustment with the damage reason and from customer returns marked not saleable. Each row is a batch with what is there
 * and how much of it a breakage claim already covers; "Raise claim" (returns.claim.manage) opens a claim with that batch filled in, and
 * "Move" (inventory.adjustment.approve) puts goods back on the shelf or records that they were thrown away. Links: "Return to supplier"
 * opens the damage return, which takes the goods from here. Needs inventory.adjustment.view. Keyboard: "/" focuses search, Esc clears it.
 */
export function DamageManagementScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [branchId, setBranchId] = useState<string>(ANY);
  const [view, setView] = useState<DamagedView>("ALL");
  const [page, setPage] = useState(0);
  const branches = useStockBranches();
  const damaged = useDamagedStock({ q, branchId: branchId === ANY ? undefined : branchId, view }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(DAMAGED_PERMISSION);

  const canReturn = permissions.has("returns.purchase.manage");
  const canClaims = permissions.has("returns.claim.view");
  const canRaise = permissions.has("returns.claim.manage");
  const canMove = permissions.has("inventory.adjustment.approve");
  const [moving, setMoving] = useState<DamagedLine | null>(null);
  const canWriteOff = permissions.has("inventory.adjustment.create");
  const linkClass = "inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10";
  const header = {
    eyebrow: "Inventory",
    title: "Damage management",
    description: "Goods you can't sell but still have. They are kept apart from your saleable stock.",
    actions:
      canReturn || canClaims || canWriteOff ? (
        <span className="flex flex-wrap gap-2">
          {canReturn && (
            <Link href={DAMAGE_RETURN_HREF} className={linkClass} data-testid="damaged-return">
              Return to supplier
            </Link>
          )}
          {canClaims && (
            <Link href={SUPPLIER_CLAIMS_HREF} className={linkClass} data-testid="damaged-claims">
              Supplier claims
            </Link>
          )}
          {canWriteOff && (
            <Link href={NEW_ADJUSTMENT_HREF} className={linkClass} data-testid="damaged-writeoff">
              Write off damaged stock
            </Link>
          )}
        </span>
      ) : undefined,
  };

  if (denied) {
    return (
      <ReportPage {...header} actions={undefined}>
        <Callout tone="warning">You don&rsquo;t have permission to see damaged stock. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  // Every filter change starts again from the first page.
  const reset = (set: (v: string) => void) => (v: string) => {
    set(v);
    setPage(0);
  };
  const data = damaged.data;
  const totals = data?.totals;
  const branchOptions = [{ value: ANY, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filtered = Boolean(q) || branchId !== ANY || view !== "ALL";
  const figures = totals
    ? [
        { label: "Damaged batches", value: countText(data?.totalItems) },
        { label: "Quantity", value: formatQty(totals.damagedQty) || "0" },
        { label: "Left to claim", value: formatQty(totals.unclaimedQty) || "0" },
        { label: "Value", value: totals.value && /[1-9]/.test(totals.value) ? formatMoney(totals.value) : <span className="text-[15px] text-ink-3">No cost recorded</span>, hint: "At landed cost (rule to be confirmed)" },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="damaged-filters">
      <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch no" label="Search damaged stock" data-testid="damaged-search" />
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
        <div className="sm:w-[270px]">
          <Field label="Branch">
            <Select value={branchId} onValueChange={reset(setBranchId)} options={branchOptions} disabled={branches.isPending || branches.isError} />
          </Field>
        </div>
        <Segmented aria-label="Show" value={view} onValueChange={(v) => reset((x) => setView(x as DamagedView))(v)} options={DAMAGED_VIEW_OPTIONS} />
      </div>
    </div>
  );

  const body = damaged.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void damaged.refetch()} data-testid="damaged-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(damaged.error, "Couldn't load the damaged stock.")}
    </Callout>
  ) : (
    <DataList
      items={data?.items ?? []}
      getKey={(l) => l.batchId ?? ""}
      columns={columns(canRaise, canMove && data?.movable ? setMoving : undefined)}
      stacked={(l) => stacked(l, canRaise, canMove && data?.movable ? setMoving : undefined)}
      loading={damaged.isPending}
      emptyTitle={filtered ? "No batches match." : "No damaged stock. Approved damage write-offs and customer returns you can't sell appear here."}
      data-testid="damaged-list"
    />
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={DAMAGED_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={damaged.isFetching} noun="batches" />
          <p className="text-[12.5px] text-ink-3" data-testid="damaged-note">
            A claim covers a batch once it names the same medicine, batch number and expiry date. Record how it was destroyed under <Link href="/compliance/destruction/" className="underline underline-offset-2 hover:text-ink">Stock destruction</Link>.
          </p>
        </div>
      }
    >
      <div data-testid="damaged-stock">{body}</div>
      {moving && <DamagedMoveDialog line={moving} onClose={() => setMoving(null)} />}
    </ReportPage>
  );
}

function MedicineCell({ line }: { line: DamagedLine }) {
  return (
    <>
      <Link href={line.batchId ? batchHref(line.batchId) : "#"} className="block truncate text-[13.5px] font-medium text-ink underline-offset-2 hover:underline">
        {line.itemName}
      </Link>
      <span className="block truncate text-[12px] text-ink-3">
        <span className="font-mono">{line.itemCode}</span>
        {line.branchName ? ` · ${line.branchName}` : ""}
      </span>
    </>
  );
}

/** Starts a breakage claim for what is left of this batch; only when something is left. */
function raiseClaimHref(line: DamagedLine): string | undefined {
  if (!line.itemId || !line.itemName || !line.batchNo || !line.expiryDate || !/[1-9]/.test(line.unclaimedQty ?? "")) return undefined;
  return claimFromBatchHref({ claimType: BREAKAGE_CLAIM_TYPE, branchId: line.branchId ?? "", itemId: line.itemId, itemName: line.itemName, batchNo: line.batchNo, expiryDate: line.expiryDate, qty: plainQty(line.unclaimedQty), rate: plainQty(line.unitCost) });
}

type Mover = ((line: DamagedLine) => void) | undefined;

function CoverageCell({ line, canRaise, onMove }: { line: DamagedLine; canRaise: boolean; onMove: Mover }) {
  const c = claimCoverage(line);
  const href = canRaise ? raiseClaimHref(line) : undefined;
  return (
    <span className="flex flex-col items-start gap-1">
      <Badge tint={c.tint}>{c.label}</Badge>
      <span className="text-[12px] text-ink-3">{formatQty(line.claimedQty) || "0"} claimed</span>
      {href && (
        <Link href={href} className="text-[12.5px] font-medium text-ink underline underline-offset-2" data-testid="damaged-raise-claim">
          Raise claim
        </Link>
      )}
      {onMove && (
        <Button variant="link" size="sm" className="h-auto p-0 text-[12.5px] pointer-coarse:h-10" onClick={() => onMove(line)} data-testid="damaged-move-open">
          Move
        </Button>
      )}
    </span>
  );
}

const valueText = (line: DamagedLine) => (line.value?.trim() ? formatMoney(line.value) : "No cost recorded");

const columns = (canRaise: boolean, onMove: Mover): DataColumn<DamagedLine>[] => [
  { id: "item", header: "Medicine", track: "minmax(0,2fr)", cell: (l) => <MedicineCell line={l} /> },
  { id: "batch", header: "Batch", track: "110px", className: "font-mono text-[13px]", cell: (l) => l.batchNo },
  { id: "written", header: "Last added", track: "130px", className: "tabular-nums text-ink-2", cell: (l) => (l.lastDamagedAt ? formatDate(l.lastDamagedAt) : "") },
  { id: "qty", header: "Damaged", track: "90px", className: "text-right tabular-nums", cell: (l) => formatQty(l.damagedQty) },
  { id: "claim", header: "Claim", track: "minmax(0,1.3fr)", cell: (l) => <CoverageCell line={l} canRaise={canRaise} onMove={onMove} /> },
  { id: "value", header: "Value", track: "130px", className: "text-right tabular-nums", cell: (l) => <span className={l.value ? undefined : "text-ink-3"}>{valueText(l)}</span> },
];

function stacked(l: DamagedLine, canRaise: boolean, onMove: Mover) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1">
          <MedicineCell line={l} />
        </span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatQty(l.damagedQty)} damaged</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span>
          Batch <span className="font-mono">{l.batchNo}</span>
        </span>
        <span className="tabular-nums">{valueText(l)}</span>
        {l.lastDamagedAt && <span className="tabular-nums">{formatDate(l.lastDamagedAt)}</span>}
      </span>
      <CoverageCell line={l} canRaise={canRaise} onMove={onMove} />
    </>
  );
}
