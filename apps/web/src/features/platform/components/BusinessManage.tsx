"use client";

import { useState } from "react";
import type { PlatformBusiness } from "@marunthagam/api-client";
import { Badge, Callout, Skeleton, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useBusinessSubscription } from "../businessQueries";
import { StatusPanel } from "./StatusPanel";
import { SubscriptionForm } from "./SubscriptionForm";
import { SupportPanel } from "./SupportPanel";

const limit = (used: number | undefined, max: number | null | undefined) => `${used ?? 0} of ${max ?? "no limit"}`;

/** What staff do to one business: see its plan and usage, change the plan, suspend or resume it. */
export function BusinessManage({ business }: { business: PlatformBusiness }) {
  // The list row is stale after a suspend / resume; the answer from the API replaces it here.
  const [shown, setShown] = useState(business);
  const sub = useBusinessSubscription(shown.id ?? "", true);
  const s = sub.data?.subscription;

  return (
    <div className="flex flex-col gap-6" data-testid="business-manage">
      <div>
        <p className="font-mono text-[12px] text-ink-3">{shown.code}</p>
        {shown.status === "SUSPENDED" && <Badge tint="amber">Suspended</Badge>}
      </div>
      <section className="flex flex-col gap-3" aria-labelledby="plan-heading">
        <h3 id="plan-heading" className="text-[13.5px] font-medium text-ink">
          Plan
        </h3>
        {sub.isError ? (
          <Callout tone="critical">{problemMessage(sub.error, "Couldn't load the plan.")}</Callout>
        ) : sub.isPending ? (
          <Skeleton className="h-32" />
        ) : (
          <>
            {s ? (
              <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]" data-testid="subscription-summary">
                <dt className="text-ink-3">Plan</dt>
                <dd className="text-ink">{`${s.planName}${s.trial ? " (trial)" : ""}`}</dd>
                <dt className="text-ink-3">Runs</dt>
                <dd className="text-ink">{`${formatDate(s.startsOn ?? "")} to ${formatDate(s.endsOn ?? "")}`}</dd>
                <dt className="text-ink-3">Users</dt>
                <dd className="text-ink">{limit(sub.data?.usage?.users, s.maxUsers)}</dd>
                <dt className="text-ink-3">Branches</dt>
                <dd className="text-ink">{limit(sub.data?.usage?.branches, s.maxBranches)}</dd>
              </dl>
            ) : (
              <p className="text-[13px] text-ink-3">No plan yet, so nothing is limited. {`${sub.data?.usage?.users ?? 0} users · ${sub.data?.usage?.branches ?? 0} branches.`}</p>
            )}
            <SubscriptionForm key={s?.version ?? "none"} tenantId={shown.id ?? ""} data={sub.data} />
          </>
        )}
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="status-heading">
        <h3 id="status-heading" className="text-[13.5px] font-medium text-ink">
          Access
        </h3>
        <StatusPanel business={shown} onChanged={setShown} />
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="support-heading">
        <h3 id="support-heading" className="text-[13.5px] font-medium text-ink">
          Support access
        </h3>
        <SupportPanel tenantId={shown.id ?? ""} businessName={shown.name ?? "This business"} />
      </section>
    </div>
  );
}
