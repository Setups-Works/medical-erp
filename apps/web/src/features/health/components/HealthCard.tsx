import Link from "next/link";
import type { HealthCheckView } from "@marunthagam/api-client";
import { Badge, Card, Icon, formatInstantInZone, type IconName } from "@marunthagam/ui";
import { STATUS, ageText, statusOf, untilText } from "../utils";

const ZONE = "Asia/Kolkata";
const ICON: Record<string, IconName> = {
  OK: "check-circle",
  WARNING: "alert-triangle",
  CRITICAL: "x-circle",
  NOT_APPLICABLE: "circle-dashed",
  UNKNOWN: "help",
};
const ICON_TONE = { OK: "text-success", WARNING: "text-warning", CRITICAL: "text-critical", NOT_APPLICABLE: "text-ink-4", UNKNOWN: "text-ink-4" } as const;

/** One area of the business's health: status, the sentence, the worst few rows, and the fix when the person may open it. */
export function HealthCard({ check }: { check: HealthCheckView }) {
  const status = statusOf(check.status);
  const problem = status === "WARNING" || status === "CRITICAL" || status === "UNKNOWN";
  const items = check.items ?? [];
  // The licence row's date is when the plan ends and its note already says so; every other row is an age.
  const showAge = check.code !== "LICENCE";
  return (
    <Card className="flex flex-col gap-3" data-testid={`health-${check.code}`} data-status={status}>
      <div className="flex items-start justify-between gap-3">
        <h2 className="flex items-center gap-2 text-[15px] font-semibold text-ink">
          <Icon name={ICON[status] ?? "help"} className={ICON_TONE[status]} />
          {check.title}
        </h2>
        <Badge tint={STATUS[status].tint}>{STATUS[status].label}</Badge>
      </div>
      <p className="text-[13.5px] text-ink-2">{check.detail}</p>
      {problem && (check.count ?? 0) > 0 && check.oldestAt && (
        <p className="text-[12.5px] text-ink-3" data-testid={`health-${check.code}-oldest`}>
          {check.count} affected · the oldest since{" "}
          <time dateTime={check.oldestAt} title={formatInstantInZone(check.oldestAt, ZONE)}>
            {check.code === "LICENCE" ? untilText(check.oldestAt) : ageText(check.oldestAt)}
          </time>
        </p>
      )}
      {items.length > 0 && (
        <ul className="flex flex-col divide-y divide-line rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]">
          {items.map((i, n) => (
            <li key={`${i.label}-${n}`} className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5 px-3 py-2 text-[13px]">
              <span className="min-w-0 break-words font-medium text-ink">{i.label}</span>
              <span className="text-[12.5px] text-ink-3">
                {i.note}
                {i.note && showAge && i.since ? " · " : ""}
                {showAge && i.since && (
                  <time dateTime={i.since} title={formatInstantInZone(i.since, ZONE)}>
                    {ageText(i.since)}
                  </time>
                )}
              </span>
            </li>
          ))}
        </ul>
      )}
      {problem && check.hint && <p className="text-[12.5px] text-ink-3">{check.hint}</p>}
      {problem && check.fix?.path && (
        <Link
          href={`${check.fix.path}/`}
          className="inline-flex h-8 w-fit items-center rounded-ctl bg-raised px-3 text-[13px] font-medium text-ink shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover active:bg-press pointer-coarse:h-10"
          data-testid={`health-${check.code}-fix`}
        >
          {check.fix.label}
        </Link>
      )}
    </Card>
  );
}
