import Link from "next/link";
import type { HomeInsight } from "@marunthagam/api-client";
import { insightText } from "../../home";
import { DashCard } from "../DashCard";
import { StatusText } from "../StatusText";

/** Plain-language highlights (ANX-05). Left out when there is nothing to say. */
export function InsightsCard({ insights, className }: { insights: readonly HomeInsight[]; className?: string }) {
  if (insights.length === 0) return null;
  return (
    <DashCard title="Worth a look" className={className} data-testid="dashboard-insights">
      <ul>
        {insights.map((i, n) => (
          <li key={`${i.code}-${n}`} className="flex items-baseline gap-3 border-b border-line py-[11px] text-[13.5px] first:pt-0 last:border-b-0 last:pb-0" data-testid={`insight-${i.code}`}>
            <Link href={`${i.route}/`} className="min-w-0 flex-1 text-ink underline-offset-2 hover:underline">
              {insightText(i)}
            </Link>
            <StatusText tone={i.tone === "GOOD" ? "ok" : i.tone === "WARN" ? "warn" : "muted"}>{i.tone === "GOOD" ? "Good" : i.tone === "WARN" ? "Watch" : "Note"}</StatusText>
          </li>
        ))}
      </ul>
    </DashCard>
  );
}
