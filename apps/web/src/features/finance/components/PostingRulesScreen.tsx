"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { PostingRuleEvent, PostingRuleRole } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, ReportPage, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { postingRuleForm, postingStartProblem } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddPostingRule, usePostingRules, useRemovePostingRule } from "../booksQueries";
import { BooksGate } from "./BooksGate";

type Target = { event: PostingRuleEvent; role: PostingRuleRole };

/**
 * Posting rules (/finance/posting-rules, ACX-17 + ACC-04): for each document event (sale, sales return, purchase, purchase return, interest note; receipts,
 * payments and expense entries use the ledger of the payment mode or the one you pick), which system ledger each part of the voucher lands in. The platform's
 * defaults apply until you add a rule of your own from a date (today or later); vouchers already posted never change, and a voucher uses the rule in force on
 * its document's date. Posting is refused when no rule applies. Needs accounting.posting.view; changing needs accounting.posting.manage.
 */
export function PostingRulesScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.posting.view");
  const canManage = permissions.has("accounting.posting.manage");
  const rules = usePostingRules(canView);
  const remove = useRemovePostingRule();
  const [target, setTarget] = useState<Target | null>(null);
  const header = { eyebrow: "Finance", title: "Posting rules", description: "Which ledger each part of a sale, purchase, return and interest note posts to, and from which day." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the posting rules. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = rules.data;
  return (
    <ReportPage {...header}>
      <BooksGate>
        <div className="flex flex-col gap-4" data-testid="posting-rules">
          {rules.isError ? (
            <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void rules.refetch()}>Try again</Button>}>{problemMessage(rules.error, "Couldn't load the posting rules.")}</Callout>
          ) : !d ? (
            <Skeleton className="h-48" />
          ) : (
            d.events?.map((e) => (
              <Card key={e.event} className="flex flex-col gap-2 p-4" data-testid="posting-event">
                <h2 className="text-[14px] font-semibold text-ink">{e.label}</h2>
                {e.note && <p className="text-[12.5px] text-ink-3">{e.note}</p>}
                {(e.roles ?? []).length > 0 && (
                  <ul className="flex flex-col divide-y divide-line">
                    {(e.roles ?? []).map((r) => (
                      <li key={r.role} className="flex flex-col gap-1 py-2" data-testid="posting-role">
                        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                          <span className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">{r.label}</span>
                          <span className="text-[13.5px] text-ink">{r.current?.ledgerName}</span>
                          <span className="font-mono text-[12px] text-ink-3">{r.current?.ledgerCode}</span>
                          <Badge tint={r.current?.own ? "green" : "slate"}>{r.current?.own ? `Yours · from ${formatDate(r.current.effectiveFrom ?? "")}` : "Default"}</Badge>
                          {canManage && <Button size="sm" variant="outline" aria-label={`Change where ${r.label} of ${e.label} posts`} onClick={() => setTarget({ event: e, role: r })} data-testid="posting-change">Change</Button>}
                        </div>
                        {(r.upcoming ?? []).map((u) => (
                          <div key={u.id} className="flex items-center gap-3 pl-3 text-[12.5px] text-ink-2" data-testid="posting-upcoming">
                            <span>From {formatDate(u.effectiveFrom ?? "")}: {u.ledgerName}</span>
                            {canManage && <Button size="sm" variant="ghost" onClick={() => remove.mutate(u.id ?? "", { onSuccess: () => toast.success("Rule removed."), onError: (err) => toast.error(problemMessage(err, "Couldn’t remove the rule.")) })} data-testid="posting-remove">Remove</Button>}
                          </div>
                        ))}
                        {(r.history ?? []).length > 0 && <p className="pl-3 text-[12px] text-ink-3">Before: {(r.history ?? []).map((h) => `${h.ledgerName} (from ${formatDate(h.effectiveFrom ?? "")})`).join(", ")}</p>}
                      </li>
                    ))}
                  </ul>
                )}
              </Card>
            ))
          )}
          <p className="text-[12.5px] text-ink-3">Posting is refused if no rule applies. The defaults are a starting template: ask your accountant to check them. Posted vouchers never change.</p>
        </div>
      </BooksGate>
      <FormSheet open={target !== null} title={target ? `${target.role.label} of ${target.event.label}` : ""} onClose={() => setTarget(null)}>
        {target && d && <RuleForm target={target} ledgers={d.ledgers ?? []} today={d.today ?? ""} onDone={() => setTarget(null)} />}
      </FormSheet>
    </ReportPage>
  );
}

function RuleForm({ target, ledgers, today, onDone }: { target: Target; ledgers: { code?: string; name?: string; kind?: string }[]; today: string; onDone: () => void }) {
  const add = useAddPostingRule();
  const [ledgerCode, setLedgerCode] = useState("");
  const [effectiveFrom, setFrom] = useState(today);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const allowed = target.role.allowedKinds ?? [];
  const options = ledgers.filter((l) => allowed.includes(l.kind ?? "")).map((l) => ({ value: l.code ?? "", label: `${l.name} (${l.code})` }));
  const submit = () => {
    const check = postingRuleForm.safeParse({ ledgerCode, effectiveFrom });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    else {
      const problem = postingStartProblem(effectiveFrom, today);
      if (problem) found.effectiveFrom = problem;
    }
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    add.mutate({ event: target.event.event ?? "", role: target.role.role ?? "", ledgerCode, effectiveFrom }, { onSuccess: () => { toast.success("Rule saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the rule.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="posting-form">
      {error && <Callout tone="critical" data-testid="posting-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">Now: {target.role.current?.ledgerName}. Only {allowed.join(" or ").toLowerCase()} ledgers fit this part. Vouchers already posted do not change.</p>
      <Field label="Post to" error={errors.ledgerCode} required>
        <Select value={ledgerCode} onValueChange={setLedgerCode} options={options} placeholder="Choose a ledger" data-testid="posting-ledger" />
      </Field>
      <Field label="From" error={errors.effectiveFrom} required>
        <DatePicker value={effectiveFrom} onChange={setFrom} min={today} />
      </Field>
      <div className="flex justify-end"><Button onClick={submit} loading={add.isPending} data-testid="posting-save">Save rule</Button></div>
    </div>
  );
}
