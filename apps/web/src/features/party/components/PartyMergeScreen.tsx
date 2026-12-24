"use client";

import Link from "next/link";
import { useState } from "react";
import type { PartyMergeCandidate, PartyMergePreview, PartyMergeResult } from "@marunthagam/api-client";
import { partyMergeForm } from "@marunthagam/validation";
import { Badge, Button, Callout, Card, Checkbox, ConfirmDialog, PageHeader, Segmented, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useMergeParties, usePartyMergePreview } from "../mergeQueries";
import { MERGE_KINDS, canMerge, kindWord, linkNote, mergeProblem, partyLabel, survivorHref, type MergeKind, type MergeProblem } from "../mergeUtils";
import { PartyMergePicker } from "./PartyMergePicker";

type Done = { result: PartyMergeResult; mergedLabel: string };

const RULES = [
  "You choose the party to keep and the duplicate to merge into it. Both must be the same kind (supplier, customer or retailer) and active.",
  "The survivor keeps its own details. Nothing is copied from the duplicate.",
  "Documents, payments and prices of the duplicate move to the party you keep. Contacts, addresses, the bank account and health notes stay on the retired record.",
  "The duplicate becomes inactive and records which party it was merged into.",
  "A merge cannot be undone.",
];

const GSTIN_TICK = "These are the same business; keep the survivor’s GSTIN";

/**
 * Party merge (/masters/parties/merge, PTY-31): choose a kind, pick the party to keep and the duplicate to merge away,
 * compare them and their linked records, confirm. Only the owner may (party.record.merge). The API decides everything
 * (same kind, active, not merged before, GSTIN confirmation, supplier-invoice clashes); the screen shows its answers in
 * words. The two-box flow, the confirmation and the keyboard behaviour follow the item merge page. Never optimistic.
 */
