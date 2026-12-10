"use client";

import Link from "next/link";
import { Callout, PageHeader, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AlertRulesCard } from "./AlertRulesCard";

const RULES_VIEW = "notification.rule.view";
const RULES_MANAGE = "notification.rule.manage";
const EMAIL_VIEW = "notification.email.view";

/**
 * Notification settings (/admin/notifications, ADM-04, NTF-05): the business's alert rules and the way to the email
 * settings. Each part needs its view permission; the API checks every call. Not built: choices per user, role and
 * channel (ADM-04), which need their own endpoints (Hub #1266).
 */
export function NotificationSettingsScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Administration" title="Notification settings" description="Which alerts your business wants, how early, and how they are sent." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  const showRules = permissions.isError || permissions.has(RULES_VIEW);
  const showEmail = permissions.isError || permissions.has(EMAIL_VIEW);
  if (!showRules && !showEmail) {
    return (
      <div className="flex flex-col gap-4" data-testid="notification-settings-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see notification settings. Your own alerts are on the Notifications page.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-6" data-testid="notification-settings">
      {header}
      <Callout tone="info">Alerts show inside MENO to everyone in the business who has them. Choosing them per person, role or channel isn&rsquo;t built yet.</Callout>
      {showRules && <AlertRulesCard canManage={permissions.has(RULES_MANAGE)} />}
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
