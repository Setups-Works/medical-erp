"use client";

import type { DrugLeaflet } from "@marunthagam/api-client";
import { Badge, Button, Callout, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDrugReference } from "../queries";

/** The boxed warning first: it is the one part nobody may miss. */
const PARTS: readonly [keyof DrugLeaflet, string][] = [
  ["boxedWarning", "Boxed warning"],
  ["indications", "Used for"],
  ["dosage", "Dosage"],
  ["contraindications", "Not to be used"],
  ["warnings", "Warnings"],
  ["interactions", "Interactions"],
  ["pregnancy", "Pregnancy"],
  ["storage", "Storage"],
];

/**
 * CAT-21: what the US drug label says about each salt of a medicine, for the pharmacist to read. It is reference text, never
 * a rule: the source, its disclaimer and "US label" are always shown with it.
 */
export function DrugReference({ itemId }: { itemId: string }) {
  const found = useDrugReference(itemId);
  if (found.isPending) return <Skeleton className="h-24" />;
  if (found.isError) {
    return (
      <Callout tone="warning" action={<Button size="sm" variant="outline" onClick={() => void found.refetch()}>Try again</Button>}>
        {problemMessage(found.error, "Couldn't load the drug reference.")}
      </Callout>
    );
  }
  const salts = found.data.salts ?? [];
  if (salts.length === 0) return <p className="text-[13px] text-ink-3" data-testid="drug-reference-none">Record this medicine&rsquo;s salts to look them up.</p>;
  if (!found.data.available) return <p className="text-[13px] text-ink-3" data-testid="drug-reference-off">The drug reference isn&rsquo;t available now. Billing is not affected.</p>;
  return (
    <div className="flex flex-col gap-3" data-testid="drug-reference">
      <Callout tone="info">US label, the Indian label may differ. Do not rely on openFDA to make decisions regarding medical care: a pharmacist decides.</Callout>
      {salts.map((s) => (
        <section key={s.salt} aria-label={s.salt} className="flex flex-col gap-1">
          <h3 className="flex flex-wrap items-center gap-2 text-[13.5px] font-medium text-ink">
            {s.salt}
            {s.usName && s.usName.toLowerCase() !== s.salt?.toLowerCase() && <Badge tint="slate">US name: {s.usName}</Badge>}
          </h3>
          {s.leaflet ? (
            PARTS.map(([key, label]) => {
              const text = s.leaflet?.[key];
              return typeof text === "string" && text ? (
                <details key={key} open={key === "boxedWarning"} className="border-t border-line py-1.5 text-[13px]">
                  <summary className={key === "boxedWarning" ? "cursor-pointer font-medium text-critical" : "cursor-pointer text-ink-2"}>{label}</summary>
                  <p className="mt-1 whitespace-pre-line break-words text-ink-2">{text}</p>
                </details>
              ) : null;
            })
          ) : (
            <p className="text-[13px] text-ink-3">No US label was found for this salt.</p>
          )}
        </section>
      ))}
      <p className="text-[12px] text-ink-3" data-testid="drug-reference-source">Source: openFDA, U.S. Food and Drug Administration. The FDA does not endorse this software.</p>
    </div>
  );
}
