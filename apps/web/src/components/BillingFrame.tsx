"use client";

import { useEffect, useRef } from "react";
import { useTabReport } from "@/features/workTabs/scope";
import { Button, Callout, Kbd, cn } from "@marunthagam/ui";

export type TotalRow = { label: string; value: React.ReactNode; testId?: string };
type Props = {
  title: string;
  /** Something was typed that leaving would lose, and who it is for: shown on its work tab. */
  dirty?: boolean;
  party?: string;
  /** A short fact beside the title: the date, when the number comes. */
  meta?: React.ReactNode;
  onSubmit: () => void;
  /** Close button and Esc. The screen asks first when something was typed. */
  onCancel: () => void;
  /** Ctrl+S saves too, where saving is only a draft. */
  saveKey?: boolean;
  headActions?: React.ReactNode;
  /** What went wrong; brought into view when it changes. */
  error?: React.ReactNode;
  errorTestId?: string;
  notices?: React.ReactNode;
  /** The box that adds a line. */
  search: React.ReactNode;
  /** The lines grid; left out while there are none. */
  children?: React.ReactNode;
  emptyText?: string;
  /** Across the bottom, under the lines: what else to know while billing. */
  below?: React.ReactNode;
  /** Buttons under the lines for what is needed only sometimes. */
  tools?: React.ReactNode;
  keys?: string;
  /** Panels above the totals: who it is for, how it is paid. */
  side?: React.ReactNode;
  totals: TotalRow[];
  totalLabel: string;
  total: string;
  totalTestId?: string;
  totalsTestId?: string;
  note?: React.ReactNode;
  problems?: number;
  submitLabel: string;
  submitTestId?: string;
  saving?: boolean;
  canSubmit?: boolean;
  secondary?: { label: string; onClick: () => void; loading?: boolean; testId?: string };
  "data-testid"?: string;
};

/**
 * A bill or order being typed, laid out like counter billing: search and lines on the left, and beside them who it is for and
 * what it comes to, always in view with the save button. Below 1024 px the side follows the lines and the total stays at the bottom.
 */
export function BillingFrame({ title, dirty = false, party, meta, onSubmit, onCancel, saveKey, headActions, error, errorTestId, notices, search, children, emptyText = "Search above to add the first medicine.", below, tools, keys, side, totals, totalLabel, total, totalTestId, totalsTestId, note, problems = 0, submitLabel, submitTestId, saving = false, canSubmit = true, secondary, "data-testid": testId }: Props) {
  useTabReport({ name: party, dirty });
  const message = useRef<HTMLDivElement>(null);
  const failed = Boolean(error);
  useEffect(() => {
    if (failed) message.current?.scrollIntoView({ block: "center" });
  }, [failed]);

  return (
    <form
      noValidate
      data-full-bleed
      data-testid={testId}
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit();
      }}
      onKeyDown={(e) => {
        const ctrl = e.metaKey || e.ctrlKey;
        if (ctrl && (e.key === "Enter" || (saveKey && e.key.toLowerCase() === "s"))) {
          e.preventDefault();
          onSubmit();
        } else if (e.key === "Escape" && !e.defaultPrevented) onCancel();
      }}
      // A field that gets the cursor scrolls clear of the total at the bottom of a phone; a search leaves room for its matches.
      className="grid min-h-0 flex-1 grid-cols-[minmax(0,1fr)] max-lg:[&_input]:scroll-mb-36 max-lg:[&_input[type=search]]:scroll-mb-96 lg:grid-cols-[minmax(0,1fr)_320px] lg:grid-rows-[minmax(0,1fr)] 2xl:grid-cols-[minmax(0,1fr)_360px]"
    >
      <div className="flex min-h-0 min-w-0 flex-col bg-raised lg:border-r lg:border-line">
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1 border-b border-line px-4 py-2 sm:px-5">
          <h1 className="text-[15px] font-semibold text-ink">{title}</h1>
          {meta && <span className="text-[12.5px] text-ink-3">{meta}</span>}
          <span className="ml-auto flex gap-1">
            {headActions}
            <Button type="button" variant="ghost" size="sm" onClick={onCancel} disabled={saving}>Cancel</Button>
          </span>
        </div>
        <div className="border-b border-line px-4 py-3 sm:px-5">{search}</div>
        {(failed || notices) && (
          <div ref={message} className="flex flex-col gap-2 border-b border-line px-4 py-2.5 empty:hidden sm:px-5">
            {failed && <Callout tone="critical"><span data-testid={errorTestId}>{error}</span></Callout>}
            {notices}
          </div>
        )}
        <div className="min-h-0 flex-1 lg:overflow-y-auto">
          {children || (
            <div className="px-4 py-16 text-center text-[13.5px] text-ink-3" data-testid="lines-empty">
              <p className="font-medium text-ink">No items yet</p>
              <p>{emptyText}</p>
            </div>
          )}
        </div>
        {below}
        {(tools || keys) && (
          <div className={cn("flex-wrap items-center gap-2 border-t border-line px-4 py-2 sm:px-5", tools ? "flex" : "hidden 2xl:flex")}>
            {tools}
            {keys && <span className="ml-auto hidden text-[12px] text-ink-3 2xl:block">{keys}</span>}
          </div>
        )}
      </div>

      <aside aria-label="Summary" className="flex min-h-0 min-w-0 flex-col border-t border-line bg-paper max-lg:contents lg:border-t-0">
        <div className="flex min-h-0 flex-1 flex-col bg-paper lg:overflow-y-auto">
          {side}
          <div className="px-4 py-3 2xl:px-5">
            <dl className="flex flex-col gap-1 text-[13px]" aria-label="Totals" data-testid={totalsTestId}>
              {totals.map((t) => (
                <div key={t.label} className="flex justify-between gap-4">
                  <dt className="text-ink-3">{t.label}</dt>
                  <dd className="text-right tabular-nums text-ink-2" data-testid={t.testId}>{t.value}</dd>
                </div>
              ))}
            </dl>
            {note && <div className="mt-2 text-[12px] text-ink-3">{note}</div>}
          </div>
        </div>
        <div className="sticky bottom-0 z-10 flex flex-col gap-2.5 border-t border-line bg-paper px-4 py-3 2xl:px-5">
          {problems > 0 && <p role="status" className="text-[12.5px] text-critical">{problems} {problems === 1 ? "thing" : "things"} to fix</p>}
          <div className="flex items-baseline justify-between gap-4">
            <span className="text-[13px] text-ink-3">{totalLabel}</span>
            <span className="font-mono text-[28px] leading-none font-semibold tracking-[-0.03em] tabular-nums text-ink" aria-live="polite" data-testid={totalTestId}>{total}</span>
          </div>
          <div className="flex gap-2">
            {secondary && <Button type="button" variant="outline" onClick={secondary.onClick} loading={secondary.loading} disabled={saving || !canSubmit} data-testid={secondary.testId}>{secondary.label}</Button>}
            <Button type="submit" className="flex-1" loading={saving && !secondary?.loading} disabled={saving || !canSubmit} data-testid={submitTestId}>{submitLabel} <Kbd className="text-current">F10</Kbd></Button>
          </div>
        </div>
      </aside>
    </form>
  );
}
