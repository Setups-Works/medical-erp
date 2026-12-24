"use client";

import Link from "next/link";
import { useState } from "react";
import type { ItemDetail, ItemSummary } from "@marunthagam/api-client";
import { itemMergeForm } from "@marunthagam/validation";
import { Badge, Button, Callout, Card, ConfirmDialog, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useItem, useMergeItems } from "../queries";
import { compareRows, fieldWords, itemHref, mergeMismatches, mergeProblem, type MergeProblem } from "../utils";
import { MedicinePicker } from "./MedicinePicker";

type Done = { keepId: string; keepName: string; mergedName: string };

const RULES = [
  "You choose the medicine to keep and the duplicate to merge away. Both must be active.",
  "Their manufacturer, dosage form and schedule must be the same.",
  "The duplicate becomes inactive and records which medicine it was merged into. Nothing is copied to the medicine you keep.",
  "A merge cannot be undone.",
  "Stock, price, purchase and sales history will move to the kept medicine once those parts of Marunthagam exist.",
];

/**
 * Item merge (/masters/items/merge, CAT-11): pick the medicine to keep and the duplicate to merge away, compare them
 * side by side, confirm. The rules (same manufacturer, dosage form and schedule; both active; final) are builder's
 * choice, to be confirmed by the BA (Prakalya). The comparison warns early, the API stays the authority and its answers
 * (422 per differing field, 409 stale version) show against the rows. Needs catalog.item.merge. Merge is never optimistic.
 */
export function ItemMergeScreen() {
  const permissions = usePermissions();
  const [keep, setKeep] = useState<ItemSummary | null>(null);
  const [dup, setDup] = useState<ItemSummary | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [problem, setProblem] = useState<MergeProblem | null>(null);
  const [done, setDone] = useState<Done | null>(null);
  const merge = useMergeItems();
  const keepItem = useItem(keep?.id ?? "");
  const dupItem = useItem(dup?.id ?? "");

  const header = <PageHeader eyebrow={<Link href="/masters/items/" className="hover:text-ink">Medicines</Link>} title="Merge duplicate medicines" description="Fold a duplicate medicine into the one you keep." className="mb-0" />;

  if (!permissions.isPending && !permissions.isError && !permissions.has("catalog.item.merge")) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <div data-testid="merge-denied">
          <Callout tone="warning">You don’t have permission to merge medicines. Ask the business owner if you need it.</Callout>
        </div>
      </div>
    );
  }

  const reset = () => {
    setKeep(null);
    setDup(null);
    setProblem(null);
    setDone(null);
    setConfirming(false);
    merge.reset();
  };
  const clearProblem = () => {
    if (problem) setProblem(null);
  };

  if (done) {
    return (
      <div className="flex flex-col gap-4" data-testid="item-merge">
        {header}
        <div data-testid="merge-success">
        <Callout
          tone="success"
          action={
            <Button variant="outline" size="sm" onClick={reset} data-testid="merge-another">
              Merge another
            </Button>
          }
        >
          Merged <strong className="font-medium">{done.mergedName}</strong> into <strong className="font-medium">{done.keepName}</strong>.{" "}
          <Link href={itemHref(done.keepId)} className="underline underline-offset-2" data-testid="merge-success-link">
            Open {done.keepName}
          </Link>
        </Callout>
        </div>
      </div>
    );
  }

  const ready = keepItem.data && dupItem.data ? { keep: keepItem.data, dup: dupItem.data } : null;
  const loadFailed = keepItem.isError || dupItem.isError;
  const mismatches = ready ? mergeMismatches(ready.keep, ready.dup) : [];

  const submit = () => {
    if (!ready) return;
    const parsed = itemMergeForm.safeParse({ keepId: ready.keep.id, mergeId: ready.dup.id, keepVersion: ready.keep.version, mergeVersion: ready.dup.version });
    if (!parsed.success) {
      setConfirming(false);
      setProblem({ message: parsed.error.issues[0]?.message ?? "Choose the two medicines again.", fields: {}, reload: false, denied: false });
      return;
    }
    merge.mutate(parsed.data, {
      onSuccess: (r) => {
        setConfirming(false);
        setDone({ keepId: r.item?.id ?? ready.keep.id ?? "", keepName: r.item?.name ?? ready.keep.name ?? "", mergedName: ready.dup.name ?? "" });
      },
      onError: (e) => {
        setConfirming(false);
        setProblem(mergeProblem(e));
      },
    });
  };

  const reload = () => {
    setProblem(null);
    void Promise.all([keepItem.refetch(), dupItem.refetch()]);
  };

  return (
    <div className="flex flex-col gap-6" data-testid="item-merge">
      {header}
      <Card className="flex flex-col gap-2" data-testid="merge-rules">
        <h2 className="text-[13.5px] font-medium text-ink">How merging works</h2>
        <ul className="flex list-disc flex-col gap-1 pl-5 text-[13px] text-ink-2">
          {RULES.map((r) => (
            <li key={r}>{r}</li>
          ))}
        </ul>
      </Card>

      <div className="grid gap-4 md:grid-cols-2">
        <MedicinePicker
          label="Medicine to keep"
          hint="The one that stays. Search by name, salt or code."
          testId="pick-keep"
          chosen={keep}
          otherId={dup?.id}
          onChoose={(i) => {
            setKeep(i);
            clearProblem();
          }}
          onClear={() => {
            setKeep(null);
            clearProblem();
          }}
        />
        <MedicinePicker
          label="Duplicate to merge away"
          hint="It becomes inactive. Search by name, salt or code."
          testId="pick-dup"
          chosen={dup}
          otherId={keep?.id}
          onChoose={(i) => {
            setDup(i);
            clearProblem();
          }}
          onClear={() => {
            setDup(null);
            clearProblem();
          }}
        />
      </div>

      {problem && (
        <div data-testid="merge-error">
        <Callout
          tone="critical"
          title="Couldn’t merge the medicines."
          action={
            problem.reload && (
              <Button variant="outline" size="sm" onClick={reload} data-testid="merge-reload">
                Reload
              </Button>
            )
          }
        >
          {problem.message}
        </Callout>
        </div>
      )}

      {keep && dup && loadFailed ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([keepItem.refetch(), dupItem.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(keepItem.error ?? dupItem.error, "Couldn’t load the medicines.")}
        </Callout>
      ) : keep && dup && !ready ? (
        <div aria-busy="true" aria-label="Loading"><Skeleton className="h-64" /></div>
      ) : ready ? (
        <>
          {mismatches.length > 0 && (
            <div data-testid="merge-mismatch">
            <Callout tone="warning">
              These medicines differ in {fieldWords(mismatches)}. Only medicines with the same manufacturer, dosage form and schedule can be merged. Fix the details on Edit medicine, or choose another medicine.
            </Callout>
            </div>
          )}
          <Comparison keep={ready.keep} dup={ready.dup} serverNotes={problem?.fields ?? {}} />
          <div className="flex flex-wrap items-center gap-3">
            <Button onClick={() => setConfirming(true)} data-testid="merge-submit">
              Merge
            </Button>
            <p className="text-[12.5px] text-ink-3">You will be asked to confirm. A merge cannot be undone.</p>
          </div>
        </>
      ) : (
        <p className="text-[13px] text-ink-3">Choose both medicines to compare them.</p>
      )}

      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        tone="destructive"
        title="Merge these medicines?"
        description={
          <span data-testid="merge-confirm-text">
            <strong className="font-medium text-ink">{dup?.name}</strong> will be merged into <strong className="font-medium text-ink">{keep?.name}</strong>. {dup?.name} becomes inactive and can no longer be edited. This cannot be undone.
          </span>
        }
        confirmLabel="Merge medicines"
        pending={merge.isPending}
        onConfirm={submit}
      />
    </div>
  );
}

