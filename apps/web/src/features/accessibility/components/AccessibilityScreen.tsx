"use client";

import { Callout, Skeleton, formatDate } from "@marunthagam/ui";
import { AuthHeading, AuthShell } from "@/features/auth/components/AuthShell";
import { problemMessage } from "@/lib/problem";
import { useAccessibilityStatement } from "../queries";

const CONFORMANCE = {
  FULL: "Marunthagam meets this standard.",
  PARTIAL: "Marunthagam partly meets this standard. The gaps are listed below.",
  NONE: "Marunthagam does not meet this standard yet. The gaps are listed below.",
} as const;

/**
 * The public accessibility statement (PLT-42, /accessibility): the standard Marunthagam aims for, how far it gets today, what is
 * in place, what is not yet, and how to report a barrier. Everything comes from the API (configuration), nothing is
 * claimed in the screen. Read only, no sign-in.
 */
export function AccessibilityScreen() {
  const statement = useAccessibilityStatement();
  const s = statement.data;
  return (
    <AuthShell wide>
      <AuthHeading title="Accessibility statement" description="Everyone who runs a pharmacy should be able to use Marunthagam." />
      {statement.isPending ? (
        <Skeleton className="h-48" aria-busy="true" />
      ) : statement.isError || !s ? (
        <Callout tone="critical" data-testid="accessibility-error">{problemMessage(statement.error, "Couldn't load the statement. Try again in a moment.")}</Callout>
      ) : (
        <div className="flex flex-col gap-6" data-testid="accessibility-statement">
          <Callout tone={s.conformance === "FULL" ? "success" : "warning"}>
            <span data-testid="accessibility-conformance">
              We aim to meet {s.standard} level {s.level}. {CONFORMANCE[s.conformance as keyof typeof CONFORMANCE] ?? ""}{" "}
              {s.independentlyAudited ? "An independent audit has checked it." : "No independent audit has checked it yet."}
            </span>
          </Callout>
          <List id="accessibility-measures" title="What is in place" lines={s.measures ?? []} empty="Nothing is listed yet." />
          <List id="accessibility-limits" title="What is not yet right" lines={s.limitations ?? []} empty="No known gaps are listed." />
          <section aria-labelledby="accessibility-report" className="flex flex-col gap-2">
            <h2 id="accessibility-report" className="text-[15px] font-semibold text-ink">Tell us about a barrier</h2>
            {s.contactEmail ? (
              <>
                <p className="text-[14px] text-ink-2">
                  If something in Marunthagam is hard to use, write to us and say what you were trying to do and what got in the way.
                  {s.responseDays ? ` We aim to answer within ${s.responseDays} days.` : ""}
                </p>
                <p className="text-[14px]">
                  <a href={`mailto:${s.contactEmail}?subject=${encodeURIComponent("Marunthagam accessibility")}`} className="font-medium text-ink underline" data-testid="accessibility-contact">{s.contactEmail}</a>
                </p>
              </>
            ) : (
              <p className="text-[14px] text-ink-2">A contact address for accessibility reports has not been set up yet. Ask your Marunthagam support contact.</p>
            )}
          </section>
          {s.reviewedOn && <p className="text-[13px] text-ink-3" data-testid="accessibility-reviewed">Last reviewed {formatDate(s.reviewedOn)}.</p>}
        </div>
      )}
    </AuthShell>
  );
}

function List({ id, title, lines, empty }: { id: string; title: string; lines: string[]; empty: string }) {
  return (
    <section aria-labelledby={id} className="flex flex-col gap-2">
      <h2 id={id} className="text-[15px] font-semibold text-ink">{title}</h2>
      {lines.length === 0 ? (
        <p className="text-[14px] text-ink-2">{empty}</p>
      ) : (
        <ul className="list-disc space-y-1.5 pl-5 text-[14px] text-ink-2">
          {lines.map((l) => <li key={l}>{l}</li>)}
        </ul>
      )}
    </section>
  );
}
