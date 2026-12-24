"use client";

import type { TaxRatePreset } from "@marunthagam/api-client";
import { Button, formatDate } from "@marunthagam/ui";
import { useTaxRateChoices, useTaxRatePresets } from "../queries";
import { percentText } from "../utils";

/**
 * One-press medicine GST rates: fills the form, the person still saves. A rate already running with no end date is
 * marked "Added". If the presets can't load, the form below still works, so nothing is shown.
 */
export function TaxRatePresets({ selected, onPick }: { selected: string; onPick: (preset: TaxRatePreset) => void }) {
  const presets = useTaxRatePresets().data?.items ?? [];
  const saved = useTaxRateChoices().data?.items ?? [];
  const source = presets[0];
  if (!source) return null;
  return (
    <fieldset className="flex flex-col gap-2" data-testid="tax-rate-presets">
      <legend className="mb-2 text-[13px] font-medium text-ink">Pick a common medicine rate</legend>
      {presets.map((p) => {
        const added = saved.some((r) => r.rate === p.rate && r.cess === p.cess && !r.validTo);
        return (
          <Button
            key={p.code}
            type="button"
            variant="outline"
            disabled={added}
            aria-pressed={selected === p.rate}
            className="h-auto w-full justify-start gap-3 whitespace-normal py-2 text-left aria-pressed:border-ink"
            onClick={() => onPick(p)}
          >
            <span className="w-16 shrink-0 font-mono text-[14px] font-medium">{percentText(p.rate)}</span>
            <span className="flex min-w-0 flex-1 flex-col">
              <span className="text-[13px] font-medium">{p.label}</span>
              <span className="text-[12px] font-normal text-ink-3">{p.note}</span>
            </span>
            {added && <span className="shrink-0 text-[12px] text-ink-3">Added</span>}
          </Button>
        );
      })}
      <p className="text-[12px] text-ink-3">
        From {formatDate(source.validFrom)}, as announced by the{" "}
        <a href={source.sourceUrl} target="_blank" rel="noreferrer" className="underline">
          GST Council
        </a>
        . Check with your accountant before saving.
      </p>
    </fieldset>
  );
}
