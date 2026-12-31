"use client";

import Link from "next/link";
import { Icon } from "@marunthagam/ui";
import { useMyEdition } from "@/features/edition/queries";
import { SyncStatus } from "@/features/offline/components/SyncStatus";
import { useUnreadCount } from "@/features/notifications/queries";

/** Right side of the tenant top bar: what the business sells as and the notification bell with its unread dot. */
export function TopBarStatus() {
  const edition = useMyEdition().data?.label;
  const unread = useUnreadCount().data?.count ?? 0;
  return (
    <>
      <SyncStatus />
      {edition && (
        <span className="hidden h-8 items-center gap-1.5 px-2.5 text-[13px] whitespace-nowrap text-ink-3 lg:flex" data-testid="topbar-edition">
          <Icon name="store" />
          {edition}
        </span>
      )}
      <Link
        href="/notifications/"
        aria-label={unread > 0 ? `Notifications, ${unread} unread` : "Notifications"}
        className="relative grid size-8 place-items-center rounded-tab text-ink-4 hover:bg-hover hover:text-ink pointer-coarse:size-10"
        data-testid="topbar-bell"
      >
        <Icon name="bell" />
        {unread > 0 && <span aria-hidden className="absolute top-1.5 right-1.5 size-1.5 rounded-pill bg-accent" />}
      </Link>
    </>
  );
}
