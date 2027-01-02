"use client";

import { AlertTriangle, ArrowRight, Check, Copy, Hammer, Lock, RefreshCw, Rocket, UserRound } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { api, refresh, useMe, useTasks } from "@/lib/client";
import { useLookups } from "@/lib/maps";
import { type Drift, PHASES, buildPrompt, buildFeaturePrompt, buildPromptMulti, buildReport, buildTaskPrompt, currentPhase } from "@/lib/phase-gate";
import { COLUMN_LABEL, type MapItem, useProductMap } from "@/lib/product";
import type { TaskT } from "@/lib/types";

const DRIFT_LABEL: Record<Drift["kind"], string> = {
  "cards-done-not-ticked": "Cards are Done, page not ticked",
  "page-all-features-done": "Features Done, page never ticked",
  "feature-ready-to-close": "Feature can close: all its pages are Completed",
  "feature-no-page": "Feature has no page",
  "page-no-cards": "Page has no BE / FE cards",
};

export default function BuildPlan() {
  const { data: map } = useProductMap();
  const { users, userMap } = useLookups();
  const { data: me } = useMe();
  const admin = me?.role === "admin";
  // One query per phase keeps each under the API's 500-card cap; hooks are called in a fixed order.
  const t0 = useTasks("phase=P0&limit=500");
  const t1 = useTasks("phase=P1&limit=500");
  const t2 = useTasks("phase=P2&limit=500");
  const t3 = useTasks("phase=P3&limit=500");
  const t4 = useTasks("phase=P4&limit=500");
  const t5 = useTasks("phase=P5&limit=500");
  const t6 = useTasks("phase=P6&limit=500");
  const t7 = useTasks("phase=P7&limit=500");
  const t8 = useTasks("phase=P8&limit=500");
  const loaded = [t0, t1, t2, t3, t4, t5, t6, t7, t8].every((t) => t.data);
  const byPhase = useMemo<Record<string, TaskT[]>>(
    () => ({ P0: t0.data ?? [], P1: t1.data ?? [], P2: t2.data ?? [], P3: t3.data ?? [], P4: t4.data ?? [], P5: t5.data ?? [], P6: t6.data ?? [], P7: t7.data ?? [], P8: t8.data ?? [] }),
    [t0.data, t1.data, t2.data, t3.data, t4.data, t5.data, t6.data, t7.data, t8.data],
  );

  const names = useMemo(() => new Map([...userMap.entries()].map(([id, u]) => [id, u.name] as [string, string])), [userMap]);
  const reports = useMemo(() => (map && loaded ? Object.fromEntries(PHASES.map((p) => [p, buildReport(map, byPhase[p], p, names)])) : null), [map, loaded, byPhase, names]);
  const now = useMemo(() => (map && loaded ? currentPhase(map, byPhase) : null), [map, loaded, byPhase]);
  const [picked, setPicked] = useState<string | null>(null);
  const phase = picked ?? now;
  const r = phase && reports ? reports[phase] : null;
  const [busy, setBusy] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<string | null>(null);
  const [all, setAll] = useState(false);
  const cap = all ? Infinity : 20;

  async function tickPage(p: MapItem) {
    setBusy(`tick:${p.id}`);
    try {
      await api("/api/phase-gate/accept", { method: "POST", json: { group: p.group, name: p.name } });
      refresh("/api/product-map", "/api/tasks", "/api/boards");
      toast.success(`“${p.name}” accepted: BE + FE ready, cards Done, page completed`);
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(null);
      setConfirm(null);
    }
  }

  /** Accepts every page in the review queue that is a full build; partial slices are left open on purpose. */
  async function acceptAll(pages: MapItem[]) {
    const full = pages.filter((p) => !p.partial);
    setBusy("accept-all");
    let ok = 0;
    try {
      for (const p of full) {
        await api("/api/phase-gate/accept", { method: "POST", json: { group: p.group, name: p.name } });
        ok++;
      }
      toast.success(`${ok} page${ok === 1 ? "" : "s"} accepted${pages.length > full.length ? `; ${pages.length - full.length} partial left open` : ""}`);
    } catch (e) {
      toast.error(`${(e as Error).message} (${ok} accepted before the error)`);
    } finally {
      refresh("/api/product-map", "/api/tasks", "/api/boards");
      setBusy(null);
    }
  }

  async function syncFeatures() {
    setBusy("sync");
    try {
      const res = await api<{ moved: { number: number; featureId: string }[] }>("/api/phase-gate/sync", { method: "POST" });
      refresh("/api/product-map", "/api/tasks");
      toast.success(res.moved.length ? `Features → Done: ${res.moved.map((m) => `#${m.number}`).join(", ")}` : "No feature has all its pages completed yet.");
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(null);
    }
  }

  const copy = (text: string) => {
    void navigator.clipboard.writeText(text).then(() => toast.success("Copied. Paste it into Claude Code, Codex, Cursor or Antigravity."));
  };

  const owners = useMemo(() => {
    if (!r) return [];
    const m = new Map<string, MapItem[]>();
    for (const p of r.pages.open) {
      const o = String(p.meta.backend || p.meta.frontend || "No owner");
      m.set(o, [...(m.get(o) ?? []), p]);
    }
    return [...m.entries()].sort(([a], [b]) => a.localeCompare(b));
  }, [r]);

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader
        title="Build plan"
        subtitle="One phase at a time. A phase is finished only when its pages, its features and its board cards are all Done. Each developer takes one page and builds the database, backend and frontend together."
        actions={
          admin ? (
            <Button onClick={syncFeatures} disabled={busy === "sync"}>
              <RefreshCw className="size-3.5" /> Sync features
            </Button>
          ) : undefined
        }
      />

      {/* Phase strip */}
      <nav aria-label="Phases" className="mb-4 grid grid-cols-4 gap-2 md:grid-cols-8">
        {PHASES.map((p) => {
          const x = reports?.[p];
          const empty = x && x.pages.total + x.features.total + x.board.total === 0;
          return (
            <button
              key={p}
              onClick={() => setPicked(p)}
              className={cn("card p-2.5 text-left transition-shadow", p === phase && "shadow-[inset_0_0_0_2px_var(--ink)]", empty && "opacity-50")}
              aria-pressed={p === phase}
            >
              <span className="flex items-center gap-1 text-[13px] font-semibold">
                {p}
                {p === now && <Badge tint="blue">Now</Badge>}
                {x?.ready && <Check className="size-3.5 text-success" aria-label="Finished" />}
              </span>
              <span className="mt-0.5 block font-mono text-[11.5px] tabular-nums text-ink-3">{x ? `${x.percent}%` : "…"}</span>
              <Progress value={x?.percent ?? 0} className="mt-1" />
            </button>
          );
        })}
      </nav>

      {!r && <Skeleton className="h-96" />}
      {r && phase && (
        <>
          {/* Gate */}
          <section className="card mb-4 p-4">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-[15.5px] font-semibold">{phase} gate</h2>
              {r.ready ? <Badge tint="green">Open: phase finished</Badge> : <Badge tint="amber">Closed: work left</Badge>}
              {phase !== now && now && (
                <button className="ml-auto text-[12.5px] text-ink-3 underline" onClick={() => setPicked(now)}>
                  Back to the current phase ({now})
                </button>
              )}
            </div>
            <div className="mt-3 grid gap-3 md:grid-cols-3">
              <Track label="Pages Completed" done={r.pages.done} total={r.pages.total} href="/pages" />
              <Track label="Features Done" done={r.features.done} total={r.features.total} href="/features" />
              <Track label="Board cards Done" done={r.board.done} total={r.board.total} href="/boards" />
            </div>
            {!r.ready && (
              <p className="mt-3 text-[12.5px] text-ink-3">
                {r.pages.open.length} open page{r.pages.open.length === 1 ? "" : "s"} · {r.features.open.length} open feature{r.features.open.length === 1 ? "" : "s"} · {r.board.open.length} open board card
                {r.board.open.length === 1 ? "" : "s"}. Move to the next phase only when all three tracks are full.
              </p>
            )}
          </section>

          {/* Working now */}
          <section className="mb-4">
            <h2 className="mb-1 flex items-center gap-1.5 text-[15.5px] font-semibold">
              <UserRound className="size-4" /> Working now
            </h2>
            <p className="mb-2 text-[12.5px] text-ink-3">What each developer has In progress or In review, live. Take something that is not on this list, so two people never build the same thing.</p>
            {r.working.length === 0 ? (
              <p className="card p-4 text-[13px] text-ink-3">Nobody has anything In progress in {phase}. Take a page below.</p>
            ) : (
              <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
                {r.working.map((w) => (
                  <div key={w.who} className="card p-4">
                    <h3 className="mb-1 flex items-center gap-1.5 text-[13.5px] font-semibold">
                      {w.who} <span className="font-mono text-[12px] font-normal text-ink-3">({w.items.length})</span>
                    </h3>
                    <ul className="space-y-1">
                      {w.items.map((it) => (
                        <li key={`${it.kind}-${it.sub}-${it.label}`} className="flex items-center gap-2 text-[12.5px]">
                          <Link href={it.href} className="min-w-0 flex-1 truncate hover:underline" title={it.label}>
                            <code className="mr-1 font-mono text-[11px] text-ink-4">{it.sub}</code>
                            {it.label}
                          </Link>
                          <Badge tint={it.column === "review" ? "violet" : "amber"}>{COLUMN_LABEL[it.column] ?? it.column}</Badge>
                        </li>
                      ))}
                    </ul>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Drift */}
          {r.drift.length > 0 && (
            <section className="card mb-4 p-4">
              <h2 className="flex items-center gap-1.5 text-[15.5px] font-semibold">
                <AlertTriangle className="size-4 text-warning" /> Needs attention ({r.drift.length})
              </h2>
              <p className="mb-2 mt-0.5 text-[12.5px] text-ink-3">The three tracks disagree here. Fix these first: they are why features and board cards stay open after the pages are built.</p>
              <ul className="divide-y divide-line">
                {r.drift.map((d, i) => (
                  <li key={`${d.kind}-${d.title}-${i}`} className="flex flex-wrap items-center gap-3 py-2.5">
                    <div className="min-w-0 flex-1">
                      <p className="text-[13.5px] font-medium">{d.title}</p>
                      <p className="text-[12px] text-ink-3">
                        <span className="font-medium text-ink-2">{DRIFT_LABEL[d.kind]}.</span> {d.detail}
                      </p>
                    </div>
                    {admin && (d.kind === "cards-done-not-ticked" || d.kind === "page-all-features-done") && d.page &&
                      (confirm === d.page.id ? (
                        <span className="flex items-center gap-1.5">
                          <span className="text-[12px] text-ink-3">Fully built?</span>
                          <Button variant="primary" disabled={busy === `tick:${d.page.id}`} onClick={() => tickPage(d.page!)}>
                            Yes, accept page
                          </Button>
                          <Button variant="ghost" onClick={() => setConfirm(null)}>
                            Not yet
                          </Button>
                        </span>
                      ) : (
                        <Button onClick={() => setConfirm(d.page!.id)}>Accept page…</Button>
                      ))}
                    {admin && d.kind === "feature-ready-to-close" && (
                      <Button onClick={syncFeatures} disabled={busy === "sync"}>
                        Sync features
                      </Button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          )}

          {/* Review queue (Nitheesh) */}
          {r.inReview.length > 0 && (
            <section className="card mb-4 p-4">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-[15.5px] font-semibold">Waiting for review ({r.inReview.length})</h2>
                {admin && (
                  <Button className="ml-auto" variant="primary" disabled={busy === "accept-all" || r.inReview.every((p) => p.partial)} onClick={() => acceptAll(r.inReview)}>
                    <Check className="size-3.5" /> Accept all ({r.inReview.filter((p) => !p.partial).length})
                  </Button>
                )}
              </div>
              <p className="mb-2 mt-0.5 text-[12.5px] text-ink-3">
                A developer’s AI built these and opened a PR. Review and merge the PR first: that ticks BE / FE ready and closes the cards (CI “Hub on merge”). {admin ? "Accept all skips partial slices, which stay open." : "Nitheesh reviews and merges."}
              </p>
              <ul className="divide-y divide-line">
                {r.inReview.map((p) => (
                  <li key={p.id} className="flex flex-wrap items-center gap-3 py-2 text-[13px]">
                    <span className="min-w-0 flex-1 truncate font-medium">{p.name}</span>
                    <CardChip label="BE" item={p.tasks?.be} />
                    <CardChip label="FE" item={p.tasks?.fe} />
                    {p.partial && <Badge tint="amber">Partial: stays open</Badge>}
                    {p.tasks?.be && (
                      <Link href={`/boards/${p.tasks.be.boardId}?task=${p.tasks.be.taskId}`} className="text-[12px] underline">
                        Open card
                      </Link>
                    )}
                    {admin && !p.partial && (
                      <Button disabled={busy === `tick:${p.id}`} onClick={() => tickPage(p)}>
                        Accept
                      </Button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          )}

          {/* Take a page */}
          <section className="mb-4">
            <h2 className="mb-1 flex items-center gap-1.5 text-[15.5px] font-semibold">
              <Rocket className="size-4" /> Take a page
            </h2>
            <p className="mb-2 text-[12.5px] text-ink-3">
              Free pages in build order. Copy the line (short) or the AI prompt (full steps) and paste it into your AI tool, Claude Code, Codex or Antigravity: it takes the page, then builds the database, backend and frontend in one PR.
            </p>
            {r.free.length === 0 ? (
              <p className="card p-4 text-[13px] text-ink-3">No free page in {phase}: every page is started or Completed.</p>
            ) : (
              <ol className="card divide-y divide-line">
                {r.free.slice(0, 8).map((p, i) => (
                  <li key={p.id} className="flex flex-wrap items-center gap-3 px-4 py-2.5">
                    <span className="w-5 font-mono text-[12px] text-ink-4">{i + 1}</span>
                    <div className="min-w-0 flex-1">
                      <p className="text-[13.5px] font-medium">
                        {p.name} <code className="ml-1 font-mono text-[11.5px] text-ink-4">{p.route}</code>
                      </p>
                      <p className="text-[12px] text-ink-3">
                        {p.group} · BE {String(p.meta.backend || "—")} · FE {String(p.meta.frontend || "—")} · {p.features.map((f) => f.id).join(", ")}
                      </p>
                    </div>
                    {i === 0 && <Badge tint="blue">Next</Badge>}
                    <Button onClick={() => copy(buildPrompt(p))}>
                      <Copy className="size-3.5" /> Copy build line
                    </Button>
                    <Button onClick={() => copy(buildPromptMulti(p))}>
                      <Copy className="size-3.5" /> Copy AI prompt
                    </Button>
                  </li>
                ))}
              </ol>
            )}
            {r.free.length > 8 && (
              <p className="mt-1 text-[12px] text-ink-3">
                {r.free.length - 8} more in <Link href="/pages" className="underline">Pages</Link>.
              </p>
            )}
          </section>

          {/* In flight, by developer */}
          <section className="mb-4">
            <h2 className="mb-1 flex items-center gap-1.5 text-[15.5px] font-semibold">
              <Hammer className="size-4" /> Open pages by developer
            </h2>
            {owners.length === 0 ? (
              <p className="card p-4 text-[13px] text-ink-3">Every page of {phase} is Completed.</p>
            ) : (
              <div className="grid gap-3 md:grid-cols-2">
                {owners.map(([who, list]) => (
                  <div key={who} className="card p-4">
                    <h3 className="mb-1 text-[13.5px] font-semibold">
                      {who} <span className="font-mono text-[12px] font-normal text-ink-3">({list.length})</span>
                    </h3>
                    <ul className="space-y-1">
                      {list.map((p) => (
                        <li key={p.id} className="flex items-center gap-2 text-[12.5px]">
                          <span className="min-w-0 flex-1 truncate">{p.name}</span>
                          <CardChip label="BE" item={p.tasks?.be} />
                          <CardChip label="FE" item={p.tasks?.fe} />
                        </li>
                      ))}
                    </ul>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Features and board */}
          {(r.features.open.length > 20 || r.board.open.length > 20) && (
            <div className="mb-2 flex justify-end">
              <Button variant="ghost" onClick={() => setAll((v) => !v)}>
                {all ? "Show fewer" : "Show all"}
              </Button>
            </div>
          )}
          <section className="grid gap-3 lg:grid-cols-2">
            <div className="card p-4">
              <h2 className="mb-1 text-[14px] font-semibold">Open features ({r.features.open.length})</h2>
              {r.features.open.length === 0 ? (
                <p className="text-[13px] text-ink-3">All features of {phase} are Done.</p>
              ) : (
                <ul className="divide-y divide-line">
                  {[...r.features.open].sort((a, b) => Number(!!a.holder) - Number(!!b.holder)).slice(0, cap).map((f) => (
                    <li key={f.id} className="py-1.5 text-[12.5px]">
                      <div className="flex items-center gap-2">
                        <code className="font-mono text-[11.5px] text-ink-3">{f.id}</code>
                        <span className="min-w-0 flex-1 truncate">{f.name}</span>
                        {f.holder ? <Badge tint="amber">Taken · {f.holder.split(" ")[0]}</Badge> : <Badge tint="green">Free</Badge>}
                        <Badge tint="slate">{COLUMN_LABEL[f.column] ?? f.column}</Badge>
                        <Button size="icon" variant="ghost" disabled={!!f.holder} aria-label={`Copy AI prompt for ${f.id}`} title={f.holder ? `${f.holder} is already building this` : "Copy AI prompt for this feature"} onClick={() => copy(buildFeaturePrompt(f, phase))}>
                          <Copy className="size-3.5" />
                        </Button>
                      </div>
                      <p className="text-[11.5px] text-ink-4">{f.why}</p>
                    </li>
                  ))}
                </ul>
              )}
              {r.features.open.length > 20 && !all && <p className="mt-1 text-[12px] text-ink-3">…and {r.features.open.length - 20} more.</p>}
            </div>
            <div className="card p-4">
              <h2 className="mb-1 text-[14px] font-semibold">Open board cards ({r.board.open.length})</h2>
              {r.board.open.length === 0 ? (
                <p className="text-[13px] text-ink-3">All other cards of {phase} are Done.</p>
              ) : (
                <ul className="divide-y divide-line">
                  {r.board.open.slice(0, cap).map((t) => (
                    <li key={t.id} className="py-1.5 text-[12.5px]">
<div className="flex items-center gap-2">
                                              <Link href={`/boards/${t.boardId}?task=${t.id}`} className="flex min-w-0 flex-1 items-center gap-2 hover:underline">
                        <code className="font-mono text-[11.5px] text-ink-3">#{t.number}</code>
                        <span className="min-w-0 flex-1 truncate">{t.title}</span>
                        <Badge tint="slate">{COLUMN_LABEL[t.column] ?? t.column}</Badge>
                        {t.assignees[0] && <span className="text-[11.5px] text-ink-4">{users?.find((u) => u.id === t.assignees[0])?.name.split(" ")[0]}</span>}
                      </Link>
                        <Button size="icon" variant="ghost" disabled={["in_progress", "review", "qa"].includes(t.column)} aria-label={`Copy AI prompt for #${t.number}`} title={["in_progress", "review", "qa"].includes(t.column) ? "Someone is already working on this card" : "Copy AI prompt for this card"} onClick={() => copy(buildTaskPrompt(t, phase))}>
                          <Copy className="size-3.5" />
                        </Button>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
              {r.board.open.length > 20 && !all && <p className="mt-1 text-[12px] text-ink-3">…and {r.board.open.length - 20} more.</p>}
            </div>
          </section>

          {!r.ready && now && phase !== now && PHASES.indexOf(phase as (typeof PHASES)[number]) > PHASES.indexOf(now as (typeof PHASES)[number]) && (
            <p className="mt-4 flex items-center gap-1.5 text-[12.5px] text-ink-3">
              <Lock className="size-3.5" /> {phase} is a later phase. Finish {now} first; build a {phase} page only as a slice (finish-page --partial).
            </p>
          )}
          <p className="mt-4 flex items-center gap-1 text-[12px] text-ink-4">
            <ArrowRight className="size-3" /> AI tools: say “what should I build next?” or “close out phase {phase}”. Playbook: docs/team/BUILD_A_PAGE.md · docs/team/PHASE_CLOSEOUT.md
          </p>
        </>
      )}
    </div>
  );
}

function Track({ label, done, total, href }: { label: string; done: number; total: number; href: string }) {
  return (
    <Link href={href} className="rounded-ctl p-3 shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover">
      <p className="text-[11.5px] font-medium uppercase tracking-wide text-ink-4">{label}</p>
      <p className="mt-0.5 font-mono text-[18px] font-semibold tabular-nums">
        {done}
        <span className="text-ink-4">/{total}</span>
      </p>
      <Progress value={total ? (done / total) * 100 : 0} className="mt-1.5" />
    </Link>
  );
}

function CardChip({ label, item }: { label: string; item?: { number: number; column: string } | null }) {
  if (!item) return <span className="font-mono text-[11px] text-ink-4">{label} —</span>;
  const tint = item.column === "done" ? "at-green tint" : item.column === "todo" || item.column === "backlog" ? "bg-sunken text-ink-3" : "at-amber tint";
  return (
    <span className={cn("rounded-xs px-1.5 py-px font-mono text-[11px]", tint)} title={COLUMN_LABEL[item.column] ?? item.column}>
      {label} #{item.number}
    </span>
  );
}
