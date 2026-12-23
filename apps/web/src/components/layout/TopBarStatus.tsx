"use client";

import Link from "next/link";
import { Icon } from "@meno/ui";
import { useFirms } from "@/features/firms/queries";
import { useUnreadCount } from "@/features/notifications/queries";
import { usePermissions } from "@/hooks/usePermissions";

/** Right side of the tenant top bar: the main firm's edition and the notification bell with its unread dot. */
export function TopBarStatus() {
  const firms = useFirms(usePermissions().has("tenancy.firm.view"));
  const items = firms.data?.items ?? [];
  const edition = (items.find((f) => f.primary) ?? items[0])?.editionLabel;
  const unread = useUnreadCount().data?.count ?? 0;
  return (
    <>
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
