import { z } from "zod";

/** A chain's branding (ADM-20); every field may be left empty. */
export const brandingForm = z.object({
  accent: z.string().trim().regex(/^(#[0-9a-fA-F]{6})?$/, "Enter a colour as # and six digits or letters a to f."),
  customDomain: z.string().trim().max(253).regex(/^(([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63})?$/i, "Enter a domain like shop.example.com."),
  emailFooter: z.string().max(500),
  whatsappFooter: z.string().max(200),
});
export type BrandingValues = z.infer<typeof brandingForm>;
