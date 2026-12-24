"use client";

import type { SecurityCentre } from "@marunthagam/api-client";
import { Badge, Card } from "@marunthagam/ui";
import { LEVEL_TEXT, LEVEL_TINT } from "../utils";

/** The score out of 100, the checks behind it and the actions that would raise it (most valuable first). */
export function ScorePanel({ centre }: { centre: SecurityCentre }) {
  return (
    <Card className="flex flex-col gap-4 p-4" data-testid="security-score">
      <div className="flex flex-wrap items-center gap-4">
        <p className="font-display text-[40px] leading-none font-semibold tabular-nums text-ink" data-testid="score-value">{centre.score}<span className="text-[16px] font-normal text-ink-3"> / 100</span></p>
        <Badge tint={LEVEL_TINT[centre.level ?? "POOR"]}>{LEVEL_TEXT[centre.level ?? "POOR"]}</Badge>
      </div>
      {(centre.recommendations ?? []).length > 0 && (
        <div data-testid="security-recommendations">
          <h2 className="mb-1 text-[13px] font-medium text-ink">Do next</h2>
          <ol className="list-decimal pl-5 text-[13.5px] text-ink-2">{(centre.recommendations ?? []).map((r) => <li key={r}>{r}</li>)}</ol>
        </div>
      )}
      <ul className="grid gap-2 sm:grid-cols-2" aria-label="Checks">
        {(centre.checks ?? []).map((c) => (
          <li key={c.code} className="flex items-start gap-2 text-[13.5px]" data-testid={`check-${c.code}`}>
            <Badge tint={c.passed ? "green" : "amber"}>{c.passed ? "Yes" : "No"}</Badge>
            <span className="text-ink-2">{c.label}<span className="block text-[12px] text-ink-3">{c.detail}</span></span>
          </li>
        ))}
      </ul>
    </Card>
  );
}
