"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { isApiError } from "@meno/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select } from "@meno/ui";
import { CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX, CLAIM_DEFAULT_REASON_MAX } from "@meno/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { CUSTOMER_CLAIM_PAGE_SIZE, useCustomerClaimOptions, useCustomerClaims } from "../customerClaimQueries";
import { CUSTOMER_CLAIM_NOT_BUILT, NEW_CUSTOMER_CLAIM_HREF, customerClaimErrorMessage, customerClaimStatus } from "../customerClaimUtils";
import { CustomerClaimActionDialog, type CustomerClaimDialogState } from "./CustomerClaimActionDialog";
import { CustomerClaimDrawer } from "./CustomerClaimDrawer";
import { CustomerClaimsList } from "./CustomerClaimsList";

const ALL = "ALL";
const FALLBACK_STATUSES = ["OPEN", "RESOLVED", "REJECTED", "CANCELLED"];

/**
 * Customer claims (WHS-13, /wholesale/claims; also the "Retailers" view of Return claims tracking on /purchase/claims):
 * short supply, damaged goods and rate-difference claims customers and retailers make, newest first, tracked until they
 * are resolved by a credit note. Filter by status, what it is for, text (claim number, credit note, bill or customer
 * name, 2+ letters) and date, with server paging. A row opens a drawer; people with returns.customerclaim.manage can
 * record a claim (its own page), resolve it with the credit note, refuse or cancel it. Needs returns.customerclaim.view;
 * the API checks every call. A claim is a record: no stock moves and no credit note is posted.
 */
export function CustomerClaimsScreen({ switcher }: { switcher?: ReactNode }) {
  const router = useRouter();
  const permissions = usePermissions();
  const canView = permissions.has("returns.customerclaim.view");
  const canManage = permissions.has("returns.customerclaim.manage");
  const [status, setStatus] = useState(ALL);
  const [claimType, setClaimType] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, claimType: claimType === ALL ? undefined : claimType, q, from: from || undefined, to: to || undefined };
  const claims = useCustomerClaims(filter, page, canView || permissions.isPending);
  const options = useCustomerClaimOptions(canManage);
  const [openId, setOpenId] = useState<string | null>(null);
  const [dialog, setDialog] = useState<CustomerClaimDialogState>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (claims.isError && isApiError(claims.error) && claims.error.status === 403);

  useEffect(() => setPage(0), [q, status, claimType, from, to]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: customerClaimStatus(s).label }))];
  const typeOptions = [{ value: ALL, label: "Any type" }, ...(options.data?.types ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))];
  const rows = claims.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || claimType !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  const header = {
    eyebrow: "Wholesale",
    title: "Customer claims",
    description: "Claims from customers and retailers for short supply, damaged goods or a rate difference, tracked until a credit note resolves them.",
    actions: canManage ? (
      <Button onClick={() => router.push(NEW_CUSTOMER_CLAIM_HREF)} data-testid="ccl-new">
        New claim
      </Button>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header} actions={undefined}>
        <div data-testid="ccl-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see customer claims. Ask the business owner if you need it.</Callout>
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
            {switcher}
            <SearchInput value={search} onChange={setSearch} placeholder="Search claim, bill, credit note or customer" label="Search customer claims" data-testid="ccl-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={CUSTOMER_CLAIM_PAGE_SIZE} totalItems={claims.data?.totalItems ?? 0} totalPages={claims.data?.totalPages ?? 0} onPageChange={setPage} busy={claims.isFetching} noun="claims" />}
      >
        <FilterBar canClear={Boolean(from || to || claimType !== ALL)} onClear={() => { setFrom(""); setTo(""); setClaimType(ALL); }} data-testid="ccl-filters">
          {canManage && (
            <Field label="Claim for" optional>
              <Select value={claimType} onValueChange={setClaimType} options={typeOptions} />
            </Field>
          )}
          <Field label="Recorded from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Recorded to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {claims.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void claims.refetch()} data-testid="ccl-retry">
                Try again
              </Button>
            }
          >
            {customerClaimErrorMessage(claims.error, "Couldn't load the customer claims.")}
          </Callout>
        ) : (
          <CustomerClaimsList rows={rows} loading={claims.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
        )}
        <p className="text-[12.5px] text-ink-3" data-testid="ccl-not-built">
          {CUSTOMER_CLAIM_NOT_BUILT} Editing a saved claim is not built; cancel it and record it again.
        </p>
      </ListPage>

      <CustomerClaimDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} onDialog={(mode, claim) => setDialog({ mode, claim })} />
      <CustomerClaimActionDialog
        state={dialog}
        limits={{ reasonMax: options.data?.reasonMaxLength ?? CLAIM_DEFAULT_REASON_MAX, creditNoteNoMax: options.data?.creditNoteNoMaxLength ?? CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX }}
        onClose={() => setDialog(null)}
        onDone={(message) => {
          setDialog(null);
          toast.success(message);
        }}
      />
    </>
  );
}
