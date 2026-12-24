"use client";

import { Button, Checkbox, Input, Select } from "@marunthagam/ui";
import { walkInProblems, type WalkInDetails } from "../walkIn";

/** POS-30: optional details of a walk-in, kept on this bill only. */
export function WalkInFields({ value, genders, onChange, onSaveAsCustomer }: {
  value: WalkInDetails;
  genders: { code?: string; label?: string }[];
  onChange: (next: WalkInDetails) => void;
  onSaveAsCustomer?: () => void;
}) {
  const problems = walkInProblems(value);
  const set = (patch: Partial<WalkInDetails>) => onChange({ ...value, ...patch });
  const error = problems.mobile || problems.age || problems.consent;
  return (
    <div className="flex flex-col gap-1.5" data-testid="pos-walk-in-details">
      <div className="grid grid-cols-[minmax(0,1fr)_64px_minmax(0,0.8fr)] gap-1.5">
        <Input aria-label="Mobile number" inputMode="numeric" placeholder="Mobile" maxLength={10} className="h-8 px-2.5 text-[13px]" aria-invalid={Boolean(problems.mobile)} value={value.mobile} onChange={(e) => set({ mobile: e.target.value.replace(/\D/g, ""), consent: false })} data-testid="pos-walk-in-mobile" />
        <Input aria-label="Age" inputMode="numeric" placeholder="Age" maxLength={3} className="h-8 px-2 text-[13px]" aria-invalid={Boolean(problems.age)} value={value.age} onChange={(e) => set({ age: e.target.value.trim() })} />
        <Select aria-label="Gender" className="h-8 px-2 text-[13px]" placeholder="Gender" value={value.gender} options={genders.map((g) => ({ value: g.code ?? "", label: g.label ?? "" }))} onValueChange={(gender) => set({ gender })} />
      </div>
      <Input aria-label="Address" placeholder="Address" maxLength={300} className="h-8 px-2.5 text-[13px]" value={value.address} onChange={(e) => set({ address: e.target.value })} />
      {value.mobile && (
        <label className="flex cursor-pointer items-start gap-2 text-[12px] text-ink-3 pointer-coarse:min-h-8">
          <Checkbox checked={value.consent} onChange={(e) => set({ consent: e.target.checked })} data-testid="pos-walk-in-consent" />
          Customer agrees to this number being saved on the bill, for reprints and returns.
        </label>
      )}
      {error && <p role="alert" className="text-[12px] text-critical">{error}</p>}
      {onSaveAsCustomer && value.mobile && !problems.mobile && <Button variant="link" className="self-start text-[12px]" onClick={onSaveAsCustomer}>Save as customer</Button>}
    </div>
  );
}
