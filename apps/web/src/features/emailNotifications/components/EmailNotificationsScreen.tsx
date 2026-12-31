"use client";

import { Button, Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEmailSettings, useSaveEmailSettings } from "../queries";
import { EmailSettingsForm } from "./EmailSettingsForm";
import { TestEmailCard } from "./TestEmailCard";

/**
 * Email notifications (/admin/notifications/email, NTF-02): whether the business emails, the sender name and reply-to
 * address, and which kinds of email (invoices, reports, alerts) are allowed. Owner only (notification.email.view /
 * .manage); the API checks every call. Sending itself comes with the invoice, report and alert features.
 */
export function EmailNotificationsScreen() {
  const settings = useEmailSettings();
  const save = useSaveEmailSettings();
  return (
    <div className="flex flex-col gap-6" data-testid="email-notifications">
      <PageHeader eyebrow="Customers & engagement" title="Email notifications" description="Choose what Marunthagam may email for your business." className="mb-0" />
      {settings.isPending ? (
        <Skeleton className="h-64 w-full" />
      ) : settings.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void settings.refetch()} data-testid="email-retry">Try again</Button>}>
          {problemMessage(settings.error, "Couldn't load the email settings.")}
        </Callout>
      ) : (
        <>
          {!settings.data.serverConfigured && (
            <Callout tone="warning" data-testid="email-server-missing">
              Marunthagam has no mail server set up yet, so no email is delivered. You can still save your choices; they apply once the mail server is connected.
            </Callout>
          )}
          {/* key: a new version (after a save or a reload) restarts the form from what is stored */}
          <EmailSettingsForm key={settings.data.version} settings={settings.data} save={save} />
          <TestEmailCard />
        </>
      )}
    </div>
  );
}
