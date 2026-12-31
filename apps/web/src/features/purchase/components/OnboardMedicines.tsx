"use client";

import { useState } from "react";
import type { ItemProposal } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useItemProposalHome, useProposeItems } from "../onboardQueries";
import { chunks, linesForAi } from "../onboardUtils";
import { ImportCodeRow, type Chosen } from "./ImportCodeRow";
import { NewMedicineForm } from "./NewMedicineForm";

export type OnboardProps = {
  codes: readonly { key: string; code: string; name: string; row: number }[];
  table: string[][];
  columns: Record<string, string>;
  chosen: Record<string, Chosen>;
  onChoose: (key: string, c: Chosen | undefined) => void;
};

/** The medicines step of the bill wizard on /masters/items/ai-onboard (MKT-09): match each code, or add it as a new medicine, with the AI's reading when it is on. */
export function OnboardMedicines({ codes, table, columns, chosen, onChoose }: OnboardProps) {
  const home = useItemProposalHome(true).data;
  const propose = useProposeItems();
  const [proposals, setProposals] = useState<Record<number, ItemProposal>>({});
  const [asked, setAsked] = useState<ReadonlySet<number>>(new Set());
  const [open, setOpen] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reading, setReading] = useState(false);
  const ready = Boolean(home?.enabled && home.providerReady);
  const waiting = codes.filter((c) => !chosen[c.key] && !asked.has(c.row));

  const read = async () => {
    setError(null);
    setReading(true);
    try {
      // A few lines at a time; what was read stays when a later part fails.
      for (const part of chunks(waiting, home?.linesPerQuestion ?? 1)) {
        const found = await propose.mutateAsync(linesForAi(table, columns, part.map((c) => c.row)));
        setProposals((now) => ({ ...now, ...Object.fromEntries((found.items ?? []).map((p) => [p.row ?? 0, p])) }));
        setAsked((now) => new Set([...now, ...part.map((c) => c.row)]));
      }
    } catch (e) {
      setError(problemMessage(e, "The AI couldn't read the lines. Try again, or add the medicines by hand."));
    } finally {
      setReading(false);
    }
  };

  return (
    <div className="flex flex-col gap-3">
      {ready && (
        <div className="flex flex-wrap items-center gap-3">
          <Button type="button" variant="outline" disabled={waiting.length === 0} loading={reading} onClick={() => void read()} data-testid="onboard-read">{waiting.length === 0 ? "All lines read" : `Read ${waiting.length} with AI`}</Button>
          <span className="text-[12.5px] text-ink-3">Batch, expiry, quantity and price columns are not sent.</span>
        </div>
      )}
      {error && <Callout tone="critical" data-testid="onboard-read-error">{error}</Callout>}
      <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        {codes.map((c, i) => {
          const proposal = proposals[c.row];
          return (
            <ImportCodeRow key={c.key} code={c.code} name={c.name} index={i} chosen={chosen[c.key]} onChoose={(v) => onChoose(c.key, v)}>
              {open === c.key ? (
                <NewMedicineForm printedName={c.name} proposal={proposal} onCancel={() => setOpen(null)} onAdded={(v) => { setOpen(null); onChoose(c.key, v); }} />
              ) : (
                <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
                  <Button type="button" variant="outline" size="sm" onClick={() => setOpen(c.key)} data-testid={`onboard-new-${i}`}>Add as a new medicine</Button>
                  {proposal && <><Badge tint="blue">AI reading</Badge><span data-testid={`onboard-proposal-${i}`}>{[proposal.name, proposal.composition, proposal.manufacturer].filter(Boolean).join(" · ")}</span></>}
                  {!proposal && asked.has(c.row) && <span>The AI couldn&rsquo;t read this line. Fill it in by hand.</span>}
                </div>
              )}
            </ImportCodeRow>
          );
        })}
      </ul>
    </div>
  );
}
