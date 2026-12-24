import type { LicenseInvoice } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { amountInWords } from "@/features/sales/printUtils";

/** The printed tax invoice or credit note (CGST Rules r. 46 / r. 53), from the figures the server stored. */
export function LicenseInvoiceDocument({ invoice: v }: { invoice: LicenseInvoice }) {
  const rows: [string, string][] = [
    ["Taxable value", formatMoney(v.taxable)],
    ["CGST", formatMoney(v.cgst)],
    ["SGST / UTGST", formatMoney(v.sgst)],
    ["IGST", formatMoney(v.igst)],
    ["Total", formatMoney(v.total)],
  ];
  return (
    <article className="flex flex-col gap-3 text-[12px]">
      <h1 className="text-[18px] font-medium">{v.kind === "CREDIT_NOTE" ? "Credit note" : "Tax invoice"}</h1>
      <p>{`${v.number} · ${formatDate(v.issuedOn ?? "")}`}</p>
      <div>
        <p className="font-medium">{v.supplierName}</p>
        <p className="whitespace-pre-line">{v.supplierAddress}</p>
        <p>{`GSTIN ${v.supplierGstin}`}</p>
      </div>
      <div>
        <p className="font-medium">{`Billed to: ${v.buyerName}`}</p>
        <p className="whitespace-pre-line">{v.buyerAddress}</p>
        {v.buyerGstin && <p>{`GSTIN ${v.buyerGstin}`}</p>}
        <p>{`Place of supply: ${v.buyerStateName} (${v.buyerStateCode})`}</p>
      </div>
      <p>{`${v.description} · SAC ${v.sacCode} · GST ${v.gstRate}%`}</p>
      <table>
        <tbody>
          {rows.map(([label, value]) => (
            <tr key={label}>
              <th className="pr-6 text-left font-normal">{label}</th>
              <td className="text-right font-mono tabular-nums">{value}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>{amountInWords(String(v.total ?? ""))}</p>
      <p>Tax payable on reverse charge: No</p>
      {v.reason && <p>{`Reason: ${v.reason}`}</p>}
      <p className="mt-10">{`For ${v.supplierName} · Authorised signatory`}</p>
    </article>
  );
}
