"use client";

import { Check, ChevronDown, Copy, PartyPopper, RefreshCw, Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Input, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { api, refresh, useMe } from "@/lib/client";
import { PHASES } from "@/lib/phase-gate";
import { COLUMN_TINT, useProductMap } from "@/lib/product";
import { FINISH_ALL_PROMPT, type PageRow, allPages, pageAllFeaturesPrompt } from "@/lib/ship";

const STATUS_LABEL: Record<PageRow["status"], string> = { completed: "Implemented", partial: "Partial", review: "In review", started: "Building", free: "To build" };
const STATUS_TINT: Record<PageRow["status"], "green" | "amber" | "violet" | "slate"> = { completed: "green", partial: "amber", review: "violet", started: "amber", free: "slate" };
/** Feature wording: To build → Building → In review → QA → Implemented (Done only when all its pages are Completed). */
const FEATURE_LABEL: Record<string, string> = { backlog: "To build", todo: "To build", missing: "To build", in_progress: "Building", review: "In review", qa: "QA", done: "Implemented" };
const FILTERS = [
  { key: "all", label: "Any status" },
  { key: "free", label: "To build" },
  { key: "started", label: "Building" },
  { key: "review", label: "In review" },
  { key: "completed", label: "Implemented" },
] as const;

export default function AllPages() {
  const { data: map } = useProductMap();
  const rows = useMemo(() => (map ? allPages(map) : null), [map]);
  const [phase, setPhase] = useState<string>("all");
  const [show, setShow] = useState<"open" | "all">("open");
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [status, setStatus] = useState<(typeof FILTERS)[number]["key"]>("all");
  const { data: me } = useMe();
  const admin = me?.role === "admin";
  const [busy, setBusy] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<string | null>(null);

  const total = useMemo(() => {
    const feats = new Map<string, boolean>();
    for (const r of rows ?? []) for (const f of r.features) feats.set(f.id, (feats.get(f.id) ?? true) && f.done);
    const pages = rows?.length ?? 0;
    const pagesDone = (rows ?? []).filter((r) => r.status === "completed").length;
    const featDone = [...feats.values()].filter(Boolean).length;
    return { pages, pagesDone, features: feats.size, featDone, built: pages > 0 && pagesDone === pages && featDone === feats.size };
  }, [rows]);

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

  const copy = (r: PageRow) => void navigator.clipboard.writeText(pageAllFeaturesPrompt(r)).then(() => toast.success(`Copied the prompt for “${r.page.name}”. Paste it into Claude Code, Codex, Cursor or Antigravity.`));

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader
        title="All pages, features and prompts"
        subtitle={
          <>
            Every page of every phase, the features it must deliver, and one prompt that makes the AI finish <b>all</b> of them. See the whole plan on <Link href="/ship" className="underline">Ship MENO</Link>.
          </>
        }
      />

      {rows && (
        <section className={cn("card mb-3 p-4", total.built && "shadow-[inset_0_0_0_2px_var(--success)]")}>
          <div className="flex flex-wrap items-center gap-3">
            {total.built ? <PartyPopper className="size-5 text-success" /> : null}
            <div className="min-w-0 flex-1">
              <p className="text-[15px] font-semibold">{total.built ? "Software build complete: every page is Implemented" : "Software build in progress"}</p>
              <p className="text-[12.5px] text-ink-3">
                Pages Implemented {total.pagesDone}/{total.pages} · Features Implemented {total.featDone}/{total.features}.{" "}
                {total.built ? (
                  <>
                    Now sign off the <Link href="/ship" className="underline">release gates</Link> (QA, security, compliance, offline sync, data, deploy, pilot) to call it complete.
                  </>
                ) : (
                  "It is complete when every page is Implemented and every feature is Implemented, then the release gates are signed off."
                )}
              </p>
            </div>
            {admin && (
              <Button onClick={sync} disabled={busy === "sync"} title="Moves every feature to Implemented whose pages are all Implemented">
                <RefreshCw className="size-3.5" /> Sync features
              </Button>
            )}
          </div>
          <Progress value={total.pages ? (total.pagesDone / total.pages) * 100 : 0} className="mt-3" />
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
                        {r.phase} · {r.page.group} · {r.owner} · {r.features.length - r.open.length}/{r.features.length} features Implemented
                      </span>
                    </span>
                  </button>
                  <Progress value={pct} className="hidden w-24 md:block" />
                  <Badge tint={STATUS_TINT[r.status]}>{STATUS_LABEL[r.status]}</Badge>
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
                  <Button onClick={() => copy(r)} disabled={r.status === "completed" && r.open.length === 0} title="Copy a prompt that finishes every feature on this page">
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
                              <span className="min-w-0 flex-1 truncate" title={f.name}>
                                {f.name}
                              </span>
                              <Badge tint={COLUMN_TINT[f.column] ?? "slate"}>{FEATURE_LABEL[f.column] ?? f.column}</Badge>
                            </li>
                          ))}
                        </ul>
                      )}
                    </div>
                    <div>
                      <h3 className="mb-1 text-[12px] font-medium uppercase tracking-wide text-ink-4">Prompt</h3>
                      <pre className="max-h-72 overflow-auto whitespace-pre-wrap rounded-ctl bg-sunken p-3 font-mono text-[11.5px] leading-relaxed text-ink-2">{pageAllFeaturesPrompt(r)}</pre>
                    </div>
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
