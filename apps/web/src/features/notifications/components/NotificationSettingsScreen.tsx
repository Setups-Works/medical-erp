"use client";

import Link from "next/link";
import { Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AlertRulesCard } from "./AlertRulesCard";
import { MyAlertsCard, RoleAlertsCard } from "./AlertChoicesCards";
import { ClosedAlertsCard } from "./ClosedAlertsCard";
import { ChannelStatus, MyChannelsCard, RoleChannelsCard } from "./AlertChannelsCards";

const RULES_VIEW = "notification.rule.view";
const RULES_MANAGE = "notification.rule.manage";
const EMAIL_VIEW = "notification.email.view";

/**
 * Notification settings (/admin/notifications, ADM-04, NTF-05): my own alert switches (everyone), the business's alert
 * rules and which roles get them, and the way to the email settings. The last three need their view permission; the API
 * checks every call. The channels (email, SMS, WhatsApp) are opt-in per role and per person; one that cannot send yet says why and cannot be switched on.
 */
export function NotificationSettingsScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Administration" title="Notification settings" description="Which alerts your business wants, how early, and how they are sent." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  const showRules = permissions.isError || permissions.has(RULES_VIEW);
  const showEmail = permissions.isError || permissions.has(EMAIL_VIEW);
  return (
    <div className="flex flex-col gap-6" data-testid="notification-settings">
      {header}
      <ChannelStatus />
      <MyAlertsCard />
      <ClosedAlertsCard />
      <MyChannelsCard />
      {showRules && <AlertRulesCard canManage={permissions.has(RULES_MANAGE)} />}
      {showRules && <RoleAlertsCard canManage={permissions.has(RULES_MANAGE)} />}
      {showRules && <RoleChannelsCard canManage={permissions.has(RULES_MANAGE)} />}
      {showEmail && (
        <section className="flex flex-col items-start gap-2" aria-labelledby="email-title">
          <h2 id="email-title" className="text-[14px] font-medium text-ink">
            Email
          </h2>
          <p className="text-[12.5px] text-ink-3">Whether customers are emailed, which emails, and the name they come from.</p>
          <Link href="/admin/notifications/email/" className="inline-flex min-h-8 items-center text-[13.5px] text-ink underline underline-offset-2 pointer-coarse:min-h-10" data-testid="email-settings-link">
            Open email settings
          </Link>
        </section>
      )}
    </div>
  );
}
