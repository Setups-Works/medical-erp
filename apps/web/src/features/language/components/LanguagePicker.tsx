"use client";

import { toast } from "sonner";
import { Select } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useMyLanguage, useSetMyLanguage } from "../queries";

const BUSINESS = "BUSINESS";

/** A person's own screen language, in the account menu (PLT-18). */
export function LanguagePicker() {
  const mine = useMyLanguage().data;
  const save = useSetMyLanguage();
  if (!mine || (mine.choices?.length ?? 0) < 2) return null;
  const change = (v: string) => save.mutate(v === BUSINESS ? null : v, { onError: (e) => toast.error(problemMessage(e, "Couldn’t change the language.")) });
  return (
    <div className="flex flex-col gap-1.5 border-b border-line px-2.5 py-2.5" data-testid="language-picker">
      <span className="text-[12px] text-ink-3">Language</span>
      <Select aria-label="Language" value={mine.own ?? BUSINESS} onValueChange={change} disabled={save.isPending} options={[{ value: BUSINESS, label: "Same as the business" }, ...(mine.choices ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))]} />
      <p className="text-[12px] text-ink-4">Some text stays in English for now, and so do printed papers.</p>
    </div>
  );
}
