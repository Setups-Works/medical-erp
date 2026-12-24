"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select } from "@marunthagam/ui";
import { CLAIM_DEFAULT_CREDIT_NOTE_NO_MAX, CLAIM_DEFAULT_REASON_MAX } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { CLAIM_PAGE_SIZE, useClaimOptions, useClaims } from "../claimQueries";
import { CLAIM_NOT_BUILT, NEW_CLAIM_HREF, claimErrorMessage, claimStatus } from "../claimUtils";
import { ClaimActionDialog, type ClaimDialogState } from "./ClaimActionDialog";
import { ClaimDrawer } from "./ClaimDrawer";
import { ClaimsList } from "./ClaimsList";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const ALL = "ALL";
const FALLBACK_STATUSES = ["OPEN", "SUBMITTED", "SETTLED", "REJECTED", "CANCELLED"];

/**
 * Supplier return claims (/purchase/claims, RET-04; the Hub rows "Supplier claims" and "Expiry claims" are this one page): expiry and breakage claims raised on suppliers, newest first, tracked until
 * the credit note arrives. Filter by status, what it is for, text (claim number, credit note number or supplier name,
 * 2+ letters) and date, with server paging. A row opens a drawer; people with returns.claim.manage can raise a claim
 * (its own page), mark it as sent, record the credit note, mark it refused or cancel it. Needs returns.claim.view; the
 * API checks every call. A claim is a record: no stock moves and no voucher is posted.
 */
export function SupplierClaimsScreen({ switcher }: { switcher?: ReactNode }) {
  const router = useRouter();
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const canView = permissions.has("returns.claim.view");
  const canManage = permissions.has("returns.claim.manage");
  const [status, setStatus] = useState(ALL);
  const [claimType, setClaimType] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, claimType: claimType === ALL ? undefined : claimType, q, from: from || undefined, to: to || undefined };
  const claims = useClaims(filter, page, canView || permissions.isPending);
  const options = useClaimOptions(canManage);
  const [openId, setOpenId] = useState<string | null>(null);
  const [dialog, setDialog] = useState<ClaimDialogState>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (claims.isError && isApiError(claims.error) && claims.error.status === 403);

  useEffect(() => setPage(0), [q, status, claimType, from, to]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: claimStatus(s).label }))];
  const typeOptions = [{ value: ALL, label: "Any type" }, ...(options.data?.types ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))];
  const rows = claims.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || claimType !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  const header = {
    eyebrow,
    title: "Supplier return claims",
    
    actions: canManage ? (
      <Button onClick={() => router.push(NEW_CLAIM_HREF)} data-testid="clm-new">
        New claim
      </Button>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header} actions={undefined}>
        <div data-testid="clm-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see supplier claims. Ask the business owner if you need it.</Callout>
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
            <SearchInput value={search} onChange={setSearch} placeholder="Search claim, credit note or supplier" label="Search supplier claims" data-testid="clm-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={CLAIM_PAGE_SIZE} totalItems={claims.data?.totalItems ?? 0} totalPages={claims.data?.totalPages ?? 0} onPageChange={setPage} busy={claims.isFetching} noun="claims" />}
      >
        <FilterBar canClear={Boolean(from || to || claimType !== ALL)} onClear={() => { setFrom(""); setTo(""); setClaimType(ALL); }} data-testid="clm-filters">
          {canManage && (
            <Field label="Claim for" optional>
              <Select value={claimType} onValueChange={setClaimType} options={typeOptions} />
            </Field>
          )}
          <Field label="Raised from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Raised to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {claims.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void claims.refetch()} data-testid="clm-retry">
                Try again
              </Button>
            }
          >
            {claimErrorMessage(claims.error, "Couldn't load the supplier claims.")}
          </Callout>
        ) : (
          <ClaimsList rows={rows} loading={claims.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
        )}
        <p className="text-[12.5px] text-ink-3" data-testid="clm-not-built">
          {CLAIM_NOT_BUILT} Editing a saved claim is not built; cancel it and raise it again.
        </p>
      </ListPage>

      <ClaimDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} onDialog={(mode, claim) => setDialog({ mode, claim })} onSent={(docNo) => toast.success(`Claim ${docNo} marked as sent.`)} />
      <ClaimActionDialog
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
