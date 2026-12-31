"use client";

/** A fact of a document that is shown among its fields but decided elsewhere (a number given on posting, a due date). */
export function ReadOnlyField({ label, value, hint, className, "data-testid": testId }: { label: string; value: React.ReactNode; hint?: React.ReactNode; className?: string; "data-testid"?: string }) {
  return (
    <div className={`flex min-w-0 flex-col gap-1.5 ${className ?? ""}`} data-testid={testId}>
      <span className="text-[12.5px] font-medium text-ink-2">{label}</span>
      <span className="flex min-h-9 items-center rounded-ctl bg-side px-3 py-1.5 text-[13.5px] break-words text-ink">{value}</span>
      {hint && <span className="text-[12.5px] text-ink-3">{hint}</span>}
    </div>
  );
}
