"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import type { NotificationItem } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, PageHeader, Pagination, Segmented, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { NOTIFICATION_PAGE_SIZE, useMarkAllRead, useMarkRead, useNotifications } from "../queries";
import { FILTER_OPTIONS, SEVERITY_LABEL, severityTint, whenText, type InboxFilter } from "../utils";
import { AlertRulesCard } from "./AlertRulesCard";

/**
 * Notifications (/notifications, NTF-01, NTF-05): my own alerts and reminders, newest first, with an unread filter and
 * "Mark all read"; below them the alert rules for people who may see them. Everyone signed in has an inbox; the rules
 * need notification.rule.view (change: notification.rule.manage). The API checks every call.
 */
export function NotificationsScreen() {
  const permissions = usePermissions();
  const [filter, setFilter] = useState<InboxFilter>("ALL");
  const [page, setPage] = useState(0);
  const unreadOnly = filter === "UNREAD";
  const list = useNotifications(unreadOnly, page);
  const markAll = useMarkAllRead();
  useEffect(() => setPage(0), [filter]);

  const items = list.data?.items ?? [];
  const unread = list.data?.unreadCount ?? 0;

  return (
    <div className="flex flex-col gap-6" data-testid="notifications">
      <PageHeader
        eyebrow="Customers & engagement"
        title="Notifications"
        description="Alerts and reminders for you."
        className="mb-0"
        actions={
          <Button variant="outline" onClick={() => markAll.mutate()} disabled={unread === 0 || markAll.isPending} data-testid="mark-all-read">
            Mark all read
          </Button>
        }
      />
      <div className="flex flex-col gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <Segmented aria-label="Show" value={filter} onValueChange={(v) => setFilter(v as InboxFilter)} options={FILTER_OPTIONS} />
          <p className="text-[12.5px] text-ink-3" data-testid="unread-count" role="status">
            {unread === 0 ? "You're all caught up." : `${unread} unread`}
          </p>
        </div>
        {markAll.isError && <Callout tone="critical">{problemMessage(markAll.error, "Couldn't mark them read.")}</Callout>}
        {list.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void list.refetch()} data-testid="notifications-retry">Try again</Button>}>
            Couldn&rsquo;t load your notifications.
          </Callout>
        ) : list.isPending ? (
          <Skeleton className="h-40" />
        ) : items.length === 0 ? (
          <EmptyState title={unreadOnly ? "No unread notifications." : "No notifications yet. Alerts and reminders will appear here."} />
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="notification-list">
            {items.map((n) => (
              <li key={n.id} data-testid="notification-row" data-read={n.read ? "true" : "false"}>
                <Row item={n} />
              </li>
            ))}
          </ul>
        )}
        <Pagination page={page} size={NOTIFICATION_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="notifications" />
      </div>
      {!permissions.isPending && !permissions.isError && permissions.has("notification.rule.view") && <AlertRulesCard canManage={permissions.has("notification.rule.manage")} />}
    </div>
  );
}

function Row({ item }: { item: NotificationItem }) {
  const mark = useMarkRead();
  const read = Boolean(item.read);
  return (
    <div className="flex flex-wrap items-start gap-x-4 gap-y-2 px-4 py-3">
      <div className="flex min-w-0 flex-1 basis-64 flex-col gap-1">
        <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
          <span className={read ? "font-normal" : "font-medium"}>{item.title}</span>
          <Badge tint={severityTint(item.severity)}>{SEVERITY_LABEL[item.severity ?? ""] ?? "Info"}</Badge>
          {!read && <Badge tint="blue">New</Badge>}
        </p>
        {item.body && <p className="text-[12.5px] text-ink-3">{item.body}</p>}
        <p className="text-[12px] text-ink-3">
          {whenText(item.createdAt)}
          {item.link && (
            <>
              {" · "}
              <Link href={item.link} className="underline underline-offset-2" onClick={() => !read && item.id && mark.mutate(item.id)}>
                Open
              </Link>
            </>
          )}
        </p>
      </div>
      {!read && (
        <Button variant="ghost" size="sm" onClick={() => item.id && mark.mutate(item.id)} disabled={mark.isPending} aria-label={`Mark "${item.title}" read`}>
          Mark read
        </Button>
      )}
    </div>
  );
}
