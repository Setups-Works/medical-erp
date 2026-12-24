"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import type { AssistantMessage } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Icon, Sheet, Skeleton, Textarea, cn } from "@marunthagam/ui";
import { assistantQuestionForm } from "@marunthagam/validation";
import { useOnline } from "@/hooks/useOnline";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAsk, useAssistantConversation, useAssistantHome, useHideConversation, useRateAnswer } from "../queries";
import { AnswerCard } from "./AnswerCard";
import { ChatList, type Chat } from "./ChatList";

/**
 * The assistant (/assistant; AIA-01): a chat about your own shop, with your earlier chats beside it. Answers are read-only, with the figures shown as tables from the services (the words never add numbers of their own).
 * Enter sends, Shift+Enter makes a new line. Needs the internet. Needs assistant.chat.use.
 */
export function AssistantScreen() {
  const permissions = usePermissions();
  const canUse = permissions.has("assistant.chat.use");
  const isOnline = useOnline();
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
  const [listOpen, setListOpen] = useState(false);
  const [removing, setRemoving] = useState<Chat | null>(null);
  const input = useRef<HTMLTextAreaElement>(null);
  const end = useRef<HTMLDivElement>(null);

  const d = home.data;
  const off = !isOnline || !d?.enabled || !d.providerReady;
  const messages: AssistantMessage[] = (started && chat.data?.messages) || [];
  // The question shows at once, and stays until the saved thread has arrived.
  const waiting = ask.isPending || (ask.isSuccess && started && chat.isPending);
  const pending = waiting ? ask.variables?.text : undefined;
  const empty = !started && !pending;

  useEffect(() => { if (!off) input.current?.focus(); }, [off, conversation]);
  useEffect(() => { if (messages.length || pending) end.current?.scrollIntoView({ block: "end" }); }, [messages.length, pending]);

  if (!permissions.isPending && !canUse) return <Callout tone="warning">You don&rsquo;t have permission to use the assistant. Ask the business owner if you need it.</Callout>;

  /** Also drops the answer still on its way for the chat being left, so it can't land in this one. */
  const open = (id: string, saved: boolean) => {
    ask.reset();
    setConversation(id);
    setStarted(saved);
    setText("");
    setKey(crypto.randomUUID());
    setFieldError(null);
    setLink(null);
    setListOpen(false);
  };
  const newChat = () => open(crypto.randomUUID(), false);
  const submit = (question: string) => {
    const check = assistantQuestionForm.safeParse({ text: question });
    if (!check.success) { setFieldError(check.error.issues[0]?.message ?? "Ask a question."); return; }
    setFieldError(null);
    setLink(null);
    ask.mutate({ conversationId: conversation, key, text: question.trim() }, {
      onSuccess: (answer) => { setStarted(true); setText(""); setKey(crypto.randomUUID()); setLink(answer.link ?? null); },
    });
  };
  const list = <ChatList chats={d?.conversations ?? []} activeId={conversation} onNew={newChat} onOpen={(id) => open(id, true)} onRemove={setRemoving} />;

  return (
    <div className="flex min-h-0 flex-1" data-full-bleed data-testid="assistant">
      <aside className="hidden w-64 shrink-0 flex-col border-r border-line p-3 lg:flex">{list}</aside>
      <Sheet open={listOpen} onOpenChange={setListOpen} title="Chats">{list}</Sheet>

      <div className="flex min-h-0 min-w-0 flex-1 flex-col">
        <div className="flex items-center justify-between gap-2 border-b border-line px-4 py-2 lg:hidden">
          <Button variant="ghost" size="sm" onClick={() => setListOpen(true)}><Icon name="menu" /> Chats</Button>
          <Button variant="ghost" size="sm" onClick={newChat}><Icon name="plus" /> New chat</Button>
        </div>

        <div className="min-h-0 flex-1 overflow-y-auto">
          <div className="mx-auto flex min-h-full w-full max-w-3xl flex-col gap-4 px-4 py-6">
            {!isOnline && <Callout tone="warning">Needs internet. Everything else keeps working.</Callout>}
            {home.isError && <Callout tone="critical">{problemMessage(home.error, "Couldn’t load the assistant.")}</Callout>}
            {d && !d.enabled && <Callout tone="info" data-testid="assistant-off">The assistant isn&rsquo;t switched on. {permissions.has("assistant.settings.manage") ? <Link className="underline" href="/admin/assistant/">Switch it on in settings</Link> : "The business owner can switch it on."}</Callout>}
            {d && d.enabled && !d.providerReady && <Callout tone="warning">The assistant isn&rsquo;t available on this server yet.</Callout>}
            {home.isPending && <Skeleton className="h-40" />}

            {empty ? (
              <div className="flex flex-1 flex-col items-center justify-center gap-3 text-center">
                <h1 className="font-display text-[26px] font-semibold text-ink">What can I help you with?</h1>
                <p className="text-[13.5px] text-ink-3">Ask about your sales, stock and expiry. It can only read; it can&rsquo;t change anything.</p>
                {d?.enabled && (
                  <div className="flex flex-wrap justify-center gap-2 pt-2" data-testid="assistant-suggestions">
                    {(d.suggestions ?? []).map((s) => <Button key={s} variant="outline" size="sm" disabled={off || waiting} onClick={() => submit(s)}>{s}</Button>)}
                  </div>
                )}
              </div>
            ) : <h1 className="sr-only">Assistant</h1>}

            <div className={cn("flex flex-col gap-6", empty && "hidden")} aria-live="polite" data-testid="assistant-thread">
              {started && chat.isPending && !pending && <Skeleton className="h-24" />}
              {started && chat.isError && <Callout tone="critical">{problemMessage(chat.error, "Couldn’t load this chat.")}</Callout>}
              {messages.map((m) => (m.role === "USER" ? <Question key={m.id} text={m.text ?? ""} /> : (
                <div key={m.id} className="flex flex-col gap-3">
                  <p className="text-[14px] leading-relaxed whitespace-pre-wrap text-ink">{m.text}</p>
                  {(m.cards ?? []).map((c, i) => <AnswerCard key={i} card={c} />)}
                  <div className="flex flex-wrap items-center gap-1 text-[12.5px] text-ink-3">
                    <span className="mr-2">{(m.toolsUsed ?? []).length ? `Data used: ${(m.cards ?? []).map((c) => c.title).join("; ")}` : "No figures were looked up."}</span>
                    <Button variant="ghost" size="sm" aria-label="Helpful" aria-pressed={m.rating === 1} className={cn(m.rating === 1 && "bg-hover text-ink")} onClick={() => rate.mutate({ id: m.id ?? "", rating: m.rating === 1 ? 0 : 1 })}><Icon name="thumbs-up" /></Button>
                    <Button variant="ghost" size="sm" aria-label="Not helpful" aria-pressed={m.rating === -1} className={cn(m.rating === -1 && "bg-hover text-ink")} onClick={() => rate.mutate({ id: m.id ?? "", rating: m.rating === -1 ? 0 : -1 })}><Icon name="thumbs-down" /></Button>
                  </div>
                </div>
              )))}
              {pending && (
                <>
                  <Question text={pending} />
                  <p className="flex items-center gap-2 text-[13px] text-ink-3"><Icon name="loader" className="animate-spin" /> Looking it up…</p>
                </>
              )}
              {link && <Link className="text-[13px] underline" href={link}>Open the dashboard</Link>}
            </div>
            <div ref={end} />
          </div>
        </div>

        <div className="sticky bottom-0 bg-paper px-4 pb-3">
          <div className="mx-auto flex w-full max-w-3xl flex-col gap-2">
            {ask.isError && <Callout tone="critical" data-testid="assistant-error">{problemMessage(ask.error, "Couldn’t get an answer. Try again.")}</Callout>}
            {fieldError && <p role="alert" className="text-[12.5px] text-critical">{fieldError}</p>}
            <div className="flex items-end gap-2 rounded-card border border-line bg-raised p-2 focus-within:ring-2 focus-within:ring-ring">
              <Textarea ref={input} aria-label="Your question" placeholder="Ask anything about your shop" rows={1} value={text} disabled={off} onChange={(e) => setText(e.target.value)} data-testid="assistant-input"
                className="field-sizing-content max-h-40 min-h-9 flex-1 resize-none border-0 bg-transparent px-2 shadow-none focus:shadow-none disabled:bg-transparent focus-visible:outline-none!"
                onKeyDown={(e) => { if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); if (!waiting) submit(text); } }} />
              <Button aria-label="Ask" onClick={() => submit(text)} loading={ask.isPending} disabled={off || waiting} data-testid="assistant-send">
                {!ask.isPending && <Icon name="arrow-up" />}
              </Button>
            </div>
            {d && <p className="text-center text-[12px] text-ink-3">{d.questionsLeft} questions left today</p>}
          </div>
        </div>
      </div>

      <ConfirmDialog open={removing !== null} onOpenChange={(o) => !o && setRemoving(null)} title="Remove this chat?" description={`${removing?.title ?? ""} is removed from your list.`}
        confirmLabel="Remove" tone="destructive" pending={hide.isPending}
        onConfirm={() => hide.mutate(removing?.id ?? "", { onSuccess: () => { if (removing?.id === conversation) newChat(); setRemoving(null); } })} />
    </div>
  );
}

function Question({ text }: { text: string }) {
  return <p className="max-w-[85%] self-end rounded-card border border-line bg-raised px-4 py-2 text-[14px] whitespace-pre-wrap text-ink">{text}</p>;
}
