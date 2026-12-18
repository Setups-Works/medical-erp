"use client";

import { ChevronDown, Copy, Search } from "lucide-react";
import Link from "next/link";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Input, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { PHASES } from "@/lib/phase-gate";
import { COLUMN_LABEL, COLUMN_TINT, useProductMap } from "@/lib/product";
import { type PageRow, allPages, pageAllFeaturesPrompt } from "@/lib/ship";

const STATUS_LABEL: Record<PageRow["status"], string> = { completed: "Completed", partial: "Partial", review: "In review", started: "In progress", free: "Free: take it" };
const STATUS_TINT: Record<PageRow["status"], "green" | "amber" | "violet" | "blue"> = { completed: "green", partial: "amber", review: "violet", started: "amber", free: "blue" };

export default function AllPages() {
  const { data: map } = useProductMap();
  const rows = useMemo(() => (map ? allPages(map) : null), [map]);
  const [phase, setPhase] = useState<string>("all");
  const [show, setShow] = useState<"open" | "all">("open");
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);

  const list = useMemo(() => {
    const needle = q.trim().toLowerCase();
    return (rows ?? []).filter(
      (r) =>
        (phase === "all" || r.phase === phase) &&
        (show === "all" || r.status !== "completed" || r.open.length > 0) &&
        (!needle || `${r.page.name} ${r.page.route} ${r.features.map((f) => `${f.id} ${f.name}`).join(" ")}`.toLowerCase().includes(needle)),
    );
  }, [rows, phase, show, q]);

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

      <div className="mb-3 flex flex-wrap items-center gap-2">
        <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Phase">
          {["all", ...PHASES].map((p) => (
            <button key={p} role="tab" aria-selected={phase === p} onClick={() => setPhase(p)} className={cn("rounded-ctl px-2.5 py-1 text-[12.5px] shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover", phase === p && "bg-ink text-paper shadow-none hover:bg-ink")}>
              {p === "all" ? "All" : p} <span className="font-mono text-[11px] opacity-70">{counts[p] ?? 0}</span>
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
                        {r.phase} · {r.page.group} · {r.owner} · {r.features.length - r.open.length}/{r.features.length} features Done
                      </span>
                    </span>
                  </button>
                  <Progress value={pct} className="hidden w-24 md:block" />
                  <Badge tint={STATUS_TINT[r.status]}>{STATUS_LABEL[r.status]}</Badge>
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
                              <Badge tint={COLUMN_TINT[f.column] ?? "slate"}>{COLUMN_LABEL[f.column] ?? f.column}</Badge>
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
