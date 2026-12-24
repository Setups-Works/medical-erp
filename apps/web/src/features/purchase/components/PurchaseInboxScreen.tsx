"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { InboxBill, InboxSettings } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, Field, Input, PageHeader, Pagination, Segmented, Select, Skeleton, formatInstantInZone, StatusText } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { INBOX_PAGE_SIZE, type InboxStatus, useDismissInboxBill, useDownloadInboxFile, useInbox, useInboxBills, useSaveInbox } from "../inboxQueries";
import { InboxReviewSheet } from "./InboxReviewSheet";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const PERMISSION = "purchase.inbox.manage";
const ZONE = "Asia/Kolkata";
const ALL = "ALL";
const STATUS: Record<InboxStatus, { label: string; tint: "amber" | "green" | "slate" }> = {
  NEEDS_REVIEW: { label: "Needs review", tint: "amber" },
  DRAFTED: { label: "Draft made", tint: "green" },
  DISMISSED: { label: "Set aside", tint: "slate" },
};

/**
 * Supplier bills received by email (/purchase/inbox, PUR-21): the business's private address, and each bill with its draft
 * purchase or why it still waits. A draft moves no stock until a person posts it. Keyboard: Tab reaches every action.
 */
export function PurchaseInboxScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const allowed = permissions.isError || permissions.has(PERMISSION);
  return (
    <div className="flex flex-col gap-4" data-testid="purchase-inbox">
      <PageHeader eyebrow={eyebrow} title="Purchase inbox" className="mb-0" />
      {permissions.isPending ? (
        <Skeleton className="h-40" />
      ) : allowed ? (
        <Inbox />
      ) : (
        <Callout tone="warning">You don&rsquo;t have permission to see the purchase inbox. Ask the business owner if you need it.</Callout>
      )}
    </div>
  );
}

