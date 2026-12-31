import { Callout, Icon } from "@marunthagam/ui";
import { fieldLabel, medicineCount, sampleKeys, shownValue, type BulkPreview } from "../bulk";

/**
 * What a preview says: how many medicines change and how many already hold the values, whether another owner must
 * approve, and a sample of the first rows as before and after. Nothing has been written at this point.
 */
export function BulkPreviewPanel({ preview }: { preview: BulkPreview }) {
  const affected = preview.affectedCount ?? 0;
  const unchanged = preview.unchangedCount ?? 0;
  const sample = preview.sample ?? [];
  return (
    <div className="flex flex-col gap-3" data-testid="bulk-preview">
      <p className="text-[14px] text-ink" data-testid="bulk-summary">
        <span className="font-medium">{medicineCount(affected)} will change</span>
        {unchanged > 0 && <span className="text-ink-3">, {unchanged} already {unchanged === 1 ? "has" : "have"} these values.</span>}
        {unchanged === 0 && "."}
      </p>
      {affected === 0 && <Callout tone="info">Nothing to change: no medicine matches, or every match already has these values.</Callout>}
      {preview.approvalRequired && (
        <Callout tone="warning" title="Needs approval">
          Needs approval by another owner because more than {preview.threshold ?? 0} medicines change. Nothing changes until they approve.
        </Callout>
      )}
      {sample.length > 0 && (
        <div className="flex flex-col gap-1.5">
          <p className="text-[12.5px] text-ink-3">
            {affected > sample.length ? `The first ${sample.length} of ${affected} medicines, before and after.` : "Before and after."}
          </p>
          <ul className="divide-y divide-line overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bulk-sample">
            {sample.map((row) => (
              <li key={row.id} className="flex flex-col gap-1.5 px-4 py-2.5 sm:grid sm:grid-cols-[minmax(0,1fr)_minmax(0,1.6fr)] sm:gap-4">
                <span className="min-w-0">
                  <span className="block truncate text-[13.5px] font-medium text-ink">{row.name}</span>
                  {row.code && <span className="font-mono text-[12px] text-ink-4">{row.code}</span>}
                </span>
                <span className="flex min-w-0 flex-col gap-1">
                  {sampleKeys(row).map((key) => (
                    <span key={key} className="flex flex-wrap items-center gap-x-2 gap-y-0.5 text-[13px]">
                      <span className="text-ink-3">{fieldLabel(key)}</span>
                      <span className="text-ink-3 break-all">{shownValue(row.before?.[key])}</span>
                      <Icon name="arrow-right" className="size-3.5 shrink-0 text-ink-4" aria-hidden />
                      <span className="font-medium text-ink break-all">{row.after?.[key] ? row.after[key] : "Cleared"}</span>
                    </span>
                  ))}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
