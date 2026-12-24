"use client";

import { useState } from "react";
import { Button, Callout, ReportPage, Segmented } from "@marunthagam/ui";
import { useApprovals } from "@/features/approvals/queries";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { CREDIT_VIEW } from "@/features/credit/utils";
import { LowStockCard } from "@/features/dashboard/components/home/LowStockCard";
import { OverviewStrip } from "@/features/dashboard/components/home/OverviewStrip";
import { PERIODS } from "@/features/dashboard/overview";
import { useHomeOverview } from "@/features/dashboard/queries";
import { EXPIRY_PERMISSION, LOWSTOCK_VIEW } from "@/features/inventory/utils";
import { useNotifications } from "@/features/notifications/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ALERT_POLL_MS, useAnnounceAlerts, usePhoneAlertChoice } from "../usePhoneAlerts";
import { CreditAlertsCard, ExpiryAlertsCard, UnreadCard } from "./AlertCards";
import { ApprovalsCard } from "./ApprovalsCard";
import { PhoneAlertsCard } from "./PhoneAlertsCard";

/**
 * The owner's phone overview (/dashboard/owner, MOB-01, ADR-0030): the period's headline figures, the requests waiting for
 * a decision and the alerts, in one column on a phone. It reads the same endpoints as the dashboard, the approvals and the
 * notification pages; each part shows only with its permission and the API checks every call.
 */
export function OwnerPhoneScreen() {
  const { has } = usePermissions();
  const { branch } = useActiveBranch();
  const [period, setPeriod] = useState<string>("TODAY");
  const shown = PERIODS.find((p) => p.value === period) ?? PERIODS[0];
  const overview = useHomeOverview(branch?.id, period);
  const kpis = overview.data?.kpis ?? [];

  const phone = usePhoneAlertChoice();
  // Only someone who asked to be told keeps a hidden tab reading.
  const background = phone.state === "on";
  const decides = has("approval.request.view") && has("approval.request.decide");
  const approvals = useApprovals("", "PENDING", "", 0, decides, ALERT_POLL_MS, background);
  const inbox = useNotifications(true, 0, ALERT_POLL_MS, background);
  const current =
    inbox.data && (!decides || approvals.data)
      ? [
          ...(inbox.data.items ?? []).map((n) => ({ key: `n:${n.id}`, title: n.title ?? "" })),
          ...(decides ? (approvals.data?.items ?? []).map((a) => ({ key: `a:${a.id}`, title: `Approval needed: ${a.summary}` })) : []),
        ]
      : null;
  useAnnounceAlerts(phone.state, current, inbox.data?.unreadCount ?? 0);

  return (
    <ReportPage eyebrow={branch?.name ?? "All branches"} title="Owner overview" description="Figures, approvals and alerts for your phone.">
      <div className="max-w-full overflow-x-auto">
        <Segmented aria-label="Period" value={period} onValueChange={setPeriod} options={PERIODS.map((p) => ({ value: p.value, label: p.label }))} />
      </div>
      {overview.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void overview.refetch()}>Try again</Button>}>
          {problemMessage(overview.error, "Couldn’t load the figures.")}
        </Callout>
      ) : (
        kpis.length > 0 && <OverviewStrip kpis={kpis} versus={shown.versus} label={shown.label} />
      )}
      <div className="grid items-start gap-4 lg:grid-cols-2">
        {decides && <ApprovalsCard query={approvals} />}
        <UnreadCard query={inbox} />
        {has(LOWSTOCK_VIEW) && <LowStockCard />}
        {has(EXPIRY_PERMISSION) && <ExpiryAlertsCard />}
        {has(CREDIT_VIEW) && <CreditAlertsCard />}
        <PhoneAlertsCard state={phone.state} onOn={() => void phone.turnOn()} onOff={phone.turnOff} />
      </div>
    </ReportPage>
  );
}
