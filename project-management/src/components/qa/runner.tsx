"use client";

import { ArrowLeft, ArrowRight, Ban, Bug, Check, ChevronDown, Copy, ExternalLink, Minus, Play } from "lucide-react";
import { formatDistanceToNowStrict } from "date-fns";
import Link from "next/link";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { api, refresh } from "@/lib/client";
import type { QaResult, QaRow, QaState } from "@/lib/qa";
import type { QaCase } from "@/lib/qa-cases";
import type { UserT } from "@/lib/types";
import type { Attachment, Draft } from "@/lib/qa-send";
import { RequestForm } from "./request-form";
import { RUNNABLE, bugText, firstOf, nextDraft, pretty, runCheck, type Outcome } from "./sender";
import { TestAccount } from "./test-account";
import { ResultDialog, type Report } from "./result-dialog";
import { DEFAULT_SITE, STATE, count, loadSite, postQa, stateOf, useQaAccounts, useQaTarget } from "./shared";
import { TesterPicker } from "./tester-picker";

/** Testing one page, endpoint or flow: its checks one after another, each with steps, what should happen and the result. */
export function Runner({ row, state, users, related, next, onOpen, onBack }: { row: QaRow; state?: QaState; users: UserT[]; related: Map<string, QaRow>; next?: QaRow; onOpen: (key: string) => void; onBack: () => void }) {
  const { data: target, error } = useQaTarget(row.key);
  const [open, setOpen] = useState<string | null>(null);
  const [ask, setAsk] = useState<{ check: QaCase; kind: "bug" | "blocked" | "skipped" } | null>(null);
  const [busy, setBusy] = useState(false);
  const [site, setSite] = useState(DEFAULT_SITE);
  useEffect(() => setSite(loadSite()), []);

  const { data: accounts } = useQaAccounts();
  const spec = target?.request;
  const ready2send = !!accounts?.A && !!accounts.B;
  const [draft, setDraft] = useState<Draft | null>(null);
  const [fillError, setFillError] = useState("");
  const [file, setFile] = useState<Attachment>();
  const [outcomes, setOutcomes] = useState<Record<string, Outcome>>({});
  const [running, setRunning] = useState("");

  async function refill() {
    setFillError("");
    setDraft(null);
    try {
      setDraft(await api<Draft>("/api/qa/fill", { method: "POST", json: { key: row.key } }));
    } catch (e) {
      setFillError(e instanceof Error ? e.message : "Couldn’t fill in the request.");
    }
  }
  useEffect(() => {
    if (spec && ready2send) void refill();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [row.key, !!spec, ready2send]);

  /** Sends the checks one after another; the one that changes data goes last, so the others still find the record. */
  async function run(checks: QaCase[]) {
    if (!spec || !draft) return;
    const both = checks.some((x) => x.id === "repeat");
    const order = checks.filter((x) => !(both && x.id === "ok")).sort((a, b) => Number(a.id === "ok" || a.id === "repeat") - Number(b.id === "ok" || b.id === "repeat"));
    try {
      for (const check of order) {
        setRunning(check.id);
        const o = await runCheck(row.key, spec, check.id, draft, file);
        setOutcomes((all) => ({ ...all, [check.id]: o, ...(check.id === "repeat" && checks.length > 1 ? { ok: firstOf(o, spec) } : {}) }));
        if (spec.method !== "GET" && (check.id === "ok" || check.id === "repeat")) setDraft((d) => d && nextDraft(d, o.replies[0]));
      }
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn’t send it.");
    } finally {
      setRunning("");
    }
  }

  const results = new Map((state?.results ?? []).map((r) => [r.caseId, r]));
  const waiting = (id: string) => ["none", "again"].includes(stateOf(results.get(id)));
  const first = target?.cases.find((c) => waiting(c.id))?.id ?? null;
  const ready = !!target;
  // Opening a target shows the first check still to do; later moves are made by saving a result.
  useEffect(() => {
    if (ready) setOpen(first);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [row.key, ready]);

  const c = count([row], new Map(state ? [[row.key, state]] : []));
  const owner = users.find((u) => target?.owners.includes(u.name.split(" ")[0]));
  const planned = users.find((u) => u.name.split(" ")[0] === row.planned);

  async function save(check: QaCase, status: QaResult["status"], report?: Report) {
    setBusy(true);
    try {
      await postQa({ action: "result", key: row.key, caseId: check.id, status, ...report });
      await refresh("/api/qa");
      setAsk(null);
      const at = target!.cases.indexOf(check);
      setOpen([...target!.cases.slice(at + 1), ...target!.cases.slice(0, at)].find((x) => waiting(x.id))?.id ?? null);
      toast.success(status === "bug" ? "Bug saved. Its card is on the QA bugs board." : `Saved: ${STATE[status].label}.`);
    } finally {
      setBusy(false);
    }
  }
  const quick = (check: QaCase) => save(check, "ok").catch((e: Error) => toast.error(e.message));
  async function clear(check: QaCase) {
    try {
      await postQa({ action: "clear", key: row.key, caseId: check.id });
      await refresh("/api/qa");
      setOpen(check.id);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn’t clear it.");
    }
  }

  return (
    <div>
      <div className="mb-3 flex items-center justify-between gap-2">
        <Button variant="ghost" onClick={onBack}>
          <ArrowLeft className="size-4" /> Back to the list
        </Button>
        {next && (
          <Button variant="ghost" onClick={() => onOpen(next.key)} title={next.name}>
            Next<span className="hidden max-w-[220px] truncate sm:inline">: {next.name}</span> <ArrowRight className="size-4" />
          </Button>
        )}
      </div>

      <section className="card mb-4 p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0 flex-1 basis-72">
            <p className="text-[12px] text-ink-3">{row.group}</p>
            <h2 className="font-display text-[20px] font-semibold tracking-[-0.02em]">{row.name}</h2>
            <p className="break-all font-mono text-[12.5px] text-ink-3">{row.sub}</p>
            {target?.about && <p className="mt-2 text-[13.5px] text-ink-2">{target.about}</p>}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[12.5px] text-ink-3">Tester</span>
            <TesterPicker keys={[row.key]} tester={state?.tester ?? null} users={users} label={!state?.tester && planned ? `Choose tester (planned: ${planned.name})` : undefined} />
            {target?.url.startsWith("/") &&
              (site.web ? (
                <a href={site.web + target.url} target="_blank" rel="noreferrer" className="inline-flex h-8 items-center gap-1.5 rounded-ctl bg-ink px-3 text-[13px] font-medium text-paper hover:opacity-90">
                  <ExternalLink className="size-3.5" /> Open {row.kind === "flow" ? "first page" : "page"}
                </a>
              ) : (
                <Link href="/qa?tab=how" className="text-[12.5px] underline">
                  Set the web address
                </Link>
              ))}
          </div>
        </div>
        <div className="mt-3 flex items-center gap-3">
          <Progress value={(c.tested / Math.max(1, c.total)) * 100} className="max-w-64" />
          <span className="text-[12.5px] text-ink-3">
            {c.tested} of {c.total} checked{c.bug ? `, ${c.bug} bug${c.bug === 1 ? "" : "s"}` : ""}
          </span>
        </div>
      </section>

      {row.kind !== "endpoint" && <div className="mb-4"><TestAccount compact /></div>}
      {spec && accounts && !ready2send && <div className="mb-4"><TestAccount /></div>}
      {spec && ready2send && (
        <RequestForm
          spec={spec}
          draft={draft}
          error={fillError}
          running={running !== ""}
          file={file}
          onChange={setDraft}
          onFile={setFile}
          onMake={spec.maker ? () => onOpen(spec.maker!) : undefined}
          onRefill={() => void refill()}
          onRunAll={() => void run(target.cases.filter((x) => RUNNABLE.has(x.id)))}
          extra={
            <Button variant="ghost" onClick={() => navigator.clipboard.writeText(`API=${site.api || DEFAULT_SITE.api}\n${target.curl ?? ""}`).then(() => toast.success("Copied. Set TOKEN first, then paste it in the terminal."), () => toast.error("Couldn’t copy."))}>
              <Copy className="size-3.5" /> Copy for terminal
            </Button>
          }
        />
      )}

      {error && <p className="card p-4 text-[13px] text-critical">{(error as Error).message}</p>}
      {!target && !error && <Skeleton className="h-72" />}
      <ol className="space-y-2">
        {target?.cases.map((check, i) => {
          const r = results.get(check.id);
          const s = stateOf(r);
          const isOpen = open === check.id;
          return (
            <li key={check.id} className="card">
              <button className="flex w-full items-start gap-3 px-4 py-3 text-left" aria-expanded={isOpen} onClick={() => setOpen(isOpen ? null : check.id)}>
                <ChevronDown className={cn("mt-0.5 size-4 shrink-0 text-ink-3 transition-transform", isOpen && "rotate-180")} />
                <span className="min-w-0 flex-1">
                  <span className="block text-[14px] font-medium">
                    {i + 1}. {check.title}
                  </span>
                  <span className="text-[12px] text-ink-3">{check.type}</span>
                </span>
                {outcomes[check.id] && (
                  <Badge tint={outcomes[check.id].good ? "green" : "red"} className="shrink-0">
                    {outcomes[check.id].good ? "As expected" : "Different"}
                  </Badge>
                )}
                <Badge tint={STATE[s].tint} className="shrink-0">
                  {STATE[s].label}
                </Badge>
              </button>
              {isOpen && (
                <div className="border-t border-line px-4 py-4">
                  <div className="grid gap-5 md:grid-cols-2">
                    <div>
                      <h4 className="mb-1.5 text-[12.5px] font-medium text-ink-3">Steps</h4>
                      <Steps lines={check.steps} />
                    </div>
                    <div>
                      <h4 className="mb-1.5 text-[12.5px] font-medium text-ink-3">What should happen</h4>
                      <ul className="list-disc space-y-1.5 pl-5 text-[13.5px] leading-relaxed marker:text-ink-4">
                        {check.expected.map((x) => (
                          <li key={x} className="break-words">{x}</li>
                        ))}
                      </ul>
                    </div>
                  </div>
                  {outcomes[check.id] && <Answer outcome={outcomes[check.id]} />}
                  {(check.id === "ok" || check.id === "repeat") && outcomes[check.id] && !outcomes[check.id].good && [400, 404, 409, 422].includes(outcomes[check.id].replies[0].status) && (
                    <p className="at-amber tint mt-3 rounded-ctl px-3 py-2 text-[13px]">This may not be a bug: the API refused a value. Correct what the answer names in the request above, or make the record it needs, and send again. Report a bug only if a correct request is refused.</p>
                  )}
                  {spec && !RUNNABLE.has(check.id) && <p className="mt-4 text-[13px] text-ink-3">This one needs a staff member without the permission, so it can’t be sent from here.</p>}
                  {r && (
                    <p className="mt-4 rounded-ctl bg-sunken px-3 py-2 text-[13px] text-ink-2">
                      <span className="font-medium text-ink">{STATE[r.status].label}</span> by {users.find((u) => u.id === r.tester)?.name ?? "someone"}, {formatDistanceToNowStrict(new Date(r.at))} ago.{" "}
                      {r.note && <span className="whitespace-pre-wrap break-words">{r.note} </span>}
                      {r.task && (
                        <Link className="underline" href={`/boards/${r.task.boardId}?task=${r.task.id}`}>
                          Card #{r.task.number}
                        </Link>
                      )}
                    </p>
                  )}
                  <div className="mt-4 flex flex-wrap gap-2">
                    {spec && ready2send && RUNNABLE.has(check.id) && (
                      <Button disabled={!draft || running !== ""} onClick={() => void run([check])}>
                        <Play className="size-3.5" /> {running === check.id ? "Sending…" : "Send"}
                      </Button>
                    )}
                    <Button variant="primary" disabled={busy} onClick={() => void quick(check)}>
                      <Check className="size-4" /> OK
                    </Button>
                    <Button disabled={busy} onClick={() => setAsk({ check, kind: "bug" })}>
                      <Bug className="size-4 text-critical" /> Bug
                    </Button>
                    <Button disabled={busy} onClick={() => setAsk({ check, kind: "blocked" })}>
                      <Ban className="size-4" /> Blocked
                    </Button>
                    <Button disabled={busy} onClick={() => setAsk({ check, kind: "skipped" })}>
                      <Minus className="size-4" /> Skip
                    </Button>
                    {r && (
                      <Button variant="ghost" className="ml-auto" onClick={() => void clear(check)}>
                        Clear result
                      </Button>
                    )}
                  </div>
                </div>
              )}
            </li>
          );
        })}
      </ol>

      {!!target?.related.length && row.kind !== "flow" && (
        <section className="mt-5">
          <h3 className="mb-2 text-[13.5px] font-medium">{row.kind === "page" ? "Endpoints this page uses" : "Pages that use this endpoint"}</h3>
          <ul className="card divide-y divide-line">
            {target.related.map((x) => {
              const to = related.get(x);
              return (
                <li key={x}>
                  {to ? (
                    <button className="w-full break-all px-4 py-2 text-left font-mono text-[12.5px] hover:bg-hover" onClick={() => onOpen(to.key)}>
                      {x}
                    </button>
                  ) : (
                    <span className="block break-all px-4 py-2 font-mono text-[12.5px]">{x}</span>
                  )}
                </li>
              );
            })}
          </ul>
        </section>
      )}

      {ask && (
        <ResultDialog
          kind={ask.kind}
          check={ask.check.title}
          users={users}
          owner={owner?.id}
          existing={results.get(ask.check.id)?.task?.number}
          draft={ask.kind === "bug" && outcomes[ask.check.id] && !outcomes[ask.check.id].good ? bugText(outcomes[ask.check.id]) : ""}
          onClose={() => setAsk(null)}
          onSave={(report) => save(ask.check, ask.kind, report)}
        />
      )}
    </div>
  );
}

/** What came back, under what was sent and how it compares. */
function Answer({ outcome }: { outcome: Outcome }) {
  return (
    <div className="mt-4">
      <p className="text-[13px]">
        <span className={cn("font-medium", outcome.good ? "text-success" : "text-critical")}>{outcome.good ? "As expected." : "Different from expected."}</span> {outcome.summary}
      </p>
      <p className="break-all font-mono text-[12px] text-ink-3">{outcome.sent}</p>
      {outcome.replies.map((r, i) => (
        <pre key={i} className="mt-2 max-h-80 overflow-auto whitespace-pre-wrap break-words rounded-ctl bg-sunken p-3 font-mono text-[11.5px] leading-relaxed">
          {`${r.status} · ${r.ms} ms\n${pretty(r.body)}`}
        </pre>
      ))}
    </div>
  );
}

/** Numbered steps; a line that starts with two spaces belongs to the step above it. */
function Steps({ lines }: { lines: string[] }) {
  const steps: { text: string; under: string[] }[] = [];
  for (const l of lines) {
    if (l.startsWith("  ") && steps.length) steps[steps.length - 1].under.push(l.trim());
    else steps.push({ text: l, under: [] });
  }
  return (
    <ol className="list-decimal space-y-1.5 pl-5 text-[13.5px] leading-relaxed marker:text-ink-4">
      {steps.map((s, i) => (
        <li key={i} className="break-words">
          {s.text}
          {s.under.length > 0 && (
            <ul className="mt-1 space-y-0.5 text-[13px] text-ink-2">
              {s.under.map((u) => (
                <li key={u}>{u}</li>
              ))}
            </ul>
          )}
        </li>
      ))}
    </ol>
  );
}
