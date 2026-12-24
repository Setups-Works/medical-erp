"use client";

import { Callout, ReportPage, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSecurityPolicy } from "../queries";
import { DataProtectionPanel } from "./DataProtectionPanel";
import { PolicyForm } from "./PolicyForm";

/**
 * Security policies (/admin/security; PLT-35, PLT-36): the business's password rules, passkey-only roles, idle and session limits and counter device binding; and how sensitive fields are protected (sealed, masked) with
 * the yearly key rotation. Needs security.policy.view; changing the policy needs .manage and rotating keys needs security.keys.manage.
 */
export function SecurityPolicyScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("security.policy.view");
  const policy = useSecurityPolicy(canView);
  const header = { eyebrow: "Administration", title: "Security policies", description: "Passwords, sessions, passkeys and how sensitive data is protected." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see the security policies. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="policy">
        <TabsList>
          <TabsTrigger value="policy" data-testid="sp-tab-policy">Policies</TabsTrigger>
          <TabsTrigger value="data" data-testid="sp-tab-data">Data protection</TabsTrigger>
        </TabsList>
        <TabsContent value="policy">
          {policy.isError ? <Callout tone="critical">{problemMessage(policy.error, "Couldn’t load the policies.")}</Callout> : !policy.data ? <Skeleton className="h-64" /> : <PolicyForm key={`${policy.data.version ?? "new"}`} policy={policy.data} />}
        </TabsContent>
        <TabsContent value="data"><DataProtectionPanel /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
