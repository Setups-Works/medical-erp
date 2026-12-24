import { Icon } from "@marunthagam/ui";

/** The sheet widths, as a share of the preview column: a thermal roll is narrow, A4 fills it. Keys are the paper_size list codes. */
const PAPER: Record<string, { label: string; width: string; mono?: boolean }> = {
  THERMAL_2IN: { label: "2 inch roll", width: "max-w-[200px]", mono: true },
  THERMAL_3IN: { label: "3 inch roll", width: "max-w-[260px]", mono: true },
  A5: { label: "A5", width: "max-w-[340px]" },
  A4: { label: "A4", width: "max-w-full" },
  DOT_MATRIX: { label: "Dot-matrix", width: "max-w-full", mono: true },
};

/** Obviously made-up lines: amounts are fixed text on purpose (no money arithmetic in a preview). */
const SAMPLE_LINES = [
  { name: "Sample medicine A", qty: "2", amount: "56.00" },
  { name: "Sample medicine B", qty: "1", amount: "62.40" },
];

export type PreviewValues = {
  paper: string;
  paperLabel: string;
  headerLines: string;
  terms: string;
  bankDetails: string;
  upiId: string;
  declaration: string;
  roundTotal: boolean;
  mrpInclusive: boolean;
};

/**
 * Live sample bill for the "invoice look" settings: it redraws as the owner types, so they see paper, header, terms,
 * bank details, UPI QR and declaration before saving. It is only a picture: the real print comes from the billing
 * screens. Text from the form is rendered as text (never as HTML), and line breaks are kept.
 */
export function InvoicePreview({ v }: { v: PreviewValues }) {
  const paper = PAPER[v.paper] ?? { label: v.paperLabel, width: "max-w-full" };
  return (
    <aside aria-label="Sample bill preview" className="flex flex-col gap-2" data-testid="invoice-preview">
      <p className="text-[12.5px] text-ink-3">Preview on {paper.label || "paper"} (sample figures)</p>
      <div className={`w-full self-start rounded-card border border-line bg-paper p-4 text-[12px] leading-snug text-ink ${paper.width} ${paper.mono ? "font-mono" : ""}`}>
        <p className="text-center text-[13px] font-medium">Your pharmacy name</p>
        {v.headerLines && (
          <p className="mt-0.5 whitespace-pre-line text-center text-ink-2" data-testid="preview-header">
            {v.headerLines}
          </p>
        )}
        <div className="my-2 border-t border-dashed border-line-2" />
        <p className="text-ink-2">Sample bill · {v.mrpInclusive ? "Prices include GST" : "GST added on top"}</p>
        <ul className="mt-1.5 flex flex-col gap-0.5">
          {SAMPLE_LINES.map((l) => (
            <li key={l.name} className="flex justify-between gap-2">
              <span>
                {l.name} × {l.qty}
              </span>
              <span>{l.amount}</span>
            </li>
          ))}
        </ul>
        <div className="my-2 border-t border-dashed border-line-2" />
        {v.roundTotal && (
          <p className="flex justify-between text-ink-2" data-testid="preview-roundoff">
            <span>Round-off</span>
            <span>-0.40</span>
          </p>
        )}
        <p className="flex justify-between text-[13px] font-medium" data-testid="preview-total">
          <span>Total</span>
          <span>{v.roundTotal ? "118.00" : "118.40"}</span>
        </p>
        {v.bankDetails && (
          <p className="mt-2 whitespace-pre-line text-ink-2" data-testid="preview-bank">
            <span className="text-ink-3">Bank: </span>
            {v.bankDetails}
          </p>
        )}
        {v.upiId && (
          <div className="mt-2 flex items-center gap-2 text-ink-2" data-testid="preview-upi">
            <span className="flex size-12 shrink-0 items-center justify-center rounded-ctl border border-line-2 text-ink-3" aria-hidden>
              <Icon name="receipt" />
            </span>
            <span className="break-all">Pay by UPI: {v.upiId}</span>
          </div>
        )}
        {v.terms && (
          <p className="mt-2 whitespace-pre-line text-ink-3" data-testid="preview-terms">
            {v.terms}
          </p>
        )}
        {v.declaration && (
          <p className="mt-2 whitespace-pre-line text-ink-2" data-testid="preview-declaration">
            {v.declaration}
          </p>
        )}
        <p className="mt-4 text-right text-ink-3">Authorised signatory</p>
      </div>
    </aside>
  );
}
