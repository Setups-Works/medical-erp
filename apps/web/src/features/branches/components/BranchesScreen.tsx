"use client";

import { useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import type { BranchSettingsView } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, EmptyState, Field, PageHeader, Pagination, Select, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BRANCH_PAGE_SIZE, useBranchOptions, useBranches, useSetBranchStatus } from "../queries";
import { BranchForm } from "./BranchForm";
import { BranchLicencesForm } from "./BranchLicencesForm";
import { StorePageForm } from "./StorePageForm";

const ANY = "ANY";

/**
 * Branch settings (/admin/branches, PLT-03): every shop and warehouse with its firm, address, contact details and its
 * own licences. Add and edit in a side form; filter by firm. Needs tenancy.branch.view to look and tenancy.branch.manage
 * to change (a branch manager may look); the API checks every call. A branch with no stock and nothing open can be switched off and on again.
 */
export function BranchesScreen() {
  const permissions = usePermissions();
  const router = useRouter();
  const canView = permissions.has("tenancy.branch.view");
  const canManage = permissions.has("tenancy.branch.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [firm, setFirm] = useState(ANY);
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  // "Create branch" in the sidebar menu arrives as ?new=1.
  const wantsNew = useSearchParams().get("new") === "1";
  useEffect(() => {
    if (wantsNew && canManage) setAdding(true);
  }, [wantsNew, canManage]);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [licencesId, setLicencesId] = useState<string | null>(null);
  const [storeId, setStoreId] = useState<string | null>(null);
  const options = useBranchOptions(canView);
  const branches = useBranches(firm === ANY ? undefined : firm, page, canView);
  const list = branches.data?.items ?? [];
  const editing = list.find((b) => b.id === editingId);
  const licencing = list.find((b) => b.id === licencesId);
  const storing = list.find((b) => b.id === storeId);
  const firms = options.data?.firms ?? [];

  useEffect(() => setPage(0), [firm]);

  // Drops ?new=1 so the menu can open the form again.
  const [switching, setSwitching] = useState<BranchSettingsView | null>(null);
  const status = useSetBranchStatus();
  const off = switching?.active !== false;
  const closeNew = () => {
    setAdding(false);
    if (wantsNew) router.replace("/admin/branches/");
  };

  const header = (
    <PageHeader
      eyebrow="Administration"
      title="Branches"
      description="Shops and warehouses: address, contact details and their own licences."
      className="mb-0"
      actions={canManage && <Button onClick={() => setAdding(true)} disabled={!options.data} data-testid="add-branch">Add branch</Button>}
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to branch settings. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      {firms.length > 1 && (
        <div className="sm:max-w-[320px]">
          <Field label="Firm">
            <Select value={firm} onValueChange={setFirm} options={[{ value: ANY, label: "All firms" }, ...firms.map((f) => ({ value: f.id ?? "", label: f.name ?? "" }))]} />
          </Field>
        </div>
      )}

      <FormSheet open={adding && !!options.data} title="Add branch" onClose={closeNew}>
        {options.data && <BranchForm options={options.data} defaultCompanyId={firm === ANY ? undefined : firm} onDone={closeNew} />}
      </FormSheet>
      <FormSheet open={editing !== undefined && !!options.data} title="Edit branch" onClose={() => setEditingId(null)}>
        {options.data && editing && <BranchForm branch={editing} options={options.data} onDone={() => setEditingId(null)} />}
      </FormSheet>
      <FormSheet open={licencing !== undefined && !!options.data} title="Branch licences" onClose={() => setLicencesId(null)}>
        {options.data && licencing && <BranchLicencesForm branch={licencing} options={options.data} onDone={() => setLicencesId(null)} />}
      </FormSheet>
      <FormSheet open={storing !== undefined} title="Store page" onClose={() => setStoreId(null)}>
        {storing && <StorePageForm branch={storing} onDone={() => setStoreId(null)} />}
      </FormSheet>

      <ConfirmDialog
        open={switching !== null}
        onOpenChange={(o) => !o && setSwitching(null)}
        title={`Switch ${off ? "off" : "on"} ${switching?.name ?? "this branch"}?`}
        description={
          status.isError
            ? problemMessage(status.error, "Couldn't change the branch.")
            : off
              ? "The branch takes no new bills, purchases or stock. Its history and reports stay, and you can switch it on again. It must have no stock and nothing open."
              : "The branch can bill, buy and hold stock again."
        }
        confirmLabel={off ? "Switch off" : "Switch on"}
        tone={off ? "destructive" : "default"}
        pending={status.isPending}
        onConfirm={() => status.mutate({ id: switching?.id ?? "", active: !off, version: switching?.version ?? 0 }, { onSuccess: () => setSwitching(null) })}
      />

      {branches.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([branches.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(branches.error ?? options.error, "Couldn't load the branches.")}
        </Callout>
      ) : branches.isPending || options.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title={firm !== ANY ? "This firm has no branches." : "No branches yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="branch-list">
          {list.map((b) => (
            <li key={b.id} className="px-4 py-3" data-testid="branch-row">
              <BranchRow branch={b} canManage={canManage} onEdit={() => setEditingId(b.id ?? null)} onLicences={() => setLicencesId(b.id ?? null)} onStorePage={() => setStoreId(b.id ?? null)} onSwitch={() => { status.reset(); setSwitching(b); }} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={BRANCH_PAGE_SIZE} totalItems={branches.data?.totalItems ?? 0} totalPages={branches.data?.totalPages ?? 0} onPageChange={setPage} busy={branches.isFetching} noun="branches" />
    </div>
  );
}

function BranchRow({ branch, canManage, onEdit, onLicences, onStorePage, onSwitch }: { branch: BranchSettingsView; canManage: boolean; onEdit: () => void; onLicences: () => void; onStorePage: () => void; onSwitch: () => void }) {
  const licences = branch.licences ?? [];
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-2">
      <span className="flex min-w-0 flex-1 basis-64 flex-col gap-0.5">
        <span className="flex flex-wrap items-center gap-2 text-[13.5px] font-medium text-ink">
          {branch.name} <span className="font-mono text-[12px] font-normal text-ink-3">{branch.code}</span>
          {branch.headOffice && <Badge tint="blue">Head office</Badge>}
          {branch.active === false && <Badge tint="slate">Switched off</Badge>}
        </span>
        <span className="text-[12.5px] text-ink-3">
          {branch.firmName} · {branch.city}, {branch.stateName}
        </span>
        <span className="text-[12.5px] text-ink-3">
          {licences.length === 0 ? "No branch licences" : licences.map((l) => `${l.kindLabel} ${l.number}`).join(" · ")}
          {branch.phone && <> · {branch.phone}</>}
        </span>
      </span>
      {canManage && (
        <span className="ml-auto flex flex-wrap items-center gap-1">
          <Button variant="ghost" size="sm" onClick={onStorePage} aria-label={`Store page of ${branch.name}`}>
            Store page
          </Button>
          <Button variant="ghost" size="sm" onClick={onLicences} aria-label={`Licences of ${branch.name}`}>
            Licences
          </Button>
          {!branch.headOffice && branch.active !== undefined && (
            <Button variant="ghost" size="sm" onClick={onSwitch} aria-label={`Switch ${branch.active ? "off" : "on"} ${branch.name}`}>
              {branch.active ? "Switch off" : "Switch on"}
            </Button>
          )}
          <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${branch.name}`}>
            Edit
          </Button>
        </span>
      )}
    </div>
  );
}
