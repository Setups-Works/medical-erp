"use client";

import Link from "next/link";
import { Badge, Button, Callout, Card, Skeleton, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useTrustCentre } from "../queries";

/** /trust (SEC-18): public security overview, VAPT status, DPA template, sub-processors and questionnaire answers. */
export function TrustScreen() {
  const trust = useTrustCentre();
  const t = trust.data;
  return (
    <main className="mx-auto flex w-full max-w-3xl flex-col gap-4 px-4 py-8">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-[22px] font-medium text-ink">Trust centre</h1>
        {t && (
          <Button variant="outline" size="sm" className="print:hidden" onClick={() => window.print()}>
            Print / save as PDF
          </Button>
        )}
      </div>
      <p className="text-[13.5px] text-ink-3">How Marunthagam protects your business&rsquo;s data, and what has not been done yet.</p>
      {trust.isPending && <Skeleton className="h-40" />}
      {trust.isError && <Callout tone="critical">{problemMessage(trust.error, "Couldn't load the trust centre.")}</Callout>}
      {t && (
        <>
          {t.reviewedOn && <p className="text-[12.5px] text-ink-3">{`Reviewed ${formatDate(t.reviewedOn)}`}</p>}
          <Part title="Security overview" items={(t.whitepaper ?? []).map((s) => [s.title, s.text])} />
          <Card className="flex flex-col gap-2 p-4" data-testid="trust-vapt">
            <div className="flex items-center justify-between gap-2">
              <h2 className="text-[15px] font-medium text-ink">Penetration test (VAPT) summary</h2>
              <Badge>{t.vapt?.done ? "Done" : "Not yet done"}</Badge>
            </div>
            <p className="text-[13px] text-ink">
              {t.vapt?.done ? `Tested by ${t.vapt.tester} on ${formatDate(t.vapt.testedOn ?? "")}. ${t.vapt.summary ?? ""}` : "No independent penetration test has been completed yet."}
            </p>
          </Card>
          <Part title="Data processing agreement (template)" items={(t.dpa ?? []).map((s) => [s.title, s.text])} />
          <Part title="Sub-processors" items={(t.subProcessors ?? []).map((s) => [s.name, `${s.purpose} · ${s.location}`])} />
          <Part title="Security questionnaire answers" items={(t.answers ?? []).map((a) => [a.question, a.answer])} />
          <p className="text-[13px] text-ink">
            <Link href="/security/disclosure/" className="underline underline-offset-2">
              Report a security problem
            </Link>
            {t.contactEmail ? ` · ${t.contactEmail}` : ""}
          </p>
        </>
      )}
    </main>
  );
}

function Part({ title, items }: { title: string; items: (string | undefined)[][] }) {
  if (items.length === 0) return null;
  return (
    <Card className="flex flex-col gap-3 p-4">
      <h2 className="text-[15px] font-medium text-ink">{title}</h2>
      {items.map(([heading, text]) => (
        <div key={heading} className="flex flex-col gap-1">
          <h3 className="text-[13.5px] font-medium text-ink">{heading}</h3>
          <p className="text-[13px] text-ink-3">{text}</p>
        </div>
      ))}
    </Card>
  );
}
