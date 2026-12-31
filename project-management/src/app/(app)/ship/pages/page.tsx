"use client";

import { Check, ChevronDown, Copy, PartyPopper, RefreshCw, Search } from "lucide-react";
import Link from "next/link";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Input, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { api, refresh, useMe } from "@/lib/client";
import { useLive } from "@/components/live";
import { PHASES } from "@/lib/phase-gate";
import { COLUMN_TINT, useProductMap } from "@/lib/product";
import { buildTaskPrompt } from "@/lib/phase-gate";
import { useReports } from "@/lib/reports";
import { FINISH_ALL_PROMPT, type PageRow, activeHolder, allPages, overall, pageAllFeaturesPrompt, readyToClose, startedBy } from "@/lib/ship";

const STATUS_LABEL: Record<PageRow["status"], string> = { completed: "Complete", partial: "Partial", review: "In review", started: "In progress", free: "To build" };
const STATUS_TINT: Record<PageRow["status"], "green" | "amber" | "violet" | "slate"> = { completed: "green", partial: "amber", review: "violet", started: "amber", free: "slate" };
/** Feature wording: To build → Building → In review → QA → Implemented (Done only when all its pages are Completed). */
const FEATURE_LABEL: Record<string, string> = { backlog: "To build", todo: "To build", missing: "To build", in_progress: "Building", review: "In review", qa: "QA", done: "Implemented" };
const FILTERS = [
  { key: "all", label: "Any status" },
  { key: "free", label: "To build" },
  { key: "started", label: "In progress" },
  { key: "review", label: "In review" },
  { key: "completed", label: "Complete" },
] as const;

