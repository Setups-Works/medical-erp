import type { SalesPrintView } from "@marunthagam/api-client";

/**
 * A made-up bill for the designer's preview (not a real invoice, never saved or sent anywhere): the design is drawn on it exactly as the reprint page draws a posted bill, so what you see is what prints. The
 * wording lines are only there so each switch has something to show or hide; the real ones come from Settings at print time.
 */
export function sampleBill(terms: string | undefined, fields: string[], copies: number, copyLabels: string[]): SalesPrintView {
  return {
    invoice: {
      id: "sample",
      docNo: "SAMPLE/0001",
      docDate: "2026-01-15",
      status: "POSTED",
      saleType: "WHOLESALE",
      billOfSupply: false,
      customer: { name: "Sample Medicals", gstin: "" },
      buyerDl: "DL-SAMPLE-1",
      sellerDl: "DL-SAMPLE-2",
      paymentMode: "Credit",
      pharmacistName: "Sample Pharmacist",
      pharmacistRegNo: "R-0001",
      lines: [
        { id: "l1", lineNo: 1, itemName: "Sample tablet 10s", batchNo: "B001", expiryDate: "2027-06-30", qty: "10", freeQty: "0", mrp: "100.00", rate: "80.00", discount: "5.00", gstRate: "5", lineTotal: "795.00" }, // hardcode-ok: made-up preview bill, never saved or taxed
        { id: "l2", lineNo: 2, itemName: "Sample syrup 100 ml", batchNo: "B002", expiryDate: "2027-03-31", qty: "5", freeQty: "1", mrp: "60.00", rate: "50.00", discount: "0.00", gstRate: "12", lineTotal: "250.00" }, // hardcode-ok: made-up preview bill, never saved or taxed
      ],
      totals: { gross: "1050.00", discount: "5.00", taxable: "1045.00", tax: "66.50", roundOff: "0.00", net: "1111.50" },
    },
    letterhead: { companyName: "Sample Pharma Pvt Ltd", tradeName: "Sample Pharma", companyAddress: "1 Sample Street, Sample City", companyPhone: "0000000000", gstin: "" },
    wording: { headerLines: "Open every day", terms: "Goods once sold are not taken back.", bankDetails: "Sample Bank, A/c 000000", declaration: "We declare that this invoice shows the actual price of the goods." },
    design: { docType: "SALES_INVOICE", fields, terms, copies, copyLabels, hasLogo: false, saved: false },
    upiUri: "upi://pay?pa=sample@bank&pn=Sample",
    taxSummary: [
      { gstRate: "5", taxable: "795.00", cgst: "19.88", sgst: "19.88", igst: "0.00" }, // hardcode-ok: made-up preview bill, never saved or taxed
      { gstRate: "12", taxable: "250.00", cgst: "15.00", sgst: "15.00", igst: "0.00" }, // hardcode-ok: made-up preview bill, never saved or taxed
    ],
    trade: {
      buyerCode: "C001", buyerAddress: "2 Sample Road, Sample City", buyerPincode: "600001", buyerPhone: "9000000001", buyerLicences: "DL-SAMPLE-1", placeOfSupply: "Sample State",
      salesAgent: "Sample Agent", salesAgentPhone: "9000000002", dueDate: "2026-02-14", transporter: "Sample Lorry Service", vehicleNo: "TN01AB1234", cases: 2, totalQty: "16", totalItems: 2,
      lines: [{ lineNo: 1, pack: "10's", maker: "SAM", amount: "800.00" }, { lineNo: 2, pack: "1's", maker: "SAM", amount: "250.00" }], // hardcode-ok: made-up preview bill, never saved or taxed
      gstRates: ["5", "12"], freight: "0.00", charges: [], tcs: "0.00", creditNotes: "0.00", payable: "1111.50", outstanding: "5000.00", dueBills: 3, // hardcode-ok: made-up preview bill, never saved or taxed
    },
    templates: [],
    suggestedTemplate: "A4",
    printCount: 0,
    nextCopyNo: 1,
    history: [],
  } as unknown as SalesPrintView;
}
