"use client";

import { Callout, Skeleton, formatDate } from "@marunthagam/ui";
import { AuthHeading, AuthShell } from "@/features/auth/components/AuthShell";
import { problemMessage } from "@/lib/problem";
import { useDisclosurePolicy } from "../queries";

/**
 * Responsible disclosure (SEC-16, /security/disclosure): how to report a vulnerability, how fast we answer and fix, what
 * may be tested, and the hall of fame. Everything comes from the API (configuration and published credits); the
 * machine-readable twin is /.well-known/security.txt. Read only, no sign-in.
 */
export function DisclosureScreen() {
  const policy = useDisclosurePolicy();
  const p = policy.data;
  return (
    <AuthShell wide>
      <AuthHeading title="Report a security problem" description="If you find a weakness in Marunthagam, tell us. We will thank you and fix it." />
      {policy.isPending ? (
        <Skeleton className="h-48" aria-busy="true" />
      ) : policy.isError || !p ? (
        <Callout tone="critical" data-testid="disclosure-error">{problemMessage(policy.error, "Couldn't load this page. Try again in a moment.")}</Callout>
      ) : (
        <div className="flex flex-col gap-6" data-testid="disclosure">
          <section aria-labelledby="disclosure-contact" className="flex flex-col gap-2">
            <h2 id="disclosure-contact" className="text-[15px] font-semibold text-ink">How to report</h2>
            {p.contactEmail ? (
              <p className="text-[14px] text-ink-2">
                Write to{" "}
                <a href={`mailto:${p.contactEmail}?subject=${encodeURIComponent("Marunthagam security report")}`} className="font-medium text-ink underline" data-testid="disclosure-contact">{p.contactEmail}</a>.
                {p.securityTxtUrl && (
                  <>
                    {" "}The same details are in{" "}
                    <a href="/.well-known/security.txt" className="font-medium text-ink underline" data-testid="disclosure-txt">security.txt</a>.
                  </>
                )}
              </p>
            ) : (
              <p className="text-[14px] text-ink-2" data-testid="disclosure-no-contact">A security contact has not been set up yet. Ask your Marunthagam support contact.</p>
            )}
            <List lines={p.howToReport ?? []} />
          </section>
          <section aria-labelledby="disclosure-times" className="flex flex-col gap-2">
            <h2 id="disclosure-times" className="text-[15px] font-semibold text-ink">How fast we answer</h2>
            <p className="text-[14px] text-ink-2" data-testid="disclosure-times">
              We aim to reply within {p.acknowledgeDays} {p.acknowledgeDays === 1 ? "day" : "days"} and to confirm or reject the report within {p.triageDays} days. After that we aim to fix it within:
            </p>
            <ul className="list-disc space-y-1 pl-5 text-[14px] text-ink-2" data-testid="disclosure-targets">
              {(p.fixTargets ?? []).map((t) => (
                <li key={t.severity}>{t.label}: {t.days} days</li>
              ))}
            </ul>
          </section>
          <section aria-labelledby="disclosure-scope" className="flex flex-col gap-2">
            <h2 id="disclosure-scope" className="text-[15px] font-semibold text-ink">What you may test</h2>
            <List lines={p.scope ?? []} />
            <h3 className="mt-1 text-[14px] font-semibold text-ink">What you may not</h3>
            <List lines={p.outOfScope ?? []} />
          </section>
          {p.safeHarbour && (
            <section aria-labelledby="disclosure-harbour" className="flex flex-col gap-2" data-testid="disclosure-harbour">
              <h2 id="disclosure-harbour" className="text-[15px] font-semibold text-ink">Safe harbour</h2>
              <List lines={p.safeHarbourText ?? []} />
            </section>
          )}
          <section aria-labelledby="hall-of-fame" className="flex flex-col gap-2">
            <h2 id="hall-of-fame" className="text-[15px] font-semibold text-ink">Hall of fame</h2>
            {(p.hallOfFame ?? []).length === 0 ? (
              <p className="text-[14px] text-ink-2" data-testid="disclosure-fame-empty">No one is listed yet. Be the first to help.</p>
            ) : (
              <ul className="flex flex-col gap-2" data-testid="disclosure-fame">
                {(p.hallOfFame ?? []).map((h) => (
                  <li key={`${h.reporterName}-${h.title}`} className="text-[14px] text-ink-2">
                    {h.reporterLink ? <a href={h.reporterLink} rel="noopener noreferrer" className="font-medium text-ink underline">{h.reporterName}</a> : <span className="font-medium text-ink">{h.reporterName}</span>}
                    {` · ${h.title} · fixed ${formatDate(h.fixedOn)}`}
                  </li>
                ))}
              </ul>
            )}
          </section>
        </div>
      )}
    </AuthShell>
  );
}

function List({ lines }: { lines: string[] }) {
  if (lines.length === 0) return null;
  return (
    <ul className="list-disc space-y-1.5 pl-5 text-[14px] text-ink-2">
      {lines.map((l) => <li key={l}>{l}</li>)}
    </ul>
  );
}
