"use client";

import { useEffect, useState, useSyncExternalStore } from "react";
import Link from "next/link";
import type { AssistantMessage } from "@meno/api-client";
import { Button, Callout, Card, PageHeader, Skeleton, Textarea } from "@meno/ui";
import { assistantQuestionForm } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAsk, useAssistantConversation, useAssistantHome, useHideConversation, useRateAnswer } from "../queries";
import { AnswerCard } from "./AnswerCard";

const online = {
  subscribe: (l: () => void) => { window.addEventListener("online", l); window.addEventListener("offline", l); return () => { window.removeEventListener("online", l); window.removeEventListener("offline", l); }; },
  get: () => navigator.onLine,
};

/**
 * The assistant (/assistant; AIA-01): ask about your own shop in plain words. Answers are read-only, with the figures shown as tables from the services (the words never add numbers of their own).
 * Enter sends, Shift+Enter makes a new line. Needs the internet. Needs assistant.chat.use.
 */
export function AssistantScreen() {
  const permissions = usePermissions();
  const canUse = permissions.has("assistant.chat.use");
  const isOnline = useSyncExternalStore(online.subscribe, online.get, () => true);
  const home = useAssistantHome(canUse);
  const [conversation, setConversation] = useState(() => crypto.randomUUID());
  const [started, setStarted] = useState(false);
  const chat = useAssistantConversation(started ? conversation : "");
  const ask = useAsk();
  const rate = useRateAnswer();
  const hide = useHideConversation();
  const [text, setText] = useState("");
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [link, setLink] = useState<string | null>(null);
  const [key, setKey] = useState(() => crypto.randomUUID());
  useEffect(() => { setLink(null); }, [conversation]);
  const header = <PageHeader eyebrow="Help" title="Assistant" description="Ask about your sales, stock and expiry. It can only read; it can't change anything." />;
  if (!permissions.isPending && !canUse) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don&rsquo;t have permission to use the assistant. Ask the business owner if you need it.</Callout></div>;
  const d = home.data;
  const submit = (question: string) => {
    const check = assistantQuestionForm.safeParse({ text: question });
    if (!check.success) { setFieldError(check.error.issues[0]?.message ?? "Ask a question."); return; }
    setFieldError(null);
    ask.mutate({ conversationId: conversation, key, text: question.trim() }, {
      onSuccess: (answer) => { setStarted(true); setText(""); setKey(crypto.randomUUID()); setLink(answer.link ?? null); },
    });
  };
  const messages: AssistantMessage[] = chat.data?.messages ?? [];
  const off = !isOnline || !d?.enabled || !d.providerReady;
  return (
    <div className="flex max-w-3xl flex-col gap-4" data-testid="assistant">
      {header}
      {!isOnline && <Callout tone="warning">Needs internet. Everything else keeps working.</Callout>}
      {home.isError && <Callout tone="critical">{problemMessage(home.error, "Couldn’t load the assistant.")}</Callout>}
      {home.isPending && <Skeleton className="h-40" />}
      {d && !d.enabled && <Callout tone="info" data-testid="assistant-off">The assistant isn&rsquo;t switched on. {permissions.has("assistant.settings.manage") ? <Link className="underline" href="/admin/assistant/">Switch it on in settings</Link> : "The business owner can switch it on."}</Callout>}
      {d && d.enabled && !d.providerReady && <Callout tone="warning">The assistant isn&rsquo;t available on this server yet.</Callout>}
      <div className="flex flex-wrap items-center gap-2">
        <Button variant="outline" size="sm" onClick={() => { setConversation(crypto.randomUUID()); setStarted(false); }} data-testid="assistant-new">New conversation</Button>
        {(d?.conversations ?? []).slice(0, 5).map((c) => (
          <Button key={c.id} variant="ghost" size="sm" onClick={() => { setConversation(c.id ?? ""); setStarted(true); }}>{(c.title ?? "").slice(0, 30)}</Button>
        ))}
        {started && <Button variant="ghost" size="sm" onClick={() => hide.mutate(conversation, { onSuccess: () => { setConversation(crypto.randomUUID()); setStarted(false); } })}>Remove</Button>}
      </div>
      {!started && d?.enabled && (
        <div className="flex flex-wrap gap-2" data-testid="assistant-suggestions">
          {(d.suggestions ?? []).map((s) => <Button key={s} variant="outline" size="sm" disabled={off || ask.isPending} onClick={() => submit(s)}>{s}</Button>)}
        </div>
      )}
      <div className="flex flex-col gap-3" aria-live="polite" data-testid="assistant-thread">
        {messages.map((m) => (m.role === "USER" ? (
          <p key={m.id} className="self-end rounded-card border border-hair bg-raised px-3 py-2 text-[13.5px] text-ink">{m.text}</p>
        ) : (
          <Card key={m.id} className="flex flex-col gap-3 p-4">
            <p className="whitespace-pre-wrap text-[13.5px] text-ink">{m.text}</p>
            {(m.cards ?? []).map((c, i) => <AnswerCard key={i} card={c} />)}
            <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
              <span className="flex-1">{(m.toolsUsed ?? []).length ? `Data used: ${(m.cards ?? []).map((c) => c.title).join("; ")}` : "No figures were looked up."}</span>
              <Button variant="ghost" size="sm" aria-label="Helpful" aria-pressed={m.rating === 1} onClick={() => rate.mutate({ id: m.id ?? "", rating: m.rating === 1 ? 0 : 1 })}>👍</Button>
              <Button variant="ghost" size="sm" aria-label="Not helpful" aria-pressed={m.rating === -1} onClick={() => rate.mutate({ id: m.id ?? "", rating: m.rating === -1 ? 0 : -1 })}>👎</Button>
            </div>
          </Card>
        )))}
        {ask.isPending && <Skeleton className="h-24" />}
        {link && <Link className="text-[13px] underline" href={link}>Open the dashboard</Link>}
      </div>
      {ask.isError && <Callout tone="critical" data-testid="assistant-error">{problemMessage(ask.error, "Couldn’t get an answer. Try again.")}</Callout>}
      <div className="flex flex-col gap-2">
        <Textarea aria-label="Your question" rows={3} value={text} disabled={off} onChange={(e) => setText(e.target.value)} data-testid="assistant-input"
          onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); if (!ask.isPending) submit(text); } }} />
        {fieldError && <p role="alert" className="text-[12.5px] text-critical">{fieldError}</p>}
        <div className="flex flex-wrap items-center gap-3">
          <Button onClick={() => submit(text)} loading={ask.isPending} disabled={off} data-testid="assistant-send">Ask</Button>
          {d && <span className="text-[12.5px] text-ink-3">{d.questionsLeft} questions left today</span>}
        </div>
      </div>
    </div>
  );
}
