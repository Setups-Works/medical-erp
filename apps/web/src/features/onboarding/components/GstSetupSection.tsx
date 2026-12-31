"use client";

import Link from "next/link";
import { useState } from "react";
import { Button, Callout, Checkbox, Skeleton, formatDate } from "@marunthagam/ui";
import { useCreateTaxRate, useGstRegistrations, useTaxRateChoices, useTaxRatePresets } from "@/features/gst/queries";
import { percentText, stateText } from "@/features/gst/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";

/** GST on the set-up wizard (GST-09): the registration entered earlier and the common medicine rates to tick. */
export function GstSetupSection() {
  const permissions = usePermissions();
  if (!permissions.has("taxation.settings.manage")) return null;
  return <GstSetup />;
}

function GstSetup() {
  const registrations = useGstRegistrations();
  const presets = useTaxRatePresets();
  const saved = useTaxRateChoices();
  const create = useCreateTaxRate();
  const [chosen, setChosen] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const loadError = registrations.error ?? presets.error ?? saved.error;
  const list = presets.data?.items ?? [];
  const added = (rate?: string, cess?: string) => (saved.data?.items ?? []).some((r) => r.rate === rate && r.cess === cess && !r.validTo);
  const picked = list.filter((p) => chosen.includes(p.code ?? "") && !added(p.rate, p.cess));

  // Nothing is ticked for the person: Marunthagam saves only the rates they choose.
  const save = async () => {
    setBusy(true);
    setError(null);
    const failed: string[] = [];
    for (const p of picked) {
      try {
        await create.mutateAsync({ rate: p.rate ?? "", cess: p.cess, validFrom: p.validFrom ?? "" });
      } catch (e) {
        failed.push(`${percentText(p.rate)}: ${problemMessage(e, "Couldn't save this rate.")}`);
      }
    }
    setBusy(false);
    setChosen([]);
    if (failed.length > 0) setError(failed.join(" "));
  };

  return (
    <section className="flex flex-col gap-3 border-t border-line pt-6" data-testid="onboarding-gst">
      <div>
        <h2 className="text-[14px] font-medium text-ink">GST</h2>
        <p className="text-[12.5px] text-ink-3">
          Tick the tax rates you sell at. HSN codes and rate history are in{" "}
          <Link href="/gst/settings/" className="underline underline-offset-2 hover:text-ink">GST configuration</Link>.
        </p>
      </div>
      {loadError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void Promise.all([registrations.refetch(), presets.refetch(), saved.refetch()])}>Try again</Button>}>
          {problemMessage(loadError, "Couldn't load the GST settings.")}
        </Callout>
      ) : registrations.isPending || presets.isPending || saved.isPending ? (
        <Skeleton className="h-24" />
      ) : (
        <>
          {error && <Callout tone="critical">{error}</Callout>}
          <ul className="flex flex-col gap-1 text-[13px] text-ink-2">
            {(registrations.data?.items ?? []).map((r) => (
              <li key={r.id ?? r.gstin}>
                <span className="font-mono text-ink">{r.gstin}</span> · {r.registrationTypeLabel ?? r.registrationType} · {stateText(r)}
              </li>
            ))}
            {(registrations.data?.items ?? []).length === 0 && <li>No GST registration. Add your GSTIN in the Company &amp; GST step if you have one.</li>}
          </ul>
          <div className="flex flex-col">
            {list.map((p) => {
              const done = added(p.rate, p.cess);
              const code = p.code ?? "";
              return (
                <label key={code} className="flex min-h-8 cursor-pointer items-start gap-2 py-1.5 text-[13.5px] text-ink pointer-coarse:min-h-10">
                  <Checkbox
                    className="mt-0.5"
                    checked={done || chosen.includes(code)}
                    disabled={done || busy}
                    onChange={(e) => setChosen((c) => (e.target.checked ? [...c, code] : c.filter((x) => x !== code)))}
                  />
                  <span className="w-16 shrink-0 font-mono font-medium">{percentText(p.rate)}</span>
                  <span className="flex min-w-0 flex-col">
                    <span>{p.label}{done && <span className="text-ink-3"> · Added</span>}</span>
                    <span className="text-[12px] text-ink-3">{p.note}</span>
                  </span>
                </label>
              );
            })}
          </div>
          {list[0] && (
            <p className="text-[12px] text-ink-3">
              From {formatDate(list[0].validFrom)}, as announced by the{" "}
              <a href={list[0].sourceUrl} target="_blank" rel="noreferrer" className="underline">GST Council</a>. Check with your accountant before saving.
            </p>
          )}
          <Button type="button" variant="outline" className="self-start" loading={busy} disabled={picked.length === 0} onClick={() => void save()} data-testid="save-gst-rates">
            Add selected rates
          </Button>
        </>
      )}
    </section>
  );
}
