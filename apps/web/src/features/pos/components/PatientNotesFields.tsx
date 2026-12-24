"use client";

import { Checkbox, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { anyNotes, type PatientNotes } from "../patient";

/** Age, gender, regular doctor and allergies of a new customer, with the consent they need (POS-31, CMP-13). */
export function PatientNotesFields({ value, onChange, genders, consentText, error }: {
  value: PatientNotes;
  onChange: (next: PatientNotes) => void;
  genders: { code?: string; label?: string }[];
  consentText: string;
  error: string | null;
}) {
  const set = (patch: Partial<PatientNotes>) => onChange({ ...value, ...patch });
  return (
    <fieldset className="grid gap-3 border-t border-line pt-3 sm:grid-cols-2" data-testid="pos-new-patient">
      <legend className="sr-only">Patient profile (optional)</legend>
      <Field label="Age" optional><Input inputMode="numeric" maxLength={3} value={value.age} onChange={(e) => set({ age: e.target.value.trim() })} data-testid="pos-new-age" /></Field>
      <Field label="Gender" optional><Select value={value.gender} onValueChange={(gender) => set({ gender })} options={genders.map((g) => ({ value: g.code ?? "", label: g.label ?? "" }))} placeholder="Not recorded" /></Field>
      <Field label="Regular doctor" optional><Input autoComplete="off" maxLength={120} value={value.doctor} onChange={(e) => set({ doctor: e.target.value })} data-testid="pos-new-doctor" /></Field>
      <Field label="Allergies" optional hint="Checked against every bill."><Textarea rows={2} maxLength={500} value={value.allergies} onChange={(e) => set({ allergies: e.target.value })} data-testid="pos-new-allergies" /></Field>
      {anyNotes(value) && (
        <label className="flex cursor-pointer items-start gap-2 text-[12.5px] text-ink-2 sm:col-span-2">
          <Checkbox className="mt-0.5" checked={value.consent} onChange={(e) => set({ consent: e.target.checked })} data-testid="pos-new-consent" />
          <span>The customer agrees. {consentText}</span>
        </label>
      )}
      {error && <p role="alert" className="text-[12.5px] text-critical sm:col-span-2">{error}</p>}
    </fieldset>
  );
}
