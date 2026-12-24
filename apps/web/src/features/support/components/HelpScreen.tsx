"use client";

import { useState } from "react";
import { Button, Callout, Card, Field, Input, PageHeader, SearchInput, Select, Skeleton, Textarea } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useHelpCentre, useOpenTicket } from "../queries";
import { Tickets } from "./Tickets";

/** /help (ADM-11, ADM-17): help articles and tickets to the Marunthagam team. */
export function HelpScreen() {
  const help = useHelpCentre();
  const open = useOpenTicket();
  const [search, setSearch] = useState("");
  const [subject, setSubject] = useState("");
  const [priority, setPriority] = useState("");
  const [body, setBody] = useState("");
  const term = search.trim().toLowerCase();
  const articles = (help.data?.articles ?? []).filter((a) => !term || `${a.title} ${a.body} ${a.category}`.toLowerCase().includes(term));
  const chosen = help.data?.priorities?.find((p) => p.priority === priority);
  const ready = subject.trim() && priority && body.trim();
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Help & support" description="Read the answers, or ask the Marunthagam team." />
      {help.isError && <Callout tone="critical">{problemMessage(help.error, "Couldn't load the help centre.")}</Callout>}
      {help.isPending && <Skeleton className="h-32" />}
      <SearchInput label="Search help" placeholder="Search help" value={search} onChange={setSearch} />
      {help.data && articles.length === 0 && <p className="text-[12.5px] text-ink-3">No article matches.</p>}
      {articles.map((a) => (
        <Card key={a.slug} className="p-4">
          <details>
            <summary className="cursor-pointer text-[13.5px] text-ink">{`${a.category} · ${a.title}`}</summary>
            <p className="mt-2 text-[13px] text-ink-3">{a.body}</p>
          </details>
        </Card>
      ))}
      <Card className="p-4">
        <form
          className="flex flex-col gap-3"
          noValidate
          data-testid="new-ticket"
          onSubmit={(e) => {
            e.preventDefault();
            if (ready)
              open.mutate(
                { subject, priority, body },
                {
                  onSuccess: () => {
                    setSubject("");
                    setBody("");
                  },
                },
              );
          }}
        >
          <h2 className="text-[14px] font-medium text-ink">New ticket</h2>
          <Field label="Subject">
            <Input maxLength={150} value={subject} onChange={(e) => setSubject(e.target.value)} />
          </Field>
          <Field label="Priority" hint={chosen ? `We aim to reply within ${chosen.responseHours} hours and fix within ${chosen.resolveHours} hours.` : undefined}>
            <Select value={priority} onValueChange={setPriority} placeholder="Choose a priority" options={(help.data?.priorities ?? []).map((p) => ({ value: p.priority ?? "", label: p.label ?? "" }))} />
          </Field>
          <Field label="What happened" hint="Do not include patient details.">
            <Textarea rows={4} maxLength={4000} value={body} onChange={(e) => setBody(e.target.value)} />
          </Field>
          {open.isError && <Callout tone="critical">{problemMessage(open.error, "Couldn't open the ticket.")}</Callout>}
          <div>
            <Button type="submit" size="sm" loading={open.isPending} disabled={!ready}>
              Send to Marunthagam
            </Button>
          </div>
        </form>
      </Card>
      <h2 className="text-[14px] font-medium text-ink">Your tickets</h2>
      <Tickets staff={false} />
    </div>
  );
}
