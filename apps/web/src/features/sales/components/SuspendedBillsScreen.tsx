"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@meno/api-client";
import { Button, Callout, Checkbox, ListPage, Pagination, SearchInput, Segmented } from "@meno/ui";
import { HELD_DEFAULT_MAX_LINES, HELD_DEFAULT_MAX_OPEN } from "@meno/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { useHeldBills } from "../heldQueries";
import { HELD_NOT_BUILT, HELD_PAGE_SIZE, STATUS_OPTIONS, heldErrorMessage, type HeldStatusChoice } from "../heldUtils";
import { DiscardHeldBillDialog, type HeldBillRef } from "./DiscardHeldBillDialog";
import { HeldBillDrawer } from "./HeldBillDrawer";
import { HeldBillsList } from "./HeldBillsList";

/**
 * Suspended bills (/sales/pos/held, POS-09): the bills the counter set aside, newest first. Filter by status (open by
 * default), text (bill name, customer or medicine, 2+ letters) and "only mine", with server paging. A row opens a
 * drawer with the lines; people with sales.held.manage can discard a bill. A bill is held and resumed at the counter,
 * which is not built yet, so nothing here holds or resumes one. Needs sales.held.view; the API checks every call.
 */
export function SuspendedBillsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("sales.held.view");
  const canManage = permissions.has("sales.held.manage");
  const [status, setStatus] = useState<HeldStatusChoice>("HELD");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [mine, setMine] = useState(false);
  const [page, setPage] = useState(0);
  const bills = useHeldBills({ status, q, mine }, page, canView || permissions.isPending);
  const [openId, setOpenId] = useState<string | null>(null);
  const [discarding, setDiscarding] = useState<HeldBillRef | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (bills.isError && isApiError(bills.error) && bills.error.status === 403);

  useEffect(() => setPage(0), [q, status, mine]);

  const rows = bills.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || mine || status === "DISCARDED");
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const open = bills.data?.summary?.openCount;
  const discarded = bills.data?.summary?.discardedCount;
  const maxLines = bills.data?.limits?.maxLines ?? HELD_DEFAULT_MAX_LINES;
  const maxOpen = bills.data?.limits?.maxOpenPerBranch ?? HELD_DEFAULT_MAX_OPEN;

  const header = {
    eyebrow: "Sales",
    title: "Suspended bills",
    description: "Bills set aside at the counter while a customer fetches something, so the next customer can be served.",
  };

  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="hld-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see suspended bills. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search bill, customer or medicine" label="Search suspended bills" data-testid="hld-search" />
            <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as HeldStatusChoice)} options={STATUS_OPTIONS} />
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Checkbox checked={mine} onChange={(e) => setMine(e.target.checked)} data-testid="hld-mine" />
              Only mine
            </label>
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={HELD_PAGE_SIZE} totalItems={bills.data?.totalItems ?? 0} totalPages={bills.data?.totalPages ?? 0} onPageChange={setPage} busy={bills.isFetching} noun="bills" />}
      >
        <dl className="grid grid-cols-2 gap-3 sm:max-w-md" data-testid="hld-summary">
          <Stat label="Open bills" value={open} testId="hld-open-count" />
          <Stat label="Discarded" value={discarded} testId="hld-discarded-count" />
        </dl>
        {bills.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void bills.refetch()} data-testid="hld-retry">
                Try again
              </Button>
            }
          >
            {heldErrorMessage(bills.error, "Couldn't load the suspended bills.")}
          </Callout>
        ) : (
          <HeldBillsList rows={rows} loading={bills.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
        )}
        <p className="text-[12.5px] text-ink-3" data-testid="hld-note">
          {HELD_NOT_BUILT} A bill is held and resumed at the counter, which is not built yet. A branch can hold up to {maxOpen} open bills, with up to {maxLines} medicines each.
        </p>
      </ListPage>

      <HeldBillDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} onDiscard={(bill) => setDiscarding(bill)} />
      <DiscardHeldBillDialog
        bill={discarding}
        onClose={() => setDiscarding(null)}
        onDone={(message) => {
          setDiscarding(null);
          setOpenId(null);
          toast.success(message);
        }}
      />
    </>
  );
}

function Stat({ label, value, testId }: { label: string; value: number | undefined; testId: string }) {
  return (
    <div className="rounded-card px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
      <dt className="text-[12.5px] text-ink-3">{label}</dt>
      <dd className="font-mono text-[20px] font-medium text-ink tabular-nums" data-testid={testId}>
        {value ?? "—"}
      </dd>
    </div>
  );
}
