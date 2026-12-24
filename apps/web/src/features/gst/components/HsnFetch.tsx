"use client";

import { useQueryClient } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { useState } from "react";
import { Button, Callout, Icon, cn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { hsnGstLookupQuery, taxRateChoicesQuery, useCreateHsnRate, useCreateTaxRate } from "../queries";
import { percentText } from "../utils";

const HSN = /^[0-9]{4}([0-9]{2}){0,2}$/;

type HsnGstLookup = Awaited<ReturnType<ReturnType<typeof hsnGstLookupQuery>["queryFn"]>>;
type Found = { code: string; data: HsnGstLookup; saved: boolean };

/**
 * A field with "Get GST" inside it, looked up from an HSN code. It shows Marunthagam's listed rate (CGST + SGST / IGST) under the field and,
 * for someone who may set up GST and when the business has no rate for the code yet, saves it to GST configuration
 * (tax rate + HSN rate). With several listed rates the first, the general one, is used. A form that has its own Tax
 * rate field passes {@code onPick}: then only the tax rate is created when missing, handed back to select, and the
 * form's Save writes the HSN rate. The button is type="button": this sits inside forms. Pattern: DESIGN_LANGUAGE.md.
 */
export function HsnFetch({ hsn, onPick, children }: { hsn: string; onPick?: (taxRateId: string, validFrom: string) => void; children: ReactNode }) {
  const code = hsn.trim();
  const [found, setFound] = useState<Found | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const qc = useQueryClient();
  const createRate = useCreateTaxRate();
  const createHsn = useCreateHsnRate();
  const permissions = usePermissions();
  const canSave = permissions.has("taxation.settings.manage");
  const shown = found?.code === code ? found : null; // a changed code hides the old answer

  const fetchGst = async () => {
    setError(null);
    setFound(null);
    setBusy(true);
    let data: HsnGstLookup | undefined;
    try {
      const answer = await qc.fetchQuery({ ...hsnGstLookupQuery(code), staleTime: 0 });
      data = answer;
      const best = answer.suggestions?.[0];
      let saved = false;
      if (best && canSave && (onPick || !answer.yourRate)) {
        const from = best.effectiveFrom ?? "";
        // Use the business's own rate of the same percentage if it has one; else add it.
        const rates = await qc.fetchQuery(taxRateChoicesQuery());
        const own = (rates.items ?? []).find((r) => Number(r.rate) === Number(best.rate) && Number(r.cess) === 0 && !r.validTo);
        const taxRate = own ?? (await createRate.mutateAsync({ rate: best.rate ?? "", validFrom: from }));
        const start = taxRate.validFrom && taxRate.validFrom > from ? taxRate.validFrom : from;
        if (onPick) {
          onPick(taxRate.id ?? "", start);
        } else {
          await createHsn.mutateAsync({ hsn: code, taxRateId: taxRate.id ?? "", validFrom: start });
          saved = true;
        }
      }
      setFound({ code, data, saved });
    } catch (e) {
      if (data) setFound({ code, data, saved: false });
      setError(problemMessage(e, data ? "Couldn't save the GST rate." : "Couldn't fetch the GST rate."));
    } finally {
      setBusy(false);
    }
  };

  const [best, ...others] = shown?.data.suggestions ?? [];

  return (
    <div className="flex flex-col gap-1.5">
      <div className={cn("relative", onPick ? "[&>button:first-child]:pr-24" : "[&_input]:pr-24")}>
        {children}
        <Button type="button" variant="ghost" size="sm" className="absolute top-1 right-1 h-7 pointer-coarse:h-8" disabled={!HSN.test(code)} loading={busy} onClick={() => void fetchGst()} data-testid="hsn-fetch">
          Get GST
        </Button>
      </div>
      {error && <Callout tone="critical">{error}</Callout>}
      {shown && !best && !shown.data.yourRate && <Callout tone="warning">This HSN isn&rsquo;t in Marunthagam&rsquo;s pharmacy list. Add its rate under GST configuration.</Callout>}
      {shown && (best || shown.data.yourRate) && (
        <div className="flex items-start gap-1.5 text-[12.5px] text-ink-3" role="status" data-testid="hsn-fetch-result">
          <Icon name="check" className="mt-0.5 size-3.5 shrink-0 text-success" />
          <div className="min-w-0">
            {shown.data.yourRate && !onPick && <p className="text-ink-2">Your saved GST for this HSN: {percentText(shown.data.yourRate)}.</p>}
            {(onPick || !shown.data.yourRate) && best && (
              <>
                <p className="text-ink-2">
                  GST {percentText(best.rate)}: CGST {percentText(best.cgst)} + SGST {percentText(best.sgst)}, IGST {percentText(best.igst)}
                </p>
                <p>{best.appliesTo}.</p>
                {others.map((o) => (
                  <p key={`${o.hsn}-${o.rate}`}>
                    {percentText(o.rate)} instead: {o.appliesTo}.
                  </p>
                ))}
                <p>{shown.saved ? "Saved to GST configuration." : onPick && canSave ? "Selected above. Press Save HSN rate." : "Not saved."} Check it with your accountant.</p>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
