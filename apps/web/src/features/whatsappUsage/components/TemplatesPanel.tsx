"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { WhatsAppTemplate } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Field, Input, Select, Textarea, type DataColumn } from "@marunthagam/ui";
import { whatsappTemplateForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useCreateTemplate, useDeleteTemplate, useUpdateTemplate, useWhatsAppSummary, useWhatsAppTemplates } from "../queries";
import { STATUS_LABEL, STATUS_TINT } from "../utils";
import { TemplateLibrary } from "./TemplateLibrary";

/** The templates the business uses and where each stands at Meta (draft, waiting, approved, rejected with the reason, paused). A message's category, and so its cost, follows its template's category. */
export function TemplatesPanel() {
  const list = useWhatsAppTemplates();
  const summary = useWhatsAppSummary("");
  const remove = useDeleteTemplate();
  const [editing, setEditing] = useState<WhatsAppTemplate | "new" | null>(null);
  const [deleting, setDeleting] = useState<WhatsAppTemplate | null>(null);
  const canManage = summary.data?.canManage ?? false;
  const columns: DataColumn<WhatsAppTemplate>[] = [
    { id: "name", header: "Template", track: "minmax(0,1.4fr)", cell: (t) => <><span className="block truncate font-mono text-[13px] text-ink">{t.name}</span><span className="block text-[12.5px] text-ink-3">{t.language}</span></> },
    { id: "cat", header: "Category", track: "minmax(0,1fr)", className: "text-ink-2", cell: (t) => (summary.data?.categories ?? []).find((c) => c.code === t.category)?.label ?? t.category },
    { id: "status", header: "Status", track: "minmax(0,1.4fr)", cell: (t) => <><Badge tint={STATUS_TINT[t.status ?? "DRAFT"]}>{STATUS_LABEL[t.status ?? "DRAFT"]}</Badge>{t.rejectionReason && <span className="mt-0.5 block text-[12px] text-ink-3">{t.rejectionReason}</span>}</> },
    ...(canManage ? [{ id: "act", header: "", track: "160px", className: "text-right", cell: (t: WhatsAppTemplate) => (
      <span className="flex justify-end gap-2">
        <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setEditing(t); }} data-testid="wa-template-edit">Change</Button>
        <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setDeleting(t); }} data-testid="wa-template-delete">Remove</Button>
      </span>) }] : []),
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="wa-templates">
      {canManage && <div><Button onClick={() => setEditing("new")} data-testid="wa-template-new">Add a template</Button></div>}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the templates.")}</Callout> : (
        <DataList items={list.data ?? []} getKey={(t) => t.id ?? ""} columns={columns}
          stacked={(t) => (<><span className="flex items-center gap-2"><span className="font-mono">{t.name}</span><Badge tint={STATUS_TINT[t.status ?? "DRAFT"]}>{STATUS_LABEL[t.status ?? "DRAFT"]}</Badge></span><span className="text-[12.5px] text-ink-3">{t.language} · {t.category}</span>{columns.find((c) => c.id === "act")?.cell(t)}</>)}
          loading={list.isPending} emptyTitle="No template is on the list." data-testid="wa-template-list" />
      )}
      <TemplateLibrary canManage={canManage} />
      {editing !== null && <TemplateSheet template={editing === "new" ? null : editing} categories={summary.data?.categories ?? []} statuses={summary.data?.statuses ?? []} onClose={() => setEditing(null)} />}
      <ConfirmDialog open={deleting !== null} onOpenChange={(o) => !o && setDeleting(null)} title="Remove this template?" description="Past messages keep their category and cost. New messages with this name use the default category." confirmLabel="Remove" tone="destructive" pending={remove.isPending}
        onConfirm={() => deleting && remove.mutate(deleting.id ?? "", { onSuccess: () => { toast.success("Template removed."); setDeleting(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t remove the template.")) })} />
    </div>
  );
}

function TemplateSheet({ template, categories, statuses, onClose }: { template: WhatsAppTemplate | null; categories: { code?: string; label?: string }[]; statuses: { code?: string; label?: string }[]; onClose: () => void }) {
  const create = useCreateTemplate();
  const update = useUpdateTemplate();
  const [id] = useState(() => template?.id ?? crypto.randomUUID());
  const [name, setName] = useState(template?.name ?? "");
  const [language, setLanguage] = useState(template?.language ?? "en");
  const [category, setCategory] = useState(template?.category ?? "UTILITY");
  const [status, setStatus] = useState(template?.status ?? "DRAFT");
  const [reason, setReason] = useState(template?.rejectionReason ?? "");
  const [text, setText] = useState(template?.body ?? "");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const found: Record<string, string> = {};
    const check = whatsappTemplateForm.safeParse({ name, language, category, status, rejectionReason: reason, body: text });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    const body = { id, name: name.trim(), language: language.trim(), category, status, rejectionReason: reason.trim() || undefined, body: text.trim() || undefined };
    const done = { onSuccess: () => { toast.success("Template saved."); onClose(); }, onError: (e: unknown) => setError(problemMessage(e, "Couldn’t save the template.")) };
    if (template) update.mutate({ id, version: template.version ?? 0, body }, done);
    else create.mutate(body, done);
  };
  return (
    <FormSheet open title={template ? "Change the template" : "Add a template"} onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="wa-template-form">
        {error && <Callout tone="critical" data-testid="wa-template-error">{error}</Callout>}
        <Field label="Template name" error={errors.name} hint="As registered with Meta: lower-case letters, digits, underscores." required><Input value={name} onChange={(e) => setName(e.target.value)} maxLength={80} disabled={Boolean(template)} data-testid="wa-template-name" /></Field>
        <Field label="Language" error={errors.language} required><Input value={language} onChange={(e) => setLanguage(e.target.value)} maxLength={10} disabled={Boolean(template)} /></Field>
        <Field label="Meta category" error={errors.category} required><Select value={category} onValueChange={setCategory} options={categories.map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} data-testid="wa-template-category" /></Field>
        <Field label="Approval status" error={errors.status} required><Select value={status} onValueChange={setStatus} options={statuses.map((s) => ({ value: s.code ?? "", label: STATUS_LABEL[s.code ?? ""] ?? s.label ?? "" }))} data-testid="wa-template-status" /></Field>
        {status === "REJECTED" && <Field label="Why it was rejected" optional error={errors.rejectionReason}><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} /></Field>}
        <Field label="Message text" optional error={errors.body} hint="Needed to send through a linked phone. {{1}}, {{2}} are filled in, usually the name first."><Textarea value={text} onChange={(e) => setText(e.target.value)} maxLength={1024} rows={4} data-testid="wa-template-body" /></Field>
        <div className="flex justify-end"><Button onClick={submit} loading={create.isPending || update.isPending} data-testid="wa-template-save">Save</Button></div>
      </div>
    </FormSheet>
  );
}
