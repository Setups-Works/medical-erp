import { z } from "zod";

// Custom fields (PLT-30). The same rules as the API's checks and the database.
export const customFieldForm = z.object({
  target: z.string().min(1, "Choose where the field goes."),
  key: z.string().trim().regex(/^[a-z][a-z0-9_]{1,29}$/, "Use 2 to 30 lower-case letters, digits or underscores, starting with a letter."),
  label: z.string().trim().min(1, "Enter a name.").max(60, "Keep the name to 60 characters."),
  type: z.enum(["TEXT", "NUMBER", "DATE", "LIST"], { message: "Choose a type." }),
  options: z.string(),
}).superRefine((v, ctx) => {
  if (v.type !== "LIST") return;
  const choices = v.options.split("\n").map((o) => o.trim()).filter(Boolean);
  if (choices.length < 2 || choices.length > 50) ctx.addIssue({ code: "custom", path: ["options"], message: "A list needs 2 to 50 choices, one per line." });
  else if (choices.some((c) => c.length > 60)) ctx.addIssue({ code: "custom", path: ["options"], message: "Each choice must be 60 characters or fewer." });
  else if (new Set(choices.map((c) => c.toLowerCase())).size !== choices.length) ctx.addIssue({ code: "custom", path: ["options"], message: "Two choices are the same." });
});
