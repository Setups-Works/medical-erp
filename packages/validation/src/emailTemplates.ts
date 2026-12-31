/**
 * Wording of the emails Marunthagam sends (/platform/email-templates). Mirrors EmailTemplateController's request records,
 * EmailTemplateService's rules and the ck_email_template_* / ck_email_layout_* constraints: same limits, same words.
 */
import { z } from "zod";
import { emailReplyTo } from "./emailNotifications";

const PLACEHOLDER = /\{\{\s*([A-Za-z][A-Za-z0-9]*)\s*\}\}/g;
// eslint-disable-next-line no-control-regex
const CONTROL = /[\u0000-\u001f\u007f]/;

export type EmailTemplateRules = { hasButton: boolean; variables: readonly { name: string; label: string; required: boolean }[] };

const line = (min: number, max: number) =>
  z.string().trim().min(min, `Use ${min} to ${max} characters.`).max(max, `Use ${min} to ${max} characters.`).refine((v) => !CONTROL.test(v), "Keep this on one line.");

/** The first thing wrong with the {{values}} in a text, or null. */
function placeholderProblem(text: string, known: ReadonlySet<string>): string | null {
  for (const m of text.matchAll(PLACEHOLDER)) if (!known.has(m[1]!)) return `This email has no value called {{${m[1]}}}.`;
  const rest = text.replace(PLACEHOLDER, "");
  return rest.includes("{{") || rest.includes("}}") ? "Write values like {{name}}, with two brackets on each side." : null;
}

export function emailTemplateDraft({ hasButton, variables }: EmailTemplateRules) {
  const known = new Set(variables.map((v) => v.name));
  return z
    .object({
      subject: line(3, 200),
      heading: line(2, 150),
      body: z.string().trim().min(10, "Use 10 to 5000 characters.").max(5000, "Use 10 to 5000 characters."),
      buttonLabel: hasButton ? line(2, 40) : z.string(),
    })
    .superRefine((v, ctx) => {
      for (const field of ["subject", "heading", "body", "buttonLabel"] as const) {
        const message = placeholderProblem(v[field], known);
        if (message) ctx.addIssue({ code: "custom", path: [field], message });
      }
      const used = new Set([...v.body.matchAll(PLACEHOLDER)].map((m) => m[1]));
      const missing = variables.find((x) => x.required && !used.has(x.name));
      if (missing) ctx.addIssue({ code: "custom", path: ["body"], message: `Keep {{${missing.name}}} in the message: ${missing.label}.` });
    });
}
export type EmailTemplateDraftValues = z.infer<ReturnType<typeof emailTemplateDraft>>;

export const emailLayout = z.object({
  footerText: z.string().trim().min(3, "Use 3 to 500 characters.").max(500, "Use 3 to 500 characters."),
  supportEmail: emailReplyTo,
});
export type EmailLayoutForm = z.input<typeof emailLayout>;
export type EmailLayoutValues = z.infer<typeof emailLayout>;
