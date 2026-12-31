"use client";

/** What the business knows about a customer or supplier, as a small grid under their name. */
export function PartyFacts({ facts, "data-testid": testId }: { facts: [label: string, value: React.ReactNode][]; "data-testid"?: string }) {
  return (
    <dl className="mt-1 grid grid-cols-2 gap-x-6 gap-y-2 rounded-ctl bg-side px-3 py-2.5 text-[13px] sm:grid-cols-4" data-testid={testId}>
      {facts.map(([label, value]) => (
        <div key={label} className="min-w-0">
          <dt className="text-[12px] text-ink-3">{label}</dt>
          <dd className="break-words text-ink">{value}</dd>
        </div>
      ))}
    </dl>
  );
}
