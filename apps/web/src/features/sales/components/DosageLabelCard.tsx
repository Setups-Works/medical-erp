"use client";

import { Checkbox, Field, Input } from "@marunthagam/ui";
import type { DosageLabelForm } from "@marunthagam/validation";

const FIELDS: { name: Exclude<keyof DosageLabelForm, "externalUse">; label: string; max: number }[] = [
  { name: "patientName", label: "Patient name", max: 120 },
  { name: "quantity", label: "Quantity", max: 40 },
  { name: "dose", label: "Dose", max: 80 },
  { name: "frequency", label: "Frequency", max: 80 },
  { name: "timing", label: "Timing", max: 80 },
  { name: "instructions", label: "Instructions", max: 200 },
  { name: "registerNo", label: "Prescription register no.", max: 40 },
];

type Props = {
  title: string;
  selected: boolean;
  value: DosageLabelForm;
  errors: Partial<Record<keyof DosageLabelForm, string>>;
  onSelect: (selected: boolean) => void;
  onChange: (patch: Partial<DosageLabelForm>) => void;
};

/** The words of one bill line's label, typed from the prescription. */
export function DosageLabelCard({ title, selected, value, errors, onSelect, onChange }: Props) {
  return (
    <li className="flex flex-col gap-3 py-3" data-testid="label-line">
      <label className="flex items-center gap-2 text-[13.5px] text-ink">
        <Checkbox checked={selected} onChange={(e) => onSelect(e.target.checked)} aria-label={`Label for ${title}`} />
        <span>{title}</span>
      </label>
      {selected && (
        <div className="grid gap-3 sm:grid-cols-2">
          {FIELDS.map((f) => (
            <Field key={f.name} label={f.label} error={errors[f.name]}>
              <Input value={value[f.name]} maxLength={f.max} onChange={(e) => onChange({ [f.name]: e.target.value })} />
            </Field>
          ))}
          <label className="flex items-center gap-2 text-[13.5px] text-ink">
            <Checkbox checked={value.externalUse} onChange={(e) => onChange({ externalUse: e.target.checked })} aria-label={`External use only: ${title}`} />
            For external use only
          </label>
        </div>
      )}
    </li>
  );
}
