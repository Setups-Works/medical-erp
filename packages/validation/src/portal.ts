import { z } from "zod";
import { newPassword } from "./auth";
import { TRADE_ORDER_NOTES_MAX, TRADE_QTY_MESSAGE, isTradeQty } from "./trade";

// ---------------------------------------------------------------- retailer portal (WHS-10): mirrors PortalController and PortalAccessService in marunthagam-api

/** bcrypt takes 72 bytes; a letter outside English counts for more than one. */
const PORTAL_PASSWORD_MAX_BYTES = 72;
const SHOP_CODE_LENGTH = 12;
const plain = (v: string) => v.replace(/[^A-Za-z0-9]/g, "").toUpperCase();

export const portalPasswordForm = (minLength: number, shopCode: string) =>
  z
    .object({
      password: newPassword(minLength)
        .refine((v) => new TextEncoder().encode(v).length <= PORTAL_PASSWORD_MAX_BYTES, `Use ${minLength} to ${PORTAL_PASSWORD_MAX_BYTES} characters.`)
        .refine((v) => plain(v) !== plain(shopCode), "Choose a password that isn't your shop code."),
      confirmPassword: z.string(),
    })
    .refine((v) => v.password === v.confirmPassword, { message: "The passwords don't match.", path: ["confirmPassword"] });
export type PortalPasswordValues = z.infer<ReturnType<typeof portalPasswordForm>>;

export const portalSignInForm = z.object({
  shopCode: z
    .string()
    .trim()
    .max(30, "Check the shop code.")
    .refine((v) => plain(v).length === SHOP_CODE_LENGTH, `Enter the ${SHOP_CODE_LENGTH} letters and numbers of your shop code.`),
  password: z.string().min(1, "Enter your password."),
});
export type PortalSignInValues = z.infer<typeof portalSignInForm>;

export const portalOrderForm = z.object({
  expectedDate: z.string(),
  notes: z.string().trim().max(TRADE_ORDER_NOTES_MAX, `Use up to ${TRADE_ORDER_NOTES_MAX} characters.`),
  lines: z.array(z.object({ itemId: z.string().min(1), qty: z.string().refine(isTradeQty, TRADE_QTY_MESSAGE) })).min(1, "Add at least one medicine to the order."),
});
export type PortalOrderValues = z.infer<typeof portalOrderForm>;
