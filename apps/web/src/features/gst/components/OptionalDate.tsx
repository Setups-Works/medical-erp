"use client";

import { Button, DatePicker } from "@marunthagam/ui";

/** A date that may stay empty: the picker plus a "Clear" button once a date is chosen (the picker itself can't unset). */
export function OptionalDate({ value, onChange, min, clearLabel }: { value: string | undefined; onChange: (value: string) => void; min?: string; clearLabel: string }) {
  return (
    <div className="flex items-center gap-1">
      <div className="min-w-0 flex-1">
        <DatePicker value={value} onChange={onChange} min={min} placeholder="Not set" />
      </div>
      {value && (
        <Button type="button" variant="ghost" size="sm" onClick={() => onChange("")} aria-label={clearLabel}>
          Clear
        </Button>
      )}
    </div>
  );
}
