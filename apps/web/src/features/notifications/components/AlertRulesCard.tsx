"use client";

import { Button, Callout, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useAlertRules } from "../queries";
import { AlertRuleRow } from "./AlertRuleRow";

/** The five alert rules (NTF-05) for people with notification.rule.view; changing needs notification.rule.manage. */
export function AlertRulesCard({ canManage }: { canManage: boolean }) {
  const rules = useAlertRules(true);
  return (
    <section className="flex flex-col gap-3" aria-labelledby="alert-rules-title" data-testid="alert-rules">
      <div>
        <h2 id="alert-rules-title" className="text-[14px] font-medium text-ink">
          Alert rules
        </h2>
        <p className="text-[12.5px] text-ink-3">Choose which alerts your business wants and how early. Alerts start arriving as each part of Marunthagam is switched on.</p>
      </div>
      {rules.isPending ? (
        <Skeleton className="h-40 w-full" />
      ) : rules.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void rules.refetch()}>Try again</Button>}>
          {problemMessage(rules.error, "Couldn't load the alert rules.")}
        </Callout>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="alert-rule-list">
          {(rules.data.rules ?? []).map((r) => (
            <li key={r.code}>
              <AlertRuleRow rule={r} canManage={canManage} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
