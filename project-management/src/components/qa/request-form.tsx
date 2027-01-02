"use client";

import { Play, RotateCcw } from "lucide-react";
import { toast } from "sonner";
import { Button, Input, Label, Skeleton, Textarea } from "@/components/ui";
import type { QaRequest } from "@/lib/qa-cases";
import type { Attachment, Draft } from "@/lib/qa-send";
import { readFile } from "./sender";

const MAX_FILE = 5_000_000;

/** The request every check of this endpoint sends. All of it can be changed before sending. */
export function RequestForm({ spec, draft, error, running, file, onChange, onFile, onRefill, onRunAll, onMake, extra }: { spec: QaRequest; draft: Draft | null; error: string; running: boolean; file?: Attachment; onChange: (d: Draft) => void; onFile: (f?: Attachment) => void; onRefill: () => void; onRunAll: () => void; onMake?: () => void; extra: React.ReactNode }) {
  const need = new Set(draft?.missing ?? []);
  const set = (part: "path" | "query" | "headers", name: string, v: string) => draft && onChange({ ...draft, [part]: { ...draft[part], [name]: v } });
  const fields = (part: "path" | "query" | "headers", title: string) =>
    draft &&
    Object.keys(draft[part]).length > 0 && (
      <fieldset>
        <legend className="mb-2 text-[12.5px] font-medium text-ink-3">{title}</legend>
        <div className="grid gap-3 sm:grid-cols-2">
          {Object.entries(draft[part]).map(([name, v]) => (
            <label key={name} className="block min-w-0">
              <Label className="font-mono">
                {name.replace(/^form\./, "")}
                {spec.query.includes(`${name}*`) && part === "query" ? " (required)" : ""}
              </Label>
              <Input className="h-8 font-mono text-[12.5px]" value={v} onChange={(e) => set(part, name, e.target.value)} placeholder={need.has(name) ? "No record yet: type a value" : ""} />
            </label>
          ))}
        </div>
      </fieldset>
    );
  return (
    <section className="card mb-4 p-4">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-[13.5px] font-medium">Request</h3>
        <div className="flex flex-wrap gap-2">
          {extra}
          <Button onClick={onRefill} disabled={running}>
            <RotateCcw className="size-3.5" /> Fill in again
          </Button>
          <Button variant="primary" onClick={onRunAll} disabled={!draft || running}>
            <Play className="size-3.5" /> {running ? "Sending…" : "Run all checks"}
          </Button>
        </div>
      </div>
      {error && <p role="alert" className="text-[13px] text-critical">{error}</p>}
      {!draft && !error && <Skeleton className="h-24" />}
      {draft && (
        <div className="space-y-4">
          {/\/auth\/|password|sessions|security|delete-account|account-deletion/.test(spec.path) && spec.method !== "GET" && (
            <p className="at-amber tint rounded-ctl px-3 py-2 text-[13px]">This can change or end the shared sign-in. If nobody can sign in afterwards, an admin can start a new business in How to test.</p>
          )}
          {draft.missing.length > 0 && <p className="at-amber tint rounded-ctl px-3 py-2 text-[13px]">The test business has no record for {draft.missing.join(", ")} yet. Make one first, or type the value.{" "}
            {onMake && <button type="button" className="underline" onClick={onMake}>Make one now</button>}
          </p>}
          {fields("path", spec.upload ? "Address and form values" : "Address values")}
          {fields("query", "Query values (empty ones are left out)")}
          <p className="text-[12.5px] text-ink-3">{spec.open ? "This endpoint is public, so no sign-in is sent." : "Authorization is added for you: business A is signed in."}</p>
          {fields("headers", "Headers")}
          {spec.upload && (
            <label className="block">
              <Label>File (up to 5 MB)</Label>
              <input
                type="file"
                className="text-[13px]"
                onChange={async (e) => {
                  const f = e.target.files?.[0];
                  if (f && f.size > MAX_FILE) {
                    e.target.value = "";
                    onFile(undefined);
                    return void toast.error("Choose a file up to 5 MB.");
                  }
                  onFile(f && (await readFile(f).catch(() => undefined)));
                }}
              />
              {file && <span className="text-[12px] text-ink-3">{file.name}</span>}
            </label>
          )}
          {spec.body !== null && (
            <label className="block">
              <Label>Body (JSON)</Label>
              <Textarea spellCheck={false} rows={Math.min(18, draft.body.split("\n").length + 1)} className="font-mono text-[12px]" value={draft.body} onChange={(e) => onChange({ ...draft, body: e.target.value })} />
            </label>
          )}
        </div>
      )}
    </section>
  );
}
