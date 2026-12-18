"use client";

import { AlertTriangle, Check, ChevronDown, Copy, Rocket } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { useTasks } from "@/lib/client";
import { useLookups } from "@/lib/maps";
import { PHASES, buildReport, currentPhase } from "@/lib/phase-gate";
import { useProductMap } from "@/lib/product";
import { AFTER_PR, PROMPTS, RELEASE_GATES, STEPS, overall, unlockers } from "@/lib/ship";
import type { TaskT } from "@/lib/types";

const STATE_TINT = { free: "green", started: "amber", review: "violet" } as const;
const STATE_LABEL = { free: "Free: take it", started: "In progress", review: "In review" } as const;

export default function Ship() {
  const { data: map } = useProductMap();
  const { userMap } = useLookups();
  // One query per phase keeps each under the API's 500-card cap; hooks stay in a fixed order.
  const t0 = useTasks("phase=P0&limit=500");
  const t1 = useTasks("phase=P1&limit=500");
  const t2 = useTasks("phase=P2&limit=500");
  const t3 = useTasks("phase=P3&limit=500");
  const t4 = useTasks("phase=P4&limit=500");
  const t5 = useTasks("phase=P5&limit=500");
  const t6 = useTasks("phase=P6&limit=500");
  const t7 = useTasks("phase=P7&limit=500");
  const loaded = [t0, t1, t2, t3, t4, t5, t6, t7].every((t) => t.data);
  const byPhase = useMemo<Record<string, TaskT[]>>(
    () => ({ P0: t0.data ?? [], P1: t1.data ?? [], P2: t2.data ?? [], P3: t3.data ?? [], P4: t4.data ?? [], P5: t5.data ?? [], P6: t6.data ?? [], P7: t7.data ?? [] }),
    [t0.data, t1.data, t2.data, t3.data, t4.data, t5.data, t6.data, t7.data],
  );
  const names = useMemo(() => new Map([...userMap.entries()].map(([id, u]) => [id, u.name] as [string, string])), [userMap]);
  const reports = useMemo(() => (map && loaded ? Object.fromEntries(PHASES.map((p) => [p, buildReport(map, byPhase[p], p, names)])) : null), [map, loaded, byPhase, names]);
  const now = useMemo(() => (map && loaded ? currentPhase(map, byPhase) : null), [map, loaded, byPhase]);
  const o = useMemo(() => (reports ? overall(reports) : null), [reports]);
  const un = useMemo(() => (map && reports ? unlockers(map, reports) : null), [map, reports]);
  const drift = reports ? PHASES.reduce((n, p) => n + reports[p].drift.length, 0) : 0;
  const working = reports ? PHASES.reduce((n, p) => n + reports[p].working.reduce((m, w) => m + w.items.length, 0), 0) : 0;
  const [openKey, setOpenKey] = useState<string | null>(null);

  const copy = (text: string) => void navigator.clipboard.writeText(text).then(() => toast.success("Copied. Paste it into Claude Code, Codex, Cursor or Antigravity."));

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader title="Ship MENO" subtitle="The whole software on one screen: how far we are, what to build next, and the prompts that let every AI agent finish it." actions={<Link href="/ship/pages"><Button variant="primary">All pages + prompts</Button></Link>} />

      {!o || !reports ? (
        <Skeleton className="h-96" />
      ) : (
        <>
          {/* Overall */}
          <section className="card mb-4 p-4">
            <div className="flex flex-wrap items-end gap-x-6 gap-y-2">
              <div>
                <p className="text-[11.5px] font-medium uppercase tracking-wide text-ink-4">Whole software</p>
                <p className="font-mono text-[34px] font-semibold leading-none tabular-nums">{o.all.percent}%</p>
              </div>
              <p className="text-[12.5px] text-ink-3">
                {o.all.done} of {o.all.total} items Done · {working} being worked on now · current phase <b className="text-ink-2">{now}</b>
              </p>
            </div>
            <Progress value={o.all.percent} className="mt-3" />
            <div className="mt-3 grid gap-3 md:grid-cols-3">
              <Track label="Pages Completed" t={o.pages} href="/pages" />
              <Track label="Features Done" t={o.features} href="/features" />
              <Track label="Board cards Done" t={o.board} href="/boards" />
            </div>
          </section>

          {/* How it works */}
          <section className="mb-4">
            <h2 className="mb-2 text-[15.5px] font-semibold">How we finish it: 5 steps, repeated</h2>
            <ol className="grid gap-3 md:grid-cols-5">
              {STEPS.map((s) => (
                <li key={s.n} className="card p-3">
                  <p className="text-[13.5px] font-semibold">
                    <span className="mr-1.5 font-mono text-ink-4">{s.n}</span>
                    {s.title}
                  </p>
                  <p className="mt-1 text-[12.5px] text-ink-3">{s.text}</p>
                </li>
              ))}
            </ol>
          </section>

          {/* Phases */}
          <section className="mb-4">
            <h2 className="mb-2 text-[15.5px] font-semibold">Every phase</h2>
            <div className="card divide-y divide-line">
              {PHASES.map((p) => {
                const r = reports[p];
                const empty = r.pages.total + r.features.total + r.board.total === 0;
                return (
                  <Link key={p} href="/build" className={cn("grid items-center gap-3 px-4 py-2.5 hover:bg-hover md:grid-cols-[64px_1fr_repeat(3,110px)]", empty && "opacity-50")}>
                    <span className="flex items-center gap-1 text-[13.5px] font-semibold">
                      {p}
                      {r.ready && <Check className="size-3.5 text-success" aria-label="Finished" />}
                      {p === now && <Badge tint="blue">Now</Badge>}
                    </span>
                    <span className="flex items-center gap-2">
                      <Progress value={r.percent} className="flex-1" />
                      <span className="w-10 text-right font-mono text-[12px] tabular-nums text-ink-3">{r.percent}%</span>
                    </span>
                    <Count label="pages" done={r.pages.done} total={r.pages.total} />
                    <Count label="features" done={r.features.done} total={r.features.total} />
                    <Count label="board" done={r.board.done} total={r.board.total} />
                  </Link>
                );
              })}
            </div>
          </section>

          {/* Unlockers */}
          {un && (
            <section className="card mb-4 p-4">
              <h2 className="flex items-center gap-1.5 text-[15.5px] font-semibold">
                <Rocket className="size-4" /> Build these pages first
              </h2>
              <p className="mb-2 mt-0.5 text-[12.5px] text-ink-3">
                A feature turns Done only when all its pages are Completed. These open pages hold the most features, so each one finished turns many cards green at once.
              </p>
              <ul className="divide-y divide-line">
                {un.pages.slice(0, 12).map((u) => (
                  <li key={u.page.id} className="flex flex-wrap items-center gap-3 py-2">
                    <div className="min-w-0 flex-1">
                      <p className="text-[13.5px] font-medium">
                        {u.page.name} <code className="ml-1 font-mono text-[11.5px] text-ink-4">{u.page.route}</code>
                      </p>
                      <p className="text-[12px] text-ink-3">
                        {u.phase} · {u.owner} · holds {u.holds.length} feature{u.holds.length === 1 ? "" : "s"}: <span className="font-mono">{u.holds.slice(0, 6).join(", ")}{u.holds.length > 6 ? ", …" : ""}</span>
                      </p>
                    </div>
                    <Badge tint={STATE_TINT[u.state]}>{STATE_LABEL[u.state]}</Badge>
                  </li>
                ))}
              </ul>
              {un.pages.length > 12 && (
                <p className="mt-1 text-[12px] text-ink-3">
                  …and {un.pages.length - 12} more in <Link href="/build" className="underline">Build plan</Link>.
                </p>
              )}
              {un.orphans.length > 0 && (
                <p className="mt-2 flex items-start gap-1.5 text-[12.5px] text-ink-3">
                  <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-warning" />
                  {un.orphans.length} feature{un.orphans.length === 1 ? " has" : "s have"} no page ({un.orphans.slice(0, 8).map((f) => f.id).join(", ")}
                  {un.orphans.length > 8 ? ", …" : ""}). Give each a page or a board card; the Closer prompt does this.
                </p>
              )}
              {drift > 0 && (
                <p className="mt-2 flex items-start gap-1.5 text-[12.5px] text-ink-3">
                  <AlertTriangle className="mt-0.5 size-3.5 shrink-0 text-warning" />
                  {drift} item{drift === 1 ? "" : "s"} where cards, pages and features disagree. Open <Link href="/build" className="underline">Build plan</Link> → Needs attention.
                </p>
              )}
            </section>
          )}

          {/* Prompts */}
          <section className="mb-4">
            <h2 className="mb-1 text-[15.5px] font-semibold">Prompts for the AI agents</h2>
            <p className="mb-2 text-[12.5px] text-ink-3">The same text works in Claude Code, Codex, Cursor and Antigravity. Everything they need is in the repo; they search the web themselves for a missing rule and never hard-code. Source: docs/team/SHIP_MENO.md.</p>
            <div className="space-y-2">
              {PROMPTS.map((p) => (
                <div key={p.key} className="card p-3">
                  <div className="flex flex-wrap items-center gap-2">
                    <button className="flex min-w-0 flex-1 items-center gap-2 text-left" aria-expanded={openKey === p.key} onClick={() => setOpenKey(openKey === p.key ? null : p.key)}>
                      <ChevronDown className={cn("size-4 shrink-0 transition-transform", openKey === p.key && "rotate-180")} />
                      <span className="text-[13.5px] font-medium">{p.title}</span>
                      <Badge tint="slate">{p.who}</Badge>
                    </button>
                    <Button onClick={() => copy(p.text)}>
                      <Copy className="size-3.5" /> Copy prompt
                    </Button>
                  </div>
                  {openKey === p.key && <pre className="mt-3 max-h-80 overflow-auto whitespace-pre-wrap rounded-ctl bg-sunken p-3 font-mono text-[12px] leading-relaxed text-ink-2">{p.text}</pre>}
                </div>
              ))}
            </div>
          </section>

          {/* Release readiness */}
          <section className="card mb-4 p-4">
            <h2 className="text-[15.5px] font-semibold">Release readiness: when is the software really complete?</h2>
            <p className="mb-3 mt-0.5 text-[12.5px] text-ink-3">
              The Hub reaching 100% means everything planned was built and merged ({o.all.percent}% now). These gates prove it works, is safe and can be run. Release only when every gate is signed off by its owner.
            </p>
            <div className="grid gap-3 md:grid-cols-2">
              {RELEASE_GATES.map((g, i) => (
                <div key={g.title} className="rounded-ctl p-3 shadow-[inset_0_0_0_1px_var(--line)]">
                  <p className="text-[13.5px] font-semibold">
                    <span className="mr-1.5 font-mono text-ink-4">{i + 1}</span>
                    {g.title}
                  </p>
                  <p className="mb-1.5 text-[12px] text-ink-3">
                    Sign-off: {g.owner} · <code className="font-mono text-[11.5px]">{g.doc}</code>
                  </p>
                  <ul className="space-y-1">
                    {g.checks.map((c) => (
                      <li key={c} className="flex items-start gap-2 text-[12.5px]">
                        <span className="mt-1.5 size-1.5 shrink-0 rounded-full bg-ink-4" />
                        {c}
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          </section>

          {/* After the PR */}
          <section className="card mb-4 p-4">
            <h2 className="text-[15.5px] font-semibold">After you open your PR (everyone)</h2>
            <p className="mb-2 mt-0.5 text-[12.5px] text-ink-3">Nobody merges their own PR: Nitheesh or Meyyarivu merge, and the merge updates the Hub by itself.</p>
            <ul className="space-y-1.5">
              {AFTER_PR.map((x) => (
                <li key={x} className="flex items-start gap-2 text-[13px]">
                  <Check className="mt-0.5 size-3.5 shrink-0 text-success" />
                  {x}
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
    </div>
  );
}

function Track({ label, t, href }: { label: string; t: { done: number; total: number; percent: number }; href: string }) {
  return (
    <Link href={href} className="rounded-ctl p-3 shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover">
      <p className="text-[11.5px] font-medium uppercase tracking-wide text-ink-4">{label}</p>
      <p className="mt-0.5 font-mono text-[18px] font-semibold tabular-nums">
        {t.done}
        <span className="text-ink-4">/{t.total}</span>
      </p>
      <Progress value={t.percent} className="mt-1.5" />
    </Link>
  );
}

function Count({ label, done, total }: { label: string; done: number; total: number }) {
  return (
    <span className="font-mono text-[12px] tabular-nums text-ink-3">
      {done}/{total} <span className="text-ink-4">{label}</span>
    </span>
  );
}
