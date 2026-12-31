import { z } from "zod";

// ---------------------------------------------------------------- e-way bill workflow (WHS-07): mirrors EwayRules / EwayBillService in marunthagam-api

export const EWAY_DISTANCE_MIN = 1;
export const EWAY_DISTANCE_MAX = 4000;
export const EWAY_TRANS_DOC_MAX = 30;
export const EWAY_TRANSPORTER_NAME_MAX = 200;
export const EWAY_REASON_DEFAULT_MAX = 200;
export const EWAY_VEHICLE_PATTERN = /^[A-Z0-9][A-Z0-9 -]{3,14}$/;
export const EWAY_GSTIN_PATTERN = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
export const EWAY_NUMBER_PATTERN = /^(?:[0-9]{12}|[0-9]{14})$/;

const ymd = /^\d{4}-\d{2}-\d{2}$/;

/** Part B of an e-way bill: who carries the goods and how far. By road a vehicle or a transporter GSTIN is needed; otherwise a transport document. */
export const ewayPartBFor = (opts: { today: string; invoiceDate: string }) =>
  z
    .object({
      transportMode: z.string().min(1, "Choose the mode of transport."),
      vehicleType: z.string().optional(),
      vehicleNo: z.string().trim().toUpperCase().optional(),
      transporterGstin: z.string().trim().toUpperCase().optional(),
      transporterName: z.string().trim().max(EWAY_TRANSPORTER_NAME_MAX, `Use at most ${EWAY_TRANSPORTER_NAME_MAX} characters.`).optional(),
      transDocNo: z.string().trim().max(EWAY_TRANS_DOC_MAX, `Use at most ${EWAY_TRANS_DOC_MAX} characters.`).optional(),
      transDocDate: z.string().optional(),
      distanceKm: z
        .string()
        .trim()
        .refine((v) => /^\d{1,4}$/.test(v) && Number(v) >= EWAY_DISTANCE_MIN && Number(v) <= EWAY_DISTANCE_MAX, `Enter the distance in km, from ${EWAY_DISTANCE_MIN} to ${EWAY_DISTANCE_MAX}.`),
    })
    .superRefine((v, ctx) => {
      const add = (path: string, message: string) => ctx.addIssue({ code: "custom", path: [path], message });
      if (v.vehicleNo && !EWAY_VEHICLE_PATTERN.test(v.vehicleNo)) add("vehicleNo", "Enter 4 to 15 letters or digits, e.g. TN 09 AB 1234.");
      if (v.transporterGstin && !EWAY_GSTIN_PATTERN.test(v.transporterGstin)) add("transporterGstin", "Enter the transporter's 15-character GSTIN.");
      const doc = Boolean(v.transDocNo);
      if (doc !== Boolean(v.transDocDate)) add(doc ? "transDocDate" : "transDocNo", "Give both the document number and its date, or neither.");
      if (v.transDocDate && (!ymd.test(v.transDocDate) || v.transDocDate < opts.invoiceDate || v.transDocDate > opts.today)) add("transDocDate", "Pick a date between the invoice date and today.");
      if (v.transportMode === "ROAD" && !v.vehicleNo && !v.transporterGstin) add("vehicleNo", "By road, give the vehicle number or the transporter's GSTIN.");
      if (v.transportMode && v.transportMode !== "ROAD" && !doc) add("transDocNo", "By rail, air or ship, give the transport document number and date.");
    });

export type EwayPartBForm = z.input<ReturnType<typeof ewayPartBFor>>;

/** The number the portal gave, the day it was generated and until when it is valid. */
export const ewayGeneratedFor = (opts: { today: string; invoiceDate: string }) =>
  z
    .object({
      ewbNo: z.string().trim().refine((v) => EWAY_NUMBER_PATTERN.test(v.replace(/\s/g, "")), "The e-way bill number has 12 or 14 digits."),
      generatedOn: z.string().refine((v) => ymd.test(v) && v >= opts.invoiceDate && v <= opts.today, "Pick a date between the invoice date and today."),
      validUntil: z.string().refine((v) => ymd.test(v), "Pick the valid-until date."),
    })
    .refine((v) => !ymd.test(v.generatedOn) || !ymd.test(v.validUntil) || v.validUntil >= v.generatedOn, { path: ["validUntil"], message: "It can't be before the day it was generated." });

export const ewayCancelFor = (reasonMax = EWAY_REASON_DEFAULT_MAX) =>
  z.object({ reason: z.string().trim().min(1, "Give a reason.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
