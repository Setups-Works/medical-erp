"use client";

import { useMemo, useState } from "react";
import type { ApiKeyScope } from "@marunthagam/api-client";
import { Badge, Button, Callout, SearchInput, Sheet, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { callExample, callsOf, searchCalls, type Call, type FieldRow } from "../openApi";
import { usePublicApi } from "../queries";

/** Every call a key can make: search, open one for its fields, or download the whole description. */
export function PortalCalls({ origin, scopes }: { origin: string; scopes: ApiKeyScope[] }) {
  const description = usePublicApi(true);
  const [text, setText] = useState("");
  const [open, setOpen] = useState<Call | null>(null);
  const calls = useMemo(() => callsOf(description.data ?? {}), [description.data]);
  const shown = searchCalls(calls, text);
  const label = (code: string) => scopes.find((s) => s.code === code)?.label ?? code;

  function download() {
    const url = URL.createObjectURL(new Blob([JSON.stringify(description.data, null, 2)], { type: "application/json" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "marunthagam-api-v1.json";
    a.click();
    URL.revokeObjectURL(url);
  }

  if (description.isError) return <Callout tone="critical">{problemMessage(description.error, "Couldn’t load the list of calls.")}</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-3">
        <div className="w-full sm:w-auto"><SearchInput label="Search calls" placeholder="Search calls" value={text} onChange={setText} /></div>
        <Button variant="outline" disabled={!description.data} onClick={download}>Download OpenAPI file</Button>
      </div>
      <p className="text-[13px] text-ink-3">The file works with Postman and with tools that write client code.</p>
      {description.isPending && <Skeleton className="h-48" />}
      {description.data && !shown.length && <p className="text-[13.5px] text-ink-3">No call matches.</p>}
      {scopes.map((s) => {
        const mine = shown.filter((c) => c.scopes.includes(s.code ?? ""));
        return mine.length ? (
          <section key={s.code} className="flex flex-col gap-1.5">
            <h2 className="flex flex-wrap items-center gap-2 text-[14px] font-medium text-ink"><span>{s.label}</span><code className="text-[12px] font-normal text-ink-3" translate="no">{s.code}</code></h2>
            <ul className="divide-y divide-line overflow-hidden rounded-card bg-raised shadow-[0_0_0_1px_var(--line)]">
              {mine.map((c) => (
                <li key={c.id}>
                  <Button variant="ghost" className="flex h-auto w-full flex-wrap items-center justify-start gap-x-3 gap-y-1 whitespace-normal rounded-none px-3.5 py-2.5 text-left font-normal pointer-coarse:h-auto" onClick={() => setOpen(c)}>
                    <span className="w-11 shrink-0"><Badge tint={c.method === "GET" ? "blue" : "amber"}>{c.method}</Badge></span>
                    <code className="min-w-0 break-all text-[12.5px] text-ink" translate="no">{c.path}</code>
                    <span className="text-[13px] text-ink-3 sm:ml-auto">{c.summary}</span>
                  </Button>
                </li>
              ))}
            </ul>
          </section>
        ) : null;
      })}
      <Sheet open={open !== null} onOpenChange={(o) => !o && setOpen(null)} title={open?.summary ?? "Call"} description={open ? `${open.method} ${open.path}` : undefined}>
        {open && (
          <div className="flex flex-col gap-5 text-[13.5px] text-ink-2" data-testid="call-details">
            <p>{`The key needs: ${open.scopes.map(label).join(", or ")}.`}</p>
            <pre className="overflow-x-auto rounded-tile bg-sunken p-3 font-mono text-[12px] text-ink" tabIndex={0} aria-label="Example call" translate="no">{callExample(origin, open)}</pre>
            <Fields title="You can send" rows={open.parameters} />
            <Fields title="Body" rows={open.body} />
            <Fields title="Answer" rows={open.answer} />
            {open.errors.length > 0 && (
              <section className="flex flex-col gap-2">
                <h3 className="text-[14px] font-medium text-ink">Errors</h3>
                <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5" translate="no">
                  {open.errors.map((e) => <div key={e.status} className="contents"><dt className="font-mono text-[12.5px]">{e.status}</dt><dd className="break-words text-[12.5px] text-ink-3">{e.codes}</dd></div>)}
                </dl>
              </section>
            )}
          </div>
        )}
      </Sheet>
    </div>
  );
}

function Fields({ title, rows }: { title: string; rows: FieldRow[] }) {
  if (!rows.length) return null;
  return (
    <section className="flex flex-col gap-2">
      <h3 className="text-[14px] font-medium text-ink">{title}</h3>
      <ul className="flex flex-col divide-y divide-line">
        {rows.map((f, i) => (
          <li key={`${f.name}-${i}`} className="py-1.5" style={{ paddingLeft: `${f.depth * 16}px` }}>
            <span className="flex flex-wrap items-baseline gap-x-2">
              <code className="break-all text-[12.5px] text-ink" translate="no">{f.name}</code>
              <span className="text-[12px] text-ink-3" translate="no">{f.type}</span>
              {f.required && <span className="text-[12px] text-ink-3">Required</span>}
            </span>
            {f.note && <span className="block text-[12.5px] text-ink-3">{f.note}</span>}
          </li>
        ))}
      </ul>
    </section>
  );
}
