"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { AccountantAccess } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Pagination, ReportPage, formatDate, type DataColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ACCOUNTANT_PAGE_SIZE, useAccountantList, useAccountantOptions, useResendAccountant, useRevokeAccountant } from "../queries";
import { STATUS_LABEL, STATUS_TINT } from "../utils";
import { ExtendSheet } from "./ExtendSheet";
import { InviteSheet } from "./InviteSheet";
import { ViewsSheet } from "./ViewsSheet";

/**
 * Accountant (CA) access (/admin/accountant-access, PLT-27): invite an outside accountant by email to see the books, GST and reports read-only until a chosen last day, see every call they made, change the last
 * day, resend the invitation or end the access at once. Needs identity.accountant.view; inviting and changing need identity.accountant.manage.
 */
export function AccountantAccessScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("identity.accountant.view");
  const options = useAccountantOptions(canView);
  const [page, setPage] = useState(0);
  const list = useAccountantList(page, canView);
  const resend = useResendAccountant();
  const revoke = useRevokeAccountant();
  const [inviting, setInviting] = useState(false);
  const [viewing, setViewing] = useState<AccountantAccess | null>(null);
  const [extending, setExtending] = useState<AccountantAccess | null>(null);
  const [ending, setEnding] = useState<AccountantAccess | null>(null);
  const canManage = options.data?.canManage ?? false;
  const header = { eyebrow: "Administration", title: "Accountant access", description: "Let your accountant see the books, GST and reports, read-only, for a set time." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to manage accountant access. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const d = list.data;
  const columns: DataColumn<AccountantAccess>[] = [
    { id: "who", header: "Accountant", track: "minmax(0,1.4fr)", cell: (a) => <><span className="block truncate font-medium text-ink">{a.fullName}</span><span className="block truncate text-[12.5px] text-ink-3">{a.email}{a.note ? ` · ${a.note}` : ""}</span></> },
    { id: "status", header: "Status", track: "minmax(0,1fr)", cell: (a) => <Badge tint={STATUS_TINT[a.status ?? "INVITED"]}>{STATUS_LABEL[a.status ?? "INVITED"]}</Badge> },
    { id: "last", header: "Last day", track: "120px", className: "text-ink-2", cell: (a) => formatDate(a.endsOn ?? "") },
    { id: "views", header: "Views", track: "minmax(0,1fr)", className: "text-ink-2", cell: (a) => <>{a.views ?? 0}{a.lastViewAt && <span className="block text-[12px] text-ink-3">Last {formatDate(a.lastViewAt.slice(0, 10))}</span>}</> },
    { id: "act", header: "", track: "330px", className: "text-right", cell: (a) => actions(a) },
  ];
  // Also shown under each row on a phone, where there are no columns.
  function actions(a: AccountantAccess) {
    return (
      <span className="flex flex-wrap justify-end gap-2">
        <Button size="sm" variant="outline" onClick={(e) => { e.stopPropagation(); setViewing(a); }} data-testid="accountant-views-open">What they viewed</Button>
        {a.canExtend && <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setExtending(a); }} data-testid="accountant-extend">Last day</Button>}
        {a.canResend && <Button size="sm" variant="ghost" loading={resend.isPending && resend.variables === a.id} onClick={(e) => { e.stopPropagation(); resend.mutate(a.id ?? "", { onSuccess: () => toast.success("Invitation sent again."), onError: (err) => toast.error(problemMessage(err, "Couldn’t resend.")) }); }} data-testid="accountant-resend">Resend</Button>}
        {a.canRevoke && <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setEnding(a); }} data-testid="accountant-end">End access</Button>}
      </span>
    );
  }
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="accountant-access">
        <Callout tone="info">An accountant signs in with their own password and can only read: books, GST and reports, and download them. They can&rsquo;t change anything. Every page they open is recorded here, and access stops at the end of the last day or the moment you end it.</Callout>
        {canManage && <div><Button onClick={() => setInviting(true)} data-testid="accountant-new">Invite an accountant</Button></div>}
        {options.data && (
          <details className="rounded-card px-3 py-2 text-[13px] text-ink-2 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="accountant-scope">
            <summary className="cursor-pointer font-medium text-ink">What an accountant can see ({options.data.scope?.length ?? 0} permissions)</summary>
            <ul className="mt-2 flex flex-col gap-1">{(options.data.scope ?? []).map((s) => <li key={s.code}>{s.description}</li>)}</ul>
          </details>
        )}
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the accountants.")}</Callout> : (
          <DataList items={d?.items ?? []} getKey={(a) => a.id ?? ""} columns={columns}
            stacked={(a) => (<><span className="flex items-center gap-2"><span className="font-medium">{a.fullName}</span><Badge tint={STATUS_TINT[a.status ?? "INVITED"]}>{STATUS_LABEL[a.status ?? "INVITED"]}</Badge></span><span className="text-[12.5px] text-ink-3">Until {formatDate(a.endsOn ?? "")} · {a.views ?? 0} views</span><span>{actions(a)}</span></>)}
            loading={list.isPending} emptyTitle="No accountant has access." data-testid="accountant-list" />
        )}
        <Pagination page={page} size={ACCOUNTANT_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="accountants" />
      </div>
      {inviting && <InviteSheet onClose={() => setInviting(false)} />}
      {viewing && <ViewsSheet id={viewing.id ?? ""} name={viewing.fullName ?? ""} onClose={() => setViewing(null)} />}
      {extending && <ExtendSheet access={extending} onClose={() => setExtending(null)} />}
      <ConfirmDialog open={ending !== null} onOpenChange={(o) => !o && setEnding(null)} title="End this accountant's access?" description={`${ending?.fullName ?? "The accountant"} is signed out of your books at once. You can invite them again later.`} confirmLabel="End access" tone="destructive" pending={revoke.isPending}
        onConfirm={() => ending && revoke.mutate({ id: ending.id ?? "", version: ending.version ?? 0 }, { onSuccess: () => { toast.success("Access ended."); setEnding(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t end the access.")) })} />
    </ReportPage>
  );
}
