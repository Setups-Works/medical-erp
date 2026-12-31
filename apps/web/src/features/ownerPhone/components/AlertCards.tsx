"use client";

import Link from "next/link";
import type { NotificationPage } from "@marunthagam/api-client";
import { Badge, Button, EmptyState, formatCount, formatDate, formatMoney } from "@marunthagam/ui";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { useCreditList } from "@/features/credit/queries";
import { statusBadge } from "@/features/credit/utils";
import { DashCard } from "@/features/dashboard/components/DashCard";
import { MeterRow } from "@/features/dashboard/components/MeterRow";
import { CardState } from "@/features/dashboard/components/home/CardState";
import { useExpiry } from "@/features/inventory/queries";
import { formatQty } from "@/features/inventory/utils";
import { useMarkRead } from "@/features/notifications/queries";
import { SEVERITY_LABEL, severityTint } from "@/features/notifications/utils";

const SHOWN = 5;

/** My unread notifications (the alert evaluators' output), newest first. */
export function UnreadCard({ query, className }: { query: { data?: NotificationPage; isPending: boolean; isError: boolean; refetch: () => unknown }; className?: string }) {
  const mark = useMarkRead();
  const rows = (query.data?.items ?? []).slice(0, SHOWN);
  return (
    <DashCard title="Alerts" note={query.data ? `${query.data.unreadCount} unread` : undefined} href="/notifications/" linkLabel="View all" className={className} data-testid="owner-alerts">
      {!query.data ? (
        <CardState query={query} />
      ) : rows.length === 0 ? (
        <EmptyState title="You're all caught up." />
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {rows.map((n) => (
            <li key={n.id} className="flex items-start gap-3 py-2.5" data-testid="owner-alert">
              <div className="min-w-0 flex-1">
                <p className="text-[13.5px] break-words text-ink">{n.title}</p>
                <p className="flex flex-wrap items-center gap-2 text-[12px] text-ink-4">
                  <Badge tint={severityTint(n.severity)}>{SEVERITY_LABEL[n.severity ?? ""] ?? "Info"}</Badge>
                  {formatDate(n.createdAt)}
                  {n.link && (
                    <Link href={n.link} className="underline underline-offset-2" aria-label={`Open "${n.title}"`} onClick={() => n.id && mark.mutate(n.id)}>
                      Open
                    </Link>
                  )}
                </p>
              </div>
              <Button variant="ghost" size="sm" onClick={() => n.id && mark.mutate(n.id)} disabled={mark.isPending} aria-label={`Mark "${n.title}" read`}>
                Mark read
              </Button>
            </li>
          ))}
        </ul>
      )}
    </DashCard>
  );
}

/** Customers past their due date or above their limit. Needs party.outstanding.view (the caller checks). */
export function CreditAlertsCard({ className }: { className?: string }) {
  const overdue = useCreditList({ status: "OVERDUE" }, 0);
  const over = useCreditList({ status: "OVER_LIMIT" }, 0);
  const summary = overdue.data?.summary;
  const rows = [...(overdue.data?.items ?? []), ...(over.data?.items ?? [])].slice(0, SHOWN);
  const failed = overdue.isError || over.isError;
  const ready = overdue.data && over.data;
  return (
    <DashCard title="Customer credit" note={summary ? `${formatCount(summary.overdueCount)} overdue · ${formatCount(summary.overLimitCount)} over limit` : undefined} href="/wholesale/credit/" linkLabel="View all" className={className} data-testid="owner-credit">
      {!ready ? (
        <CardState query={{ isPending: !failed, isError: failed, refetch: () => Promise.all([overdue.refetch(), over.refetch()]) }} />
      ) : rows.length === 0 ? (
        <EmptyState title="No customer is overdue or over the limit." />
      ) : (
        <ul>
          {rows.map((r) => (
            <MeterRow key={r.id} label={r.name} note={statusBadge(r.status).label} value={formatMoney(r.outstanding)} />
          ))}
        </ul>
      )}
    </DashCard>
  );
}

/** The batches closest to expiry, as short rows (the dashboard's table is too wide for a phone). The caller checks the permission. */
export function ExpiryAlertsCard({ className }: { className?: string }) {
  const { branch } = useActiveBranch();
  const expiry = useExpiry({ branchId: branch?.id }, 0);
  const rows = (expiry.data?.items ?? []).slice(0, SHOWN);
  return (
    <DashCard title="Near expiry" note={branch?.name} href="/inventory/expiry/" linkLabel="View all" className={className} data-testid="owner-expiry">
      {!expiry.data ? (
        <CardState query={expiry} />
      ) : rows.length === 0 ? (
        <EmptyState title="Nothing is close to expiry." />
      ) : (
        <ul>
          {rows.map((b) => {
            const expired = (b.daysToExpiry ?? 0) < 0;
            return (
              <MeterRow key={`${b.batchId}-${b.branchId}`} label={b.itemName} note={`${b.batchNo} · ${formatDate(b.expiryDate)} · qty ${formatQty(b.qty)}`} value={<span className={expired ? "text-critical" : "text-warning"}>{expired ? "Expired" : `${formatCount(b.daysToExpiry)} days`}</span>} />
            );
          })}
        </ul>
      )}
    </DashCard>
  );
}
