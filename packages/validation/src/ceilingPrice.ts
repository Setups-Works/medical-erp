/**
 * NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12). Mirrors CeilingPriceController.NewCeilingPriceRequest,
 * CeilingPriceService and the compliance_ceiling_price table in marunthagam-api. RULES NOT CONFIRMED (R-21): the price is per
 * the medicine's pack, excluding GST; the pharmacy copies it from an NPPA notification. The price stays a string
 * (AGENTS.md rule 5). The upper limit and the earliest date are configuration (meno.compliance.ceiling.*), so the API
 * answers for them (COMPLIANCE_CEILING_PRICE_INVALID / _DATE_INVALID) and the form shows its message. Same words as the API.
 */
import { z } from "zod";

export const CEILING_MESSAGES = {
  item: "Choose the medicine.",
  price: "Enter the ceiling price.",
  priceAboveZero: "Enter a ceiling price above zero.",
  priceDecimals: "Use at most 4 decimal places.",
  validFrom: "Choose the date it starts.",
  notificationNo: "Enter the notification number.",
  notificationNoLong: "Keep the notification number under 100 characters.",
  notificationDate: "Choose the notification date.",
  notificationDateFuture: "Choose the date of the notification, not later than today.",
  noteLong: "Keep the note under 300 characters.",
  control: "Remove line breaks and other control characters.",
} as const;

export const CEILING_NOTIFICATION_MAX = 100;
export const CEILING_NOTE_MAX = 300;

// eslint-disable-next-line no-control-regex
const noControlChars = /^[^\u0000-\u001f\u007f-\u009f]*$/;
const PRICE_PATTERN = /^\d{1,10}(\.\d{1,4})?$/;

/** Trimmed, runs of spaces collapsed (as CeilingRules.tidy). */
const text = (max: number, tooLong: string) =>
  z
    .string()
    .transform((v) => v.trim().replace(/[ ]+/g, " "))
    .pipe(z.string().max(max, tooLong).regex(noControlChars, CEILING_MESSAGES.control));

/** A yyyy-MM-dd date; empty gets the field's own message. */
const date = (empty: string) =>
  z
    .string()
    .refine((v) => v !== "", empty)
    .refine((v) => v === "" || /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick a date.");

/** Today as the server counts it: the UTC date of the clock. */
const todayIso = () => new Date().toISOString().slice(0, 10);

export const ceilingPriceForm = z.object({
  itemId: z.string().min(1, CEILING_MESSAGES.item),
  ceilingPrice: z
    .string()
    .trim()
    .min(1, CEILING_MESSAGES.price)
    .superRefine((v, ctx) => {
      if (v === "") return;
      if (!PRICE_PATTERN.test(v)) {
        ctx.addIssue({ code: "custom", message: /^\d+\.\d{5,}$/.test(v) ? CEILING_MESSAGES.priceDecimals : CEILING_MESSAGES.priceAboveZero });
      } else if (!/[1-9]/.test(v)) {
        ctx.addIssue({ code: "custom", message: CEILING_MESSAGES.priceAboveZero });
      }
    }),
  validFrom: date(CEILING_MESSAGES.validFrom),
  notificationNo: text(CEILING_NOTIFICATION_MAX, CEILING_MESSAGES.notificationNoLong).refine((v) => v !== "", CEILING_MESSAGES.notificationNo),
  notificationDate: date(CEILING_MESSAGES.notificationDate).refine((v) => v <= todayIso(), CEILING_MESSAGES.notificationDateFuture),
  note: text(CEILING_NOTE_MAX, CEILING_MESSAGES.noteLong),
});

export type CeilingPriceForm = z.input<typeof ceilingPriceForm>;
export type CeilingPriceValues = z.output<typeof ceilingPriceForm>;
