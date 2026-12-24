"use client";

import { Callout, ReportPage, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSecurityCentre } from "../queries";
import { CoveragePanel } from "./CoveragePanel";
import { EventsPanel } from "./EventsPanel";
import { PasskeysPanel } from "./PasskeysPanel";
import { PolicyPanel } from "./PolicyPanel";
import { ScorePanel } from "./ScorePanel";
import { SessionsPanel } from "./SessionsPanel";

/**
 * Security centre (/admin/security-center; SEC-12, SEC-13): the score and what to do next, who can manage users and who has a passkey, your own passkeys, the live sessions and devices, the policy (alerts for a
 * new device or network and the passkey check for a risky sign-in) and the latest risky events. Needs security.centre.view; the policy and signing a session out need .manage.
 */
export function SecurityCentreScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("security.centre.view");
  const centre = useSecurityCentre(canView);
  const header = { eyebrow: "Administration", title: "Security centre", description: "How safe your business is, and what to do next." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see the security centre. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const d = centre.data;
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-4" data-testid="security-centre">
        {centre.isError ? <Callout tone="critical">{problemMessage(centre.error, "Couldn’t load the security centre.")}</Callout> : !d ? <div aria-busy="true" className="flex flex-col gap-3"><Skeleton className="h-32" /><Skeleton className="h-48" /></div> : (
          <>
            <ScorePanel centre={d} />
            <CoveragePanel centre={d} />
            <PasskeysPanel />
            <PolicyPanel policy={d.policy} key={`${d.policy?.version ?? "new"}`} />
            <SessionsPanel centre={d} />
            <EventsPanel />
          </>
        )}
      </div>
    </ReportPage>
  );
}