function Inbox() {
  const router = useRouter();
  const settings = useInbox();
  const [status, setStatus] = useState<string>(ALL);
  const [page, setPage] = useState(0);
  const [reviewing, setReviewing] = useState<InboxBill | null>(null);
  const [dismissing, setDismissing] = useState<InboxBill | null>(null);
  const bills = useInboxBills(status === ALL ? undefined : (status as InboxStatus), page);
  const dismiss = useDismissInboxBill();
  const download = useDownloadInboxFile();
  const error = dismiss.error ?? download.error;
  const items = bills.data?.items ?? [];
  const waiting = bills.data?.needsReview ?? 0;

  return (
    <>
      {settings.isError ? (
        <Callout tone="critical">{problemMessage(settings.error, "Couldn't load the inbox.")}</Callout>
      ) : settings.data ? (
        <Address settings={settings.data} />
      ) : (
        <Skeleton className="h-24" />
      )}
      <Segmented
        aria-label="Status"
        value={status}
        onValueChange={(v) => {
          setStatus(v);
          setPage(0);
        }}
        options={[{ value: ALL, label: "All" }, { value: "NEEDS_REVIEW", label: waiting ? `Needs review ${waiting}` : "Needs review" }, { value: "DRAFTED", label: "Draft made" }, { value: "DISMISSED", label: "Set aside" }]}
      />
      {error && <Callout tone="critical">{problemMessage(error, "Couldn't do that.")}</Callout>}
      {bills.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void bills.refetch()}>Try again</Button>}>
          {problemMessage(bills.error, "Couldn't load the bills.")}
        </Callout>
      ) : bills.isPending ? (
        <Skeleton className="h-40" />
      ) : items.length === 0 ? (
        <Card className="text-[13.5px] text-ink-3" data-testid="inbox-empty">{status === ALL ? "No bills yet. Ask your suppliers to email their CSV or PDF bills to your address." : "No bills with this status."}</Card>
      ) : (
        <ul className="flex flex-col gap-2" data-testid="inbox-list">
          {items.map((b) => (
            <li key={b.id}>
              <Card className="flex flex-col gap-2">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate text-[13.5px] font-medium text-ink">{b.supplierName ?? b.sender}</p>
                    <p className="truncate text-[12px] text-ink-3">{[b.fileName, b.subject, b.invoiceNo && `Invoice ${b.invoiceNo}`, b.receivedAt && formatInstantInZone(b.receivedAt, ZONE)].filter(Boolean).join(" · ")}</p>
                  </div>
                  <StatusText tint={STATUS[b.status as InboxStatus]?.tint ?? "slate"}>{STATUS[b.status as InboxStatus]?.label ?? b.status}</StatusText>
                </div>
                {b.status === "NEEDS_REVIEW" && (b.reasons ?? []).map((r) => <p key={r} className="text-[13px] text-ink-2">{r}</p>)}
                {(b.rateChanges ?? []).length > 0 && (
                  <Callout tone="warning">
                    <span data-testid="inbox-rate-changes">Rate changed: {(b.rateChanges ?? []).map((c) => `${c.itemName} ${c.oldRate} to ${c.newRate}`).join(", ")}.</span>
                  </Callout>
                )}
                <div className="flex flex-wrap gap-1">
                  {b.purchaseInvoiceId && (
                    <Button size="sm" onClick={() => router.push(`/purchase/invoices/new/?id=${b.purchaseInvoiceId}`)}>Open draft</Button>
                  )}
                  {b.status === "NEEDS_REVIEW" && (
                    <>
                      <Button size="sm" onClick={() => setReviewing(b)} aria-label={`Review bill ${b.fileName ?? b.sender}`}>Review</Button>
                      {b.hasFile && (
                        <Button variant="outline" size="sm" onClick={() => router.push(`/purchase/import/?inbox=${b.id}`)}>Match columns and medicines</Button>
                      )}
                      <Button variant="ghost" size="sm" onClick={() => setDismissing(b)}>Set aside</Button>
                    </>
                  )}
                  {b.hasFile && (
                    <Button variant="ghost" size="sm" onClick={() => download.mutate({ id: b.id ?? "", name: b.fileName ?? "bill" })}>Download</Button>
                  )}
                </div>
              </Card>
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={INBOX_PAGE_SIZE} totalItems={bills.data?.totalItems ?? 0} totalPages={bills.data?.totalPages ?? 0} onPageChange={setPage} busy={bills.isFetching} noun="bills" />
      <InboxReviewSheet bill={reviewing} onClose={() => setReviewing(null)} />
      <ConfirmDialog
        open={dismissing !== null}
        onOpenChange={(o) => !o && setDismissing(null)}
        title="Set this bill aside?"
        description="No draft is made from it. The email's file stays on record."
        confirmLabel="Set aside"
        onConfirm={() => {
          if (dismissing) dismiss.mutate({ id: dismissing.id ?? "", version: dismissing.version ?? 0 });
          setDismissing(null);
        }}
      />
    </>
  );
}

function Address({ settings }: { settings: InboxSettings }) {
  const save = useSaveInbox();
  const branches = settings.branches ?? [];
  const [branch, setBranch] = useState(settings.branchId ?? branches[0]?.id ?? "");
  const [replacing, setReplacing] = useState(false);
  const submit = (newAddress: boolean) => save.mutate({ branchId: branch, newAddress });
  if (!settings.available) {
    return <Callout tone="info">Receiving bills by email is not switched on for this server yet. Your provider of Marunthagam sets up the mail domain.</Callout>;
  }
  return (
    <Card className="flex flex-col gap-3" data-testid="inbox-address">
      {settings.address ? (
        <Field label="Your bill address" hint="Give it to your suppliers, or forward their bill emails to it. Anyone who has it can send you a bill to review.">
          <Input readOnly value={settings.address} className="font-mono" onFocus={(e) => e.currentTarget.select()} />
        </Field>
      ) : (
        <p className="text-[13.5px] text-ink-2">Set up a private address for your suppliers&rsquo; bills.</p>
      )}
      <Field label="Drafts go to branch">
        <Select value={branch} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
      </Field>
      {save.isError && <p role="alert" className="text-[13px] text-critical">{problemMessage(save.error, "Couldn't save.")}</p>}
      <div className="flex flex-wrap gap-2">
        <Button size="sm" loading={save.isPending} disabled={!branch || (Boolean(settings.address) && branch === settings.branchId)} onClick={() => submit(false)} data-testid="inbox-save">
          {settings.address ? "Save branch" : "Create address"}
        </Button>
        {settings.address && (
          <Button size="sm" variant="outline" onClick={() => setReplacing(true)}>Replace address</Button>
        )}
      </div>
      <ConfirmDialog
        open={replacing}
        onOpenChange={setReplacing}
        title="Replace the bill address?"
        description="The old address stops working at once. Tell your suppliers the new one."
        confirmLabel="Replace"
        onConfirm={() => {
          submit(true);
          setReplacing(false);
        }}
      />
    </Card>
  );
}
