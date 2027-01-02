"use client";

import { useEffect, useRef } from "react";
import { useTabReport } from "@/features/workTabs/scope";
import { Button, Callout, PageHeader } from "@marunthagam/ui";
import type { FieldErrors, FieldValues } from "react-hook-form";

type Props = {
  eyebrow: React.ReactNode;
  title: string;
  error?: string | null;
  onSubmit: (e: React.FormEvent) => void;
  /** Cancel button and Esc. The screen asks first when something was typed. */
  onCancel: () => void;
  submitLabel: string;
  submitTestId?: string;
  saving?: boolean;
  canSubmit?: boolean;
  dirty: boolean;
  /** How many things the last check found wrong (`countProblems`). */
  problems?: number;
  /** The keys of this screen, for the footer. */
  keys?: string;
  /** A second way to save (Save draft), beside the main action. */
  secondary?: { label: string; onClick: () => void; loading?: boolean; testId?: string };
  children: React.ReactNode;
  "data-testid"?: string;
};

/** The number of fields a checked form has to fix; every field of every line counts. */
export function countProblems<T extends FieldValues>(errors: FieldErrors<T>): number {
  const { lines, ...rest } = errors as Record<string, unknown>;
  const inLines = Array.isArray(lines) ? lines.reduce((n: number, l: object | undefined) => n + Object.keys(l ?? {}).length, 0) : lines ? 1 : 0;
  return Object.keys(rest).length + inLines;
}

/**
 * The page of every sales document being typed (invoice, order, quotation, challan, return, claim), the same as Create
 * purchase invoice: full width, Cancel at the top, and a footer that is always there with what is left to fix, the keys and
 * the one main action. F10 is the screen's own (`useGridShortcuts`); Ctrl/Cmd + Enter saves and Esc cancels here.
 */
export function DocumentForm({ eyebrow, title, error, onSubmit, onCancel, submitLabel, submitTestId, saving, canSubmit = true, dirty, problems = 0, keys, secondary, children, "data-testid": testId }: Props) {
  const second = (id?: string) => secondary && (
    <Button type="button" variant="outline" onClick={secondary.onClick} loading={secondary.loading} disabled={!canSubmit || saving} data-testid={id}>{secondary.label}</Button>
  );
  useTabReport({ dirty: Boolean(dirty) });
  // The message is at the top while the save button is at the bottom of a long form.
  const message = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (error) message.current?.scrollIntoView({ block: "center" });
  }, [error]);
  return (
    <form
      noValidate
      onSubmit={onSubmit}
      onKeyDown={(e) => {
        if (e.key === "Enter" && (e.metaKey || e.ctrlKey)) {
          e.preventDefault();
          e.currentTarget.requestSubmit();
        } else if (e.key === "Escape" && !e.defaultPrevented) onCancel();
      }}
      data-full-bleed
      // A field that gets the cursor scrolls clear of the bar at the bottom; a search leaves room for the matches under it.
      className="flex min-h-0 flex-1 flex-col gap-4 px-4 pt-6 sm:px-6 lg:overflow-y-auto [&_button]:scroll-mb-24 [&_input]:scroll-mb-24 [&_input[type=search]]:scroll-mb-96"
      data-testid={testId}
    >
      <PageHeader eyebrow={eyebrow} title={title} className="mb-0" actions={<><Button type="button" variant="outline" onClick={onCancel} disabled={saving}>Cancel</Button>{second()}</>} />
      {error && <div ref={message}><Callout tone="critical">{error}</Callout></div>}
      {children}
      <div className="sticky bottom-0 z-10 -mx-4 mt-auto flex flex-wrap items-center gap-3 border-t border-line bg-paper px-4 py-3 sm:-mx-6 sm:px-6">
        <span role="status" className={`text-[13px] ${problems ? "text-critical" : "text-ink-3"} ${secondary ? "max-sm:w-full" : ""}`}>
          {problems ? `${problems} ${problems === 1 ? "thing" : "things"} to fix` : dirty ? "Unsaved changes" : "No changes yet"}
        </span>
        {keys && <span className="ml-auto hidden text-[12.5px] text-ink-3 lg:block">{keys}</span>}
        <span className={keys ? "ml-auto lg:ml-0" : "ml-auto"} />
        {second(secondary?.testId)}
        <Button type="submit" loading={saving} disabled={!canSubmit} data-testid={submitTestId}>
          {submitLabel} <span aria-hidden className="font-mono text-[11px] opacity-70">F10</span>
        </Button>
      </div>
    </form>
  );
}