export default function AllPages() {
  const { data: map } = useProductMap();
  const { reports } = useReports();
  const rows = useMemo(() => (map ? allPages(map) : null), [map]);
  const [phase, setPhase] = useState<string>("all");
  const [show, setShow] = useState<"open" | "all">("open");
  const [q, setQ] = useState(() => (typeof window === "undefined" ? "" : new URLSearchParams(window.location.search).get("q") ?? "")); // ?q=<route> is the link `agent-task` prints
  const [open, setOpen] = useState<string | null>(null);
  const [status, setStatus] = useState<(typeof FILTERS)[number]["key"]>("all");
  const { data: me } = useMe();
  const admin = me?.role === "admin";
  const [busy, setBusy] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<string | null>(null);

  const { connected } = useLive();

  // Realtime. The Hub already pushes every change (merge workflow, finish-page, ticks) to open tabs; this adds a
  // 30 s refresh as a safety net when the stream drops, a toast when a page becomes Implemented, and an automatic
  // feature sync for admins so a feature closes the moment its last page does.
  useEffect(() => {
    const t = setInterval(() => {
      if (document.visibilityState === "visible") refresh("/api/product-map", "/api/tasks");
    }, 30_000);
    return () => clearInterval(t);
  }, []);
  const seen = useRef<Map<string, PageRow["status"]> | null>(null);
  useEffect(() => {
    if (!rows) return;
    const now = new Map(rows.map((r) => [r.page.id, r.status] as [string, PageRow["status"]]));
    if (seen.current) {
      for (const r of rows) {
        const before = seen.current.get(r.page.id);
        if (before && before !== r.status && r.status === "completed") toast.success(`${r.page.name} is now Complete`);
        else if (before && before !== r.status && r.status === "review") toast(`${r.page.name} is in review: PR open`);
      }
    }
    seen.current = now;
  }, [rows]);
  const owed = useMemo(() => readyToClose(rows ?? []), [rows]);
  const syncing = useRef(false);
  useEffect(() => {
    if (!admin || owed.length === 0 || syncing.current) return;
    syncing.current = true;
    api<{ moved: { number: number }[] }>("/api/phase-gate/sync", { method: "POST" })
      .then((res) => {
        refresh("/api/product-map", "/api/tasks");
        if (res.moved.length) toast.success(`${res.moved.length} feature${res.moved.length === 1 ? "" : "s"} closed automatically: all their pages are Implemented`);
      })
      .catch(() => {})
      .finally(() => setTimeout(() => (syncing.current = false), 60_000));
  }, [admin, owed.length]);

  // Same numbers as Build plan: pages, features and board cards of every phase.
  const o = useMemo(() => (reports ? overall(reports) : null), [reports]);
  const built = !!o && o.pages.done === o.pages.total && o.features.done === o.features.total && o.board.done === o.board.total && o.all.total > 0;
  const boardOpen = useMemo(() => PHASES.flatMap((ph) => (reports?.[ph].board.open ?? []).map((t) => ({ t, ph }))), [reports]);

  async function accept(r: PageRow) {
    setBusy(r.page.id);
    try {
      await api("/api/phase-gate/accept", { method: "POST", json: { group: r.page.group, name: r.page.name } });
      refresh("/api/product-map", "/api/tasks", "/api/boards");
      toast.success(`“${r.page.name}” accepted: page Implemented, its features updated`);
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(null);
      setConfirm(null);
    }
  }

  async function sync() {
    setBusy("sync");
    try {
      const res = await api<{ moved: { number: number }[] }>("/api/phase-gate/sync", { method: "POST" });
      refresh("/api/product-map", "/api/tasks");
      toast.success(res.moved.length ? `${res.moved.length} feature${res.moved.length === 1 ? "" : "s"} → Implemented` : "No feature has all its pages Implemented yet.");
    } catch (e) {
      toast.error((e as Error).message);
    } finally {
      setBusy(null);
    }
  }

  const list = useMemo(() => {
    const needle = q.trim().toLowerCase();
    return (rows ?? []).filter(
      (r) =>
        (phase === "all" || r.phase === phase) &&
        (status === "all" || r.status === status || (status === "started" && r.status === "partial")) &&
        (show === "all" || r.status !== "completed" || r.open.length > 0) &&
        (!needle || `${r.page.name} ${r.page.route} ${r.features.map((f) => `${f.id} ${f.name}`).join(" ")}`.toLowerCase().includes(needle)),
    );
  }, [rows, phase, show, q, status]);

  const counts = useMemo(() => {
    const c: Record<string, number> = { all: 0 };
    for (const r of rows ?? []) {
      if (show === "all" || r.status !== "completed" || r.open.length) {
        c.all++;
        c[r.phase] = (c[r.phase] ?? 0) + 1;
      }
    }
    return c;
  }, [rows, show]);

  // Copying the prompt is the moment a developer hands the page to their AI, so it takes the page for them: the
  // Backend and Frontend cards are created and assigned to them, and the row reads "In progress · Started by <dev>"
  // for everyone (live) until the merge makes it Complete. A page someone else holds is still copied (continuing
  // their work is allowed); a page that is already Complete is never claimed.
  async function copy(r: PageRow) {
    // One page, one developer: a page somebody else is building is never handed to a second person (admins may
    // still copy it to take over on purpose).
    const holder = activeHolder(r);
    const mine = !!holder && holder.toLowerCase() === (me?.name ?? "").toLowerCase();
    if (holder && !mine && !admin) {
      toast.error(`“${r.page.name}” is being built by ${holder}. Pick another page (the NEXT one in phase order).`);
      return;
    }
    try {
      await navigator.clipboard.writeText(pageAllFeaturesPrompt(r, me?.name));
    } catch {
      toast.error("Couldn’t copy the prompt. Open the row and copy it from the Prompt box.");
      return;
    }
    if (holder) {
      toast.success(mine ? `Copied the prompt for “${r.page.name}”. You hold it: continue your branch.` : `Copied. “${r.page.name}” is held by ${holder}: you are taking it over as admin.`);
      if (mine || !admin) return;
    }
    if (r.status === "completed" && r.open.length === 0) return;
    try {
      await api("/api/pages/task", { method: "POST", json: { group: r.page.group, name: r.page.name } });
      refresh("/api/product-map", "/api/tasks", "/api/boards");
      toast.success(`Copied. “${r.page.name}” is now In progress under your name; nobody else can take it until it is merged.`);
    } catch (e) {
      toast.warning(`Copied, but the page was not marked In progress: ${(e as Error).message}`);
    }
  }

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader
        title="All pages, features and prompts"
        subtitle={
          <>
            Every page of every phase, the features it must deliver, and one prompt that makes the AI finish <b>all</b> of them. See the whole plan on <Link href="/ship" className="underline">Ship Marunthagam</Link>.
          </>
        }
      />

      {rows && o && (
        <section className={cn("card mb-3 p-4", built && "shadow-[inset_0_0_0_2px_var(--success)]")}>
          <div className="flex flex-wrap items-center gap-3">
            {built ? <PartyPopper className="size-5 text-success" /> : null}
            <div className="min-w-0 flex-1">
              <p className="flex items-center gap-2 text-[15px] font-semibold">
                <span className={cn("inline-flex items-center gap-1 rounded-xs px-1.5 py-px text-[11px] font-medium", connected ? "at-green tint" : "at-amber tint")} title={connected ? "Updates arrive live: merges, ticks and new PRs appear without reloading" : "Live stream reconnecting; refreshing every 30 s"}>
                  <span className={cn("size-1.5 rounded-full", connected ? "bg-success" : "bg-warning")} /> {connected ? "Live" : "Reconnecting"}
                </span>
                {built ? "Software build complete: pages, features and board are all Implemented" : "Software build in progress"}
              </p>
              <p className="text-[12.5px] text-ink-3">
                Pages {o.pages.done}/{o.pages.total} · Features {o.features.done}/{o.features.total} · Board cards {o.board.done}/{o.board.total}: the same three tracks as{" "}
                <Link href="/build" className="underline">Build plan</Link>, so finishing this list finishes that one.{" "}
                {built ? (
                  <>
                    Now sign off the <Link href="/ship" className="underline">release gates</Link> to call it complete.
                  </>
                ) : (
                  "Complete means all three tracks full, then the release gates signed off."
                )}
              </p>
            </div>
            {admin && (
              <Button onClick={sync} disabled={busy === "sync"} title="Moves every feature to Implemented whose pages are all Implemented">
                <RefreshCw className="size-3.5" /> Sync features
              </Button>
            )}
          </div>
          <Progress value={o.all.percent} className="mt-3" />
        </section>
      )}

      <section className="card mb-3 flex flex-wrap items-center gap-3 p-3">
        <p className="min-w-0 flex-1 text-[12.5px] text-ink-3">
          <b className="text-ink-2">The software is built when every page below is Completed</b> (each page prompt makes the AI finish every feature, with tests, no hard-coding and docs). Then sign off the <Link href="/ship" className="underline">release gates</Link>. To let one AI work through all pages in order, use the finisher prompt.
        </p>
        <Button variant="primary" onClick={() => void navigator.clipboard.writeText(FINISH_ALL_PROMPT).then(() => toast.success("Copied the finish-everything prompt."))}>
          <Copy className="size-3.5" /> Copy finish-everything prompt
        </Button>
      </section>

      <div className="mb-3 flex flex-wrap items-center gap-2">
        <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Phase">
          {["all", ...PHASES].map((p) => (
            <button key={p} role="tab" aria-selected={phase === p} onClick={() => setPhase(p)} className={cn("rounded-ctl px-2.5 py-1 text-[12.5px] shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover", phase === p && "bg-ink text-paper shadow-none hover:bg-ink")}>
              {p === "all" ? "All" : p} <span className="font-mono text-[11px] opacity-70">{counts[p] ?? 0}</span>
            </button>
          ))}
        </div>
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Status">
          {FILTERS.map((f) => (
            <button key={f.key} aria-pressed={status === f.key} onClick={() => setStatus(f.key)} className={cn("rounded-ctl px-2.5 py-1 text-[12.5px] shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover", status === f.key && "bg-ink text-paper shadow-none hover:bg-ink")}>
              {f.label}
            </button>
          ))}
        </div>
        <label className="relative ml-auto min-w-[220px] flex-1 md:max-w-[320px] md:flex-none">
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-3.5 text-ink-4" />
          <Input className="pl-8" placeholder="Search page, route or feature" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search" />
        </label>
        <Button variant="ghost" onClick={() => setShow(show === "open" ? "all" : "open")}>
          {show === "open" ? "Showing: open only" : "Showing: all pages"}
        </Button>
      </div>

      {!rows ? (
        <Skeleton className="h-96" />
      ) : list.length === 0 ? (
        <p className="card p-4 text-[13px] text-ink-3">No page matches.</p>
      ) : (
        <ul className="card divide-y divide-line">
          {list.map((r) => {
            const isOpen = open === r.page.id;
            const pct = r.features.length ? Math.round(((r.features.length - r.open.length) / r.features.length) * 100) : r.status === "completed" ? 100 : 0;
            return (
              <li key={r.page.id} className="px-4 py-2.5">
                <div className="flex flex-wrap items-center gap-3">
                  <button className="flex min-w-0 flex-1 items-start gap-2 text-left" aria-expanded={isOpen} onClick={() => setOpen(isOpen ? null : r.page.id)}>
                    <ChevronDown className={cn("mt-0.5 size-4 shrink-0 transition-transform", isOpen && "rotate-180")} />
                    <span className="min-w-0">
                      <span className="block text-[13.5px] font-medium">
                        {r.page.name} <code className="ml-1 font-mono text-[11.5px] text-ink-4">{r.page.route}</code>
                      </span>
                      <span className="block text-[12px] text-ink-3">
                        {r.phase} page · {r.page.group} · {r.owner} · {startedBy(r) ? `Started by ${startedBy(r)}` : "Not started"} · {r.features.length - r.open.length - r.features.filter((f) => f.builtOn && !f.done).length}/{r.features.length} features Complete
                        {r.features.some((f) => f.builtOn && !f.done) && ` · ${r.features.filter((f) => f.builtOn && !f.done).length} built on another page`}
                      </span>
                    </span>
                  </button>
                  <Progress value={pct} className="hidden w-24 md:block" />
                  <Badge tint={STATUS_TINT[r.status]}>
                    {STATUS_LABEL[r.status]}
                    {r.status === "started" && startedBy(r) ? ` · ${startedBy(r)}` : ""}
                  </Badge>
                  {activeHolder(r) && r.status !== "started" && <Badge tint="amber">Building: {activeHolder(r)}</Badge>}
                  {admin && r.status !== "completed" && r.status !== "partial" && r.status !== "free" &&
                    (confirm === r.page.id ? (
                      <span className="flex items-center gap-1.5">
                        <span className="text-[12px] text-ink-3">Fully built?</span>
                        <Button variant="primary" disabled={busy === r.page.id} onClick={() => accept(r)}>
                          <Check className="size-3.5" /> Yes, accept
                        </Button>
                        <Button variant="ghost" onClick={() => setConfirm(null)}>
                          Not yet
                        </Button>
                      </span>
                    ) : (
                      <Button onClick={() => setConfirm(r.page.id)} title="After reviewing and merging the PR: ticks BE + FE ready, cards Done, page Implemented">
                        Accept page…
                      </Button>
                    ))}
                  <Button onClick={() => copy(r)} disabled={(r.status === "completed" && r.open.length === 0) || (!!activeHolder(r) && activeHolder(r)?.toLowerCase() !== (me?.name ?? "").toLowerCase() && !admin)} title={activeHolder(r) && activeHolder(r)?.toLowerCase() !== (me?.name ?? "").toLowerCase() ? `${activeHolder(r)} is building this page` : "One prompt for the whole page: builds what is missing, or verifies and accepts it when it is already built"}>
                    <Copy className="size-3.5" /> Copy prompt
                  </Button>
                </div>
                {isOpen && (
                  <div className="mt-3 grid gap-3 pl-6 lg:grid-cols-2">
                    <div>
                      <h3 className="mb-1 text-[12px] font-medium uppercase tracking-wide text-ink-4">Features ({r.features.length})</h3>
                      {r.features.length === 0 ? (
                        <p className="text-[12.5px] text-ink-3">No feature is listed on this page. The prompt tells the AI to build what the page row in PAGES.md describes.</p>
                      ) : (
                        <ul className="space-y-1">
                          {r.features.map((f) => (
                            <li key={f.id} className="flex items-center gap-2 text-[12.5px]">
                              <code className="font-mono text-[11.5px] text-ink-3">{f.id}</code>
                              <span className="font-mono text-[10.5px] text-ink-4">{f.phase}</span>
                              <span className="min-w-0 flex-1 truncate" title={f.name}>
                                {f.name}
                              </span>
                              {f.builtOn && !f.done && (
                                <span className="shrink-0 text-[11px] text-ink-3" title={`${f.id} is built once, on “${f.builtOn.name}” ${f.builtOn.route}${f.builtOn.by ? ` (${f.builtOn.by})` : ""}`}>
                                  built on {f.builtOn.name}
                                </span>
                              )}
                              <Badge tint={COLUMN_TINT[f.column] ?? "slate"}>{FEATURE_LABEL[f.column] ?? f.column}</Badge>
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                    <div>
                      <h3 className="mb-1 text-[12px] font-medium uppercase tracking-wide text-ink-4">Prompt</h3>
                      <pre className="max-h-72 overflow-auto whitespace-pre-wrap rounded-ctl bg-sunken p-3 font-mono text-[11.5px] leading-relaxed text-ink-2">{pageAllFeaturesPrompt(r, me?.name)}</pre>
                    </div>
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {/* Board cards: foundation, decisions, QA, compliance. Part of the same three tracks. */}
      {reports && (
        <section className="mt-6">
          <h2 className="mb-1 text-[15.5px] font-semibold">
            Board cards ({boardOpen.filter(({ ph }) => phase === "all" || ph === phase).length} open)
          </h2>
          <p className="mb-2 text-[12.5px] text-ink-3">Foundation, decisions, QA and compliance cards. They count toward the phase gate in Build plan, so the AI does them too (build-task playbook).</p>
          <ul className="card divide-y divide-line">
            {boardOpen
              .filter(({ ph, t }) => (phase === "all" || ph === phase) && (!q.trim() || `${t.number} ${t.title}`.toLowerCase().includes(q.trim().toLowerCase())))
              .map(({ t, ph }) => {
                const active = ["in_progress", "review", "qa"].includes(t.column);
                return (
                  <li key={t.id} className="flex items-center gap-3 px-4 py-2 text-[12.5px]">
                    <code className="font-mono text-[11.5px] text-ink-3">#{t.number}</code>
                    <Link href={`/boards/${t.boardId}?task=${t.id}`} className="min-w-0 flex-1 truncate hover:underline" title={t.title}>
                      {t.title}
                    </Link>
                    <span className="font-mono text-[11px] text-ink-4">{ph}</span>
                    <Badge tint={COLUMN_TINT[t.column] ?? "slate"}>{FEATURE_LABEL[t.column] ?? t.column}</Badge>
                    <Button size="icon" variant="ghost" disabled={active} aria-label={`Copy prompt for #${t.number}`} title={active ? "Someone is already working on this card" : "Copy prompt for this card"} onClick={() => void navigator.clipboard.writeText(buildTaskPrompt(t, ph)).then(() => toast.success(`Copied the prompt for #${t.number}.`))}>
                      <Copy className="size-3.5" />
                    </Button>
                  </li>
                );
              })}
          </ul>
        </section>
      )}
    </div>
  );
}
