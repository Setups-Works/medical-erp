"use client";

import { Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { env } from "@/config/env";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useApiKeys, useWebhooks } from "../queries";
import { PortalCalls } from "./PortalCalls";
import { PortalMessages } from "./PortalMessages";
import { PortalPractice } from "./PortalPractice";
import { PortalStart } from "./PortalStart";

/** /developers (INT-16, ADM-12): everything someone needs to connect a program to Marunthagam. */
export function DeveloperPortalScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("developer.key.view");
  const seesWebhooks = permissions.has("developer.webhook.view");
  const keys = useApiKeys(allowed);
  const webhooks = useWebhooks(allowed && seesWebhooks);
  const origin = env.apiBaseUrl || (typeof window === "undefined" ? "" : window.location.origin);
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Administration" title="Developer portal" description="Connect your web shop, accounting or other program to Marunthagam." className="mb-2" />
      {!allowed && !permissions.isPending && <Callout tone="warning">You don&rsquo;t have permission to see the developer portal. Ask the business owner if you need it.</Callout>}
      {keys.isError && <Callout tone="critical">{problemMessage(keys.error, "Couldn’t load the API keys.")}</Callout>}
      {allowed && (
        <Tabs defaultValue="start">
          <TabsList aria-label="Developer portal">
            <TabsTrigger value="start">Start</TabsTrigger>
            <TabsTrigger value="calls">Calls</TabsTrigger>
            {seesWebhooks && <TabsTrigger value="messages">Webhook messages</TabsTrigger>}
            <TabsTrigger value="practice">Practice copy</TabsTrigger>
          </TabsList>
          <TabsContent value="start"><PortalStart origin={origin} keys={keys.data} webhooks={webhooks.data} /></TabsContent>
          <TabsContent value="calls"><PortalCalls origin={origin} scopes={keys.data?.scopes ?? []} /></TabsContent>
          {seesWebhooks && (
            <TabsContent value="messages">
              {webhooks.isError && <Callout tone="critical">{problemMessage(webhooks.error, "Couldn’t load the webhooks.")}</Callout>}
              {webhooks.data && <PortalMessages list={webhooks.data} />}
            </TabsContent>
          )}
          <TabsContent value="practice"><PortalPractice /></TabsContent>
        </Tabs>
      )}
    </div>
  );
}
