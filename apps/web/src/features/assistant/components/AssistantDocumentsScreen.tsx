"use client";

import { useState } from "react";
import Link from "next/link";
import { toast } from "sonner";
import type { AssistantDocument } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, ConfirmDialog, DataTable, Field, Input, PageHeader, Skeleton, formatCount, formatDate, type TableColumn } from "@marunthagam/ui";
import { assistantDocumentForm, assistantDocumentQuery, assistantDocumentTitle } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddDocument, useAssistantDocuments, useDocumentSearch, useRemoveDocument, useRenameDocument, useSetDocumentSearch } from "../queries";

/**
 * Store documents (/admin/assistant/documents; AIA-12): the business's procedures, policies and supplier terms the assistant may search. Personal details are removed before the text is kept or sent; the file itself
 * is not stored. The owner switches the search on; adding and removing needs assistant.documents.manage.
 */
export function AssistantDocumentsScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("assistant.documents.manage");
  const library = useAssistantDocuments(canManage);
  const header = <PageHeader eyebrow="Administration" title="Assistant documents" description="Procedures, policies and supplier terms the assistant may search." />;
  const setSearch = useSetDocumentSearch();
  const rename = useRenameDocument();
  const remove = useRemoveDocument();
  const [editing, setEditing] = useState<{ id: string; title: string; version: number } | null>(null);
  const [removing, setRemoving] = useState<AssistantDocument | null>(null);
  const [error, setError] = useState<string | null>(null);
  if (!permissions.isPending && !canManage) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don&rsquo;t have permission to manage these documents.</Callout></div>;
  const d = library.data;
  const fail = (e: unknown) => setError(problemMessage(e, "Couldn’t save. Try again."));
  const saveTitle = () => {
    if (!editing) return;
    const check = assistantDocumentTitle.safeParse(editing.title);
    if (!check.success) { setError(check.error.issues[0]?.message ?? null); return; }
    setError(null);
    rename.mutate({ ...editing, title: editing.title.trim() }, { onSuccess: () => { setEditing(null); toast.success("Renamed."); }, onError: fail });
  };
  const columns: TableColumn<AssistantDocument>[] = [
    { key: "title", header: "Document", cell: (r) => (editing?.id === r.id ? (
      <Input aria-label="New title" value={editing?.title ?? ""} autoFocus data-testid="doc-rename" onChange={(e) => setEditing({ id: r.id ?? "", version: r.version ?? 0, title: e.target.value })}
        onKeyDown={(e) => { if (e.key === "Enter") saveTitle(); if (e.key === "Escape") setEditing(null); }} />
    ) : <span>{r.title}<span className="block text-[12.5px] text-ink-3">{r.fileName}</span></span>) },
    { key: "pages", header: "Pages", numeric: true, cell: (r) => formatCount(r.pages ?? 0) },
    { key: "how", header: "Search", cell: (r) => (r.meaningSearch ? "By meaning" : "By words") },
    { key: "added", header: "Added", cell: (r) => `${r.addedAt ? formatDate(r.addedAt.slice(0, 10)) : ""}${r.addedBy ? ` by ${r.addedBy}` : ""}` },
    { key: "actions", header: "Actions", cell: (r) => (
      <span className="flex flex-wrap gap-2">
        {editing?.id === r.id
          ? <Button size="sm" onClick={saveTitle} loading={rename.isPending}>Save title</Button>
          : <Button variant="outline" size="sm" onClick={() => setEditing({ id: r.id ?? "", title: r.title ?? "", version: r.version ?? 0 })}>Rename</Button>}
        <Button variant="ghost" size="sm" onClick={() => setRemoving(r)}>Remove</Button>
      </span>
    ) },
  ];
  return (
    <div className="flex max-w-4xl flex-col gap-4" data-testid="ai-documents">
      {header}
      {library.isError && <Callout tone="critical">{problemMessage(library.error, "Couldn’t load the documents.")}</Callout>}
      {library.isPending && <Skeleton className="h-64" />}
      {d && !d.assistantEnabled && <Callout tone="info" data-testid="doc-assistant-off">Switch the assistant on first. <Link className="underline" href="/admin/assistant/">Assistant settings</Link></Callout>}
      {error && <Callout tone="critical" data-testid="doc-error">{error}</Callout>}
      {d && d.assistantEnabled && (
        <Card className="flex flex-col gap-2 p-4">
          <label className="flex items-start gap-2 text-[13.5px] text-ink-2">
            <Checkbox checked={setSearch.isPending ? setSearch.variables : (d.searchEnabled ?? false)} data-testid="doc-switch" disabled={setSearch.isPending || !permissions.has("assistant.settings.manage")} onChange={(e) => setSearch.mutate(e.target.checked, { onError: fail })} />
            Let the assistant search these documents. Their text, with personal details removed, is sent to the AI provider.
          </label>
          {!permissions.has("assistant.settings.manage") && <p className="text-[12.5px] text-ink-3">Only the business owner can change this.</p>}
          {!d.meaningSearchReady && <p className="text-[12.5px] text-ink-3" data-testid="doc-words-only">No embedding provider is set up on this server, so documents are searched by words.</p>}
        </Card>
      )}
      {d?.searchEnabled && <AddForm maxBytes={d.maxBytes ?? 0} />}
      {d && (
        <Card className="flex flex-col gap-2 p-4">
          <h2 className="text-[13.5px] font-medium text-ink">Documents ({formatCount(d.items?.length ?? 0)} of {formatCount(d.maxDocuments ?? 0)})</h2>
          <DataTable label="Documents" rows={d.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} emptyTitle="No documents yet." />
        </Card>
      )}
      {d?.searchEnabled && <TrySearch />}
      <ConfirmDialog open={removing !== null} onOpenChange={(o) => !o && setRemoving(null)} title="Remove this document?" description={`${removing?.title ?? ""} and its text are deleted. The assistant can no longer use it.`}
        confirmLabel="Remove" tone="destructive" pending={remove.isPending} onConfirm={() => remove.mutate(removing?.id ?? "", { onSuccess: () => { setRemoving(null); toast.success("Removed."); }, onError: (e) => { setRemoving(null); fail(e); } })} />
    </div>
  );
}