export function PartyMergeScreen() {
  const permissions = usePermissions();
  const [kind, setKind] = useState<MergeKind>("SUPPLIER");
  const [keep, setKeep] = useState<PartyMergeCandidate | null>(null);
  const [dup, setDup] = useState<PartyMergeCandidate | null>(null);
  const [gstinTick, setGstinTick] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [problem, setProblem] = useState<MergeProblem | null>(null);
  const [done, setDone] = useState<Done | null>(null);
  const merge = useMergeParties();
  const preview = usePartyMergePreview(keep?.id ?? "", dup?.id ?? "");

  const header = <PageHeader eyebrow={<Link href="/masters/suppliers/" className="hover:text-ink">Masters</Link>} title="Merge duplicate parties" description="Fold a duplicate supplier, customer or retailer into the one you keep." className="mb-0" />;

  if (!permissions.isPending && !permissions.isError && !permissions.has("party.record.merge")) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <div data-testid="merge-denied">
          <Callout tone="warning">You don’t have permission to merge parties. Ask the business owner if you need it.</Callout>
        </div>
      </div>
    );
  }

  const clearPicks = () => {
    setKeep(null);
    setDup(null);
    setGstinTick(false);
    setProblem(null);
  };
  const reset = () => {
    clearPicks();
    setDone(null);
    setConfirming(false);
    merge.reset();
  };
  const changed = () => {
    setGstinTick(false);
    if (problem) setProblem(null);
  };

  if (done) {
    const survivor = done.result.survivor;
    const moved = (done.result.moved ?? []).filter((m) => (m.count ?? 0) > 0);
    return (
      <div className="flex flex-col gap-4" data-testid="party-merge">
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
            Merged <strong className="font-medium">{done.mergedLabel}</strong> into <strong className="font-medium">{partyLabel(survivor ?? {})}</strong>.{" "}
            {survivor?.id && (
              <Link href={survivorHref(done.result.kind, survivor.id)} className="underline underline-offset-2" data-testid="merge-success-link">
                Open {survivor.name}
              </Link>
            )}
          </Callout>
        </div>
        <Card className="flex flex-col gap-2" data-testid="merge-moved">
          <h2 className="text-[13.5px] font-medium text-ink">What moved</h2>
          {moved.length === 0 ? (
            <p className="text-[13px] text-ink-3">No linked records needed to move.</p>
          ) : (
            <ul className="flex flex-col gap-1 text-[13px] text-ink-2">
              {moved.map((m) => (
                <li key={m.key} className="flex justify-between gap-3" data-testid={`moved-${m.key}`}>
                  <span>{m.label}</span>
                  <span className="tabular-nums text-ink">{m.count}</span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    );
  }

  const pair = keep && dup;
  const ready: PartyMergePreview | null = pair && preview.data ? preview.data : null;
  const previewProblem = preview.isError ? mergeProblem(preview.error) : null;
  const needsTick = Boolean(ready?.gstinDiffers);

  const submit = () => {
    if (!keep || !dup || !ready) return;
    const parsed = partyMergeForm.safeParse({
      keepId: ready.keep?.id,
      mergeId: ready.merge?.id,
      keepVersion: ready.keep?.version,
      mergeVersion: ready.merge?.version,
      ...(needsTick && gstinTick ? { confirmGstinDiffers: true } : {}),
    });
    if (!parsed.success) {
      setConfirming(false);
      setProblem({ message: parsed.error.issues[0]?.message ?? "Choose the two parties again.", reload: false, denied: false, needsGstin: false });
      return;
    }
    const mergedLabel = partyLabel(dup);
    merge.mutate(parsed.data, {
      onSuccess: (result) => {
        setConfirming(false);
        setDone({ result, mergedLabel });
      },
      onError: (e) => {
        setConfirming(false);
        setProblem(mergeProblem(e));
      },
    });
  };

  const reload = () => {
    setProblem(null);
    void preview.refetch();
  };

  return (
    <div className="flex flex-col gap-6" data-testid="party-merge">
      {header}
      <Card className="flex flex-col gap-2" data-testid="merge-rules">
        <h2 className="text-[13.5px] font-medium text-ink">How merging works</h2>
        <ul className="flex list-disc flex-col gap-1 pl-5 text-[13px] text-ink-2">
          {RULES.map((r) => (
            <li key={r}>{r}</li>
          ))}
        </ul>
      </Card>

      <div className="flex flex-col gap-1.5">
        <span id="merge-kind-label" className="text-[13px] font-medium text-ink">
          Kind of party
        </span>
        <Segmented
          aria-labelledby="merge-kind-label"
          value={kind}
          onValueChange={(v) => {
            if (v !== kind) {
              setKind(v as MergeKind);
              clearPicks();
            }
          }}
          options={MERGE_KINDS.map((k) => ({ value: k.kind, label: k.label }))}
          data-testid="merge-kind"
        />
        <p className="text-[12.5px] text-ink-3">Two parties of the same kind only. Changing the kind clears your choices.</p>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        <PartyMergePicker
          label="Keep this one"
          hint={`The ${kindWord(kind)} that stays. Search by name, code, GSTIN or phone.`}
          testId="pick-keep"
          kind={kind}
          chosen={keep}
          otherId={dup?.id}
          onChoose={(p) => {
            setKeep(p);
            changed();
          }}
          onClear={() => {
            setKeep(null);
            changed();
          }}
        />
        <PartyMergePicker
          label="Merge into it and retire it"
          hint="It becomes inactive. Search by name, code, GSTIN or phone."
          testId="pick-dup"
          kind={kind}
          chosen={dup}
          otherId={keep?.id}
          onChoose={(p) => {
            setDup(p);
            changed();
          }}
          onClear={() => {
            setDup(null);
            changed();
          }}
        />
      </div>

      {problem && (
        <div data-testid="merge-error">
          <Callout
            tone="critical"
            title="Couldn’t merge the parties."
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

      {pair && preview.isError ? (
        <div data-testid="merge-preview-error">
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void preview.refetch()}>
                Try again
              </Button>
            }
          >
            {previewProblem?.message}
          </Callout>
        </div>
      ) : pair && !ready ? (
        <div aria-busy="true" aria-label="Loading">
          <Skeleton className="h-64" />
        </div>
      ) : ready ? (
        <>
          {ready.gstinDiffers && (
            <div data-testid="merge-gstin-warning" className="flex flex-col gap-3">
              <Callout tone="warning" title="The two GSTINs differ">
                {partyLabel(ready.keep ?? {})} has {ready.keep?.gstin ?? "no GSTIN"} and {partyLabel(ready.merge ?? {})} has {ready.merge?.gstin ?? "no GSTIN"}. Merge only if they are the same business. The survivor’s GSTIN is kept.
              </Callout>
              <label className="flex items-start gap-2 text-[13px] text-ink">
                <Checkbox className="mt-0.5" checked={gstinTick} onChange={(e) => setGstinTick(e.target.checked)} data-testid="merge-gstin-confirm" />
                <span>{GSTIN_TICK}</span>
              </label>
            </div>
          )}
          <Comparison preview={ready} />
          <LinkedRecords preview={ready} />
          <div className="flex flex-wrap items-center gap-3">
            <Button onClick={() => setConfirming(true)} disabled={!canMerge(ready, gstinTick)} data-testid="merge-submit">
              Merge
            </Button>
            <p className="text-[12.5px] text-ink-3">You will be asked to confirm. A merge cannot be undone.</p>
          </div>
        </>
      ) : (
        <p className="text-[13px] text-ink-3">Choose both parties to compare them.</p>
      )}

      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        tone="destructive"
        title="Merge these parties?"
        description={
          <span data-testid="merge-confirm-text">
            <strong className="font-medium text-ink">{dup ? partyLabel(dup) : ""}</strong> will be merged into <strong className="font-medium text-ink">{keep ? partyLabel(keep) : ""}</strong>. {dup?.name} becomes inactive and can no longer be changed. This cannot be undone.
          </span>
        }
        confirmLabel="Merge parties"
        pending={merge.isPending}
        onConfirm={submit}
      />
    </div>
  );
}

const TABLE = "overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]";
const TH = "px-3 py-2 font-medium sm:px-4";

function Comparison({ preview }: { preview: PartyMergePreview }) {
  return (
    <div className={TABLE}>
      <table className="w-full table-fixed border-collapse text-left" data-testid="merge-compare">
        <caption className="sr-only">The two parties side by side. Rows marked Differs have different values.</caption>
        <thead>
          <tr className="border-b border-line bg-side text-[12.5px] font-medium text-ink-3">
            <th scope="col" className={`w-[28%] ${TH}`}>
              Detail
            </th>
            <th scope="col" className={TH}>
              Keep
            </th>
            <th scope="col" className={TH}>
              Merge away
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {(preview.fields ?? []).map((f) => (
            <tr key={f.key} data-testid={`row-${f.key}`} data-differs={f.differs ? "true" : undefined} className={f.differs ? "bg-sunken" : undefined}>
              <th scope="row" className="px-3 py-2 align-top text-[12.5px] font-normal text-ink-3 sm:px-4">
                {f.label}
              </th>
              <td className="break-words px-3 py-2 align-top text-[13px] text-ink sm:px-4">{f.keepValue || "—"}</td>
              <td className="break-words px-3 py-2 align-top text-[13px] text-ink sm:px-4">
                {f.mergeValue || "—"}
                {f.differs && (
                  <span className="mt-1 flex">
                    <Badge tint="amber">Differs</Badge>
                  </span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function LinkedRecords({ preview }: { preview: PartyMergePreview }) {
  const links = preview.links ?? [];
  if (links.length === 0) return null;
  return (
    <div className={TABLE}>
      <table className="w-full table-fixed border-collapse text-left" data-testid="merge-links">
        <caption className="sr-only">Records linked to each party and what happens to them.</caption>
        <thead>
          <tr className="border-b border-line bg-side text-[12.5px] font-medium text-ink-3">
            <th scope="col" className={`w-[40%] ${TH}`}>
              Linked records
            </th>
            <th scope="col" className={TH}>
              Merge away
            </th>
            <th scope="col" className={TH}>
              Keep
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {links.map((l) => (
            <tr key={l.key} data-testid={`link-${l.key}`} data-moves={l.moves ? "true" : "false"}>
              <th scope="row" className="break-words px-3 py-2 align-top text-[13px] font-normal text-ink sm:px-4">
                {l.label}
                <span className="block text-[11.5px] text-ink-4" data-testid={`link-${l.key}-note`}>
                  {linkNote(l)}
                </span>
              </th>
              <td className="px-3 py-2 align-top text-[13px] tabular-nums text-ink sm:px-4">{l.mergeCount ?? 0}</td>
              <td className="px-3 py-2 align-top text-[13px] tabular-nums text-ink sm:px-4">{l.keepCount ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
