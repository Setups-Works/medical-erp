/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
import type { DosageLabelForm } from "@marunthagam/validation";

export type PrintableLabel = { lineNo: number; medicine: string; batch: string; expiry: string; form: DosageLabelForm };
type Props = { supplier: string; address: string; billNo: string; labels: PrintableLabel[] };

/** The labels as printed: one per page, on whatever label size the printer is set to. */
export function DosageLabelSheet({ supplier, address, billNo, labels }: Props) {
  return (
    <div id="dosage-labels" className="flex flex-col gap-3" data-testid="label-sheet">
      {labels.map(({ lineNo, medicine, batch, expiry, form }) => (
        <div key={lineNo} className="meno-label break-inside-avoid rounded-card border border-hairline bg-paper p-3 text-[12.5px] leading-snug text-ink">
          <p className="font-medium">{supplier}</p>
          <p>{address}</p>
          <p className="mt-1">
            {form.patientName.trim()} · Qty {form.quantity.trim()}
          </p>
          <p className="font-medium">{medicine}</p>
          <p>
            Bill {billNo}
            {batch ? ` · Batch ${batch}` : ""}
            {expiry ? ` · Exp ${expiry}` : ""}
          </p>
          {form.dose.trim() && <p>Dose: {[form.dose, form.frequency, form.timing].map((s) => s.trim()).filter(Boolean).join(", ")}</p>}
          {form.instructions.trim() && <p>{form.instructions.trim()}</p>}
          {form.registerNo.trim() && <p>Register no. {form.registerNo.trim()}</p>}
          {form.externalUse && <p className="font-medium uppercase">For external use only</p>}
        </div>
      ))}
    </div>
  );
}
