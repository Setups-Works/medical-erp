"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { JournalTemplate } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { narrationTemplateForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useJournalTemplates, useSaveTemplate } from "../queries";
import { KIND_LABEL } from "../labels";

const ANY = "ANY";

/** Narration templates (ACX-01): text a person picks to fill a voucher's narration, for one kind of voucher or all. Add, change and switch off; the form offers the active ones. */
export function NarrationTemplatesTab({ canManage }: { canManage: boolean }) {
  const templates = useJournalTemplates();
  const [editing, setEditing] = useState<JournalTemplate | "new" | null>(null);
  return (
    <div className="flex flex-col gap-3" data-testid="journal-templates">
      {canManage && <div><Button onClick={() => setEditing("new")} data-testid="template-add">Add a template</Button></div>}
      {templates.isError ? <Callout tone="critical">{problemMessage(templates.error, "Couldn’t load the templates.")}</Callout> : templates.isPending ? <Skeleton className="h-24" /> : (templates.data ?? []).length === 0 ? (
        <p className="text-[13px] text-ink-3" data-testid="templates-empty">No template yet. Add the narrations you type often, like &ldquo;Month-end provision&rdquo;.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
          {(templates.data ?? []).map((t) => (
            <li key={t.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5" data-testid="template-row">
              <span className="min-w-0 flex-1 basis-56"><span className="block text-[13.5px] text-ink">{t.name}</span><span className="block truncate text-[12.5px] text-ink-3">{t.text}</span></span>
              <Badge tint="slate">{t.kind ? (KIND_LABEL[t.kind] ?? t.kind) : "Every kind"}</Badge>
              {!t.active && <Badge tint="slate">Off</Badge>}
              {canManage && <Button size="sm" variant="outline" onClick={() => setEditing(t)} data-testid="template-edit">Change</Button>}
            </li>
          ))}
        </ul>
      )}
      <FormSheet open={editing !== null} title={editing === "new" ? "Add a narration template" : "Change the template"} onClose={() => setEditing(null)}>{editing && <TemplateForm template={editing === "new" ? null : editing} onDone={() => setEditing(null)} />}</FormSheet>
    </div>
  );
}

function TemplateForm({ template, onDone }: { template: JournalTemplate | null; onDone: () => void }) {
  const save = useSaveTemplate();
  const [kind, setKind] = useState(template?.kind ?? ANY);
  const [name, setName] = useState(template?.name ?? "");
  const [text, setText] = useState(template?.text ?? "");
  const [active, setActive] = useState(template?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = narrationTemplateForm.safeParse({ kind, name, text });
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    save.mutate({ id: template?.id, version: template?.version, body: { kind: kind === ANY ? undefined : kind, name: name.trim(), text: text.trim(), active } }, { onSuccess: () => { toast.success("Template saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the template.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="template-form">
      {error && <Callout tone="critical" data-testid="template-error">{error}</Callout>}
      <Field label="Name" error={errors.name} required><Input value={name} onChange={(e) => setName(e.target.value)} maxLength={60} data-testid="template-name" /></Field>
      <Field label="For" error={errors.kind}><Select value={kind} onValueChange={setKind} options={[{ value: ANY, label: "Every kind" }, ...Object.entries(KIND_LABEL).map(([value, label]) => ({ value, label }))]} /></Field>
      <Field label="Narration" error={errors.text} required><Input value={text} onChange={(e) => setText(e.target.value)} maxLength={200} data-testid="template-text" /></Field>
      <div className="flex justify-end gap-2">
        {template && <Button variant="outline" onClick={() => setActive(!active)}>{active ? "Switch off" : "Switch on (then save)"}</Button>}
        <Button onClick={submit} loading={save.isPending} data-testid="template-save">Save</Button>
      </div>
    </div>
  );
}