function AddForm({ maxBytes }: { maxBytes: number }) {
  const add = useAddDocument();
  const [title, setTitle] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [turn, setTurn] = useState(0);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = assistantDocumentForm(maxBytes).safeParse({ title, file: file ?? undefined });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0 || !file) return;
    add.mutate({ file, title: title.trim() }, {
      onSuccess: () => { setTitle(""); setFile(null); setTurn((t) => t + 1); toast.success("Added."); },
      onError: (e) => setError(problemMessage(e, "Couldn’t add the document. Try again.")),
    });
  };
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="doc-add">
      <h2 className="text-[13.5px] font-medium text-ink">Add a document</h2>
      <Field label="PDF or text file" error={errors.file}><Input key={turn} type="file" accept="application/pdf,text/plain,.pdf,.txt" data-testid="doc-file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></Field>
      <Field label="Title (optional)" error={errors.title}><Input value={title} onChange={(e) => setTitle(e.target.value)} data-testid="doc-title" /></Field>
      {error && <Callout tone="critical">{error}</Callout>}
      <div><Button onClick={submit} loading={add.isPending} data-testid="doc-upload">Add document</Button></div>
    </Card>
  );
}

function TrySearch() {
  const [text, setText] = useState("");
  const [query, setQuery] = useState("");
  const [error, setError] = useState<string | null>(null);
  const found = useDocumentSearch(query);
  const go = () => {
    const check = assistantDocumentQuery.safeParse(text);
    setError(check.success ? null : (check.error.issues[0]?.message ?? null));
    if (check.success) setQuery(check.data);
  };
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="doc-search">
      <h2 className="text-[13.5px] font-medium text-ink">Try a search</h2>
      <Field label="What the assistant would look for" error={error ?? undefined}><Input value={text} onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter") go(); }} data-testid="doc-query" /></Field>
      <div><Button variant="outline" onClick={go} loading={found.isFetching}>Search</Button></div>
      {found.isError && <Callout tone="critical">{problemMessage(found.error, "Couldn’t search.")}</Callout>}
      {found.data && found.data.length === 0 && <p className="text-[13px] text-ink-3">Nothing found.</p>}
      <ul className="flex flex-col gap-2">
        {(found.data ?? []).map((h, i) => (
          <li key={i} className="rounded-card border border-hair p-3 text-[13px] text-ink-2"><span className="block font-medium text-ink">{h.title}, page {h.page}</span>{h.snippet}</li>
        ))}
      </ul>
    </Card>
  );
}
