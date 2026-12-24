/**
 * Bundles / kits (CAT-26): mirror BundleController / BundleRules in marunthagam-api. The API has the last word (a taken name, code
 * or barcode, a medicine that is inactive or discontinued). How many medicines a bundle may have is configuration on the
 * server (GET /api/v1/item-bundles/options), so the schema is built from those limits. Quantities stay strings.
 */
import { z } from "zod";

const noControl = /^[^\u0000-\u001f\u007f]*$/;

export const BUNDLE_NAME_MAX = 200;
export const BUNDLE_CODE_PATTERN = /^[A-Za-z0-9._/-]{1,30}$/;
export const BUNDLE_CODE_MESSAGE = "Use 1 to 30 letters, digits, dots, hyphens, underscores or slashes.";
export const BUNDLE_BARCODE_PATTERN = /^[A-Za-z0-9._/-]{3,48}$/;
export const BUNDLE_BARCODE_MESSAGE = "Use 3 to 48 letters, digits, dots, hyphens, underscores or slashes.";
/** Above 0 and below 100000, up to 4 decimals, as plain decimal text. */
export const BUNDLE_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/;
export const BUNDLE_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 4 decimals.";

/** True when the text reads as a quantity but is zero (a bundle needs at least some of each medicine). */
const isZero = (v: string) => !/[1-9]/.test(v);

export type BundleLimits = { minComponents: number; maxComponents: number };

export const bundleComponentForm = z.object({
  itemId: z.string().min(1, "Choose a medicine."),
  /** Shown in the row; not sent. */
  itemName: z.string(),
  qty: z
    .string()
    .trim()
    .refine((v) => BUNDLE_QTY_PATTERN.test(v) && !isZero(v), BUNDLE_QTY_MESSAGE),
});

const optionalText = (pattern: RegExp, message: string) =>
  z
    .string()
    .trim()
    .refine((v) => v === "" || pattern.test(v), message);

/** The form for one bundle. `limits` come from the API; before they load, any count that fits the API's own defaults is fine. */
export function bundleForm(limits: BundleLimits) {
  return z
    .object({
      name: z
        .string()
        .transform((v) => v.trim().replace(/\s+/g, " "))
        .refine((v) => v !== "", "Enter the bundle name.")
        .refine((v) => v.length <= BUNDLE_NAME_MAX, `Use up to ${BUNDLE_NAME_MAX} characters.`)
        .refine((v) => noControl.test(v), "Remove special characters."),
      code: optionalText(BUNDLE_CODE_PATTERN, BUNDLE_CODE_MESSAGE),
      barcode: optionalText(BUNDLE_BARCODE_PATTERN, BUNDLE_BARCODE_MESSAGE),
      active: z.boolean(),
      components: z.array(bundleComponentForm),
    })
    .superRefine((v, ctx) => {
      if (v.components.length < limits.minComponents) {
        ctx.addIssue({ code: "custom", path: ["components"], message: `Add at least ${limits.minComponents} different medicines.` });
      } else if (v.components.length > limits.maxComponents) {
        ctx.addIssue({ code: "custom", path: ["components"], message: `A bundle can have at most ${limits.maxComponents} medicines.` });
      }
      const seen = new Set<string>();
      v.components.forEach((c, i) => {
        if (c.itemId === "") return;
        if (seen.has(c.itemId)) ctx.addIssue({ code: "custom", path: ["components", i, "itemId"], message: "This medicine is already in the bundle." });
        seen.add(c.itemId);
      });
    });
}
export type BundleForm = z.input<ReturnType<typeof bundleForm>>;
export type BundleValues = z.output<ReturnType<typeof bundleForm>>;