function Comparison({ keep, dup, serverNotes }: { keep: ItemDetail; dup: ItemDetail; serverNotes: Partial<Record<string, string>> }) {
  const rows = compareRows(keep, dup);
  return (
    <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      <table className="w-full table-fixed border-collapse text-left" data-testid="merge-compare">
        <caption className="sr-only">The two medicines side by side. Manufacturer, dosage form and schedule must match.</caption>
        <thead>
          <tr className="border-b border-line bg-side text-[12.5px] font-medium text-ink-3">
            <th scope="col" className="w-[28%] px-3 py-2 font-medium sm:px-4">
              Detail
            </th>
            <th scope="col" className="px-3 py-2 font-medium sm:px-4">
              Keep
            </th>
            <th scope="col" className="px-3 py-2 font-medium sm:px-4">
              Merge away
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((r) => {
            const note = r.matchField ? serverNotes[r.matchField] : undefined;
            const differs = r.differs || Boolean(note);
            return (
              <tr key={r.key} data-testid={`row-${r.key}`} data-differs={differs ? "true" : undefined}>
                <th scope="row" className="px-3 py-2 align-top text-[12.5px] font-normal text-ink-3 sm:px-4">
                  {r.label}
                  {r.mustMatch && <span className="block text-[11.5px] text-ink-4">Must match</span>}
                </th>
                <td className="break-words px-3 py-2 align-top text-[13px] text-ink sm:px-4">{r.keep}</td>
                <td className="break-words px-3 py-2 align-top text-[13px] text-ink sm:px-4">
                  {r.merge}
                  {r.mustMatch && (
                    <span className="mt-1 flex flex-wrap items-center gap-1.5">
                      {differs ? <Badge tint="amber">Differs</Badge> : <Badge tint="green">Matches</Badge>}
                      {note && <span className="text-[12px] text-critical">{note}</span>}
                    </span>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
