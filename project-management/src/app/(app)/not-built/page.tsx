"use client";

import { ChevronDown, Copy, Search } from "lucide-react";
import useSWR from "swr";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Input } from "@/components/ui";
import { cn } from "@/lib/cn";
import { api, fetcher, refresh, useMe } from "@/lib/client";
import type { GapRow } from "@/lib/gap-state";
import data from "@/generated/not-built.json";
import { GAPS, KINDS, type GapKind, gapPrompt, noticePrompt, unverifiedPrompt } from "@/lib/not-built";

type Tab = "all" | GapKind | "done" | "screens" | "unverified";
const TINT: Record<GapKind, "red" | "amber" | "violet" | "slate"> = { build: "red", connect: "amber", stale: "violet", external: "slate" };

type Row = { key: string; title: string; gapId?: string; state?: GapRow; sub: string; badge?: { tint: "red" | "amber" | "violet" | "slate"; label: string }; lines: string[]; prompt: string };

function copy(text: string, what: string) {
  navigator.clipboard.writeText(text).then(
    () => toast.success(`Copied ${what}.`),
    () => toast.error("Couldn’t copy. Open the row and select the prompt."),
  );
}

export default function NotBuilt() {
  const [tab, setTab] = useState<Tab>("all");
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  // The merge marks a gap built from CI, outside this server's live stream, so the page also re-reads every 30 s.
  const { data: states } = useSWR<GapRow[]>("/api/gaps", fetcher, { refreshInterval: 30_000 });
  const { data: me } = useMe();
  const admin = me?.role === "admin";
  const byId = useMemo(() => new Map((states ?? []).map((s) => [s.gapId, s])), [states]);
  const left = useMemo(() => GAPS.filter((g) => byId.get(g.id)?.state !== "done"), [byId]);
  const built = GAPS.length - left.length;

  async function change(id: string, action: "claim" | "release" | "done" | "reopen") {
    try {
      await api("/api/gaps", { method: "POST", json: { id, action } });
    } catch (e) {
      toast.error((e as Error).message);
      return false;
    } finally {
      await refresh("/api/gaps");
    }
    return true;
  }

  // Copying a prompt hands the item to an AI, so it takes it: everyone sees who is on it until the merge.
  async function copyRow(r: Row) {
    if (r.gapId && r.state?.state !== "done" && !(await change(r.gapId, "claim"))) return;
    copy(r.prompt, `the prompt for “${r.title}”`);
  }

  const screens = useMemo(() => {
    const by = new Map<string, typeof data.notices>();
    for (const n of data.notices) for (const r of n.routes.length ? n.routes : ["(shared component)"]) by.set(r, [...(by.get(r) ?? []), n]);
    return [...by].sort(([a], [b]) => a.localeCompare(b));
  }, []);

  const rows = useMemo<Row[]>(() => {
    if (tab === "screens")
      return screens.map(([route, items]) => ({ key: route, title: route, sub: `${items.length} message${items.length === 1 ? "" : "s"} on this screen`, lines: items.map((n) => `“${n.text}”  ${n.file}:${n.line}`), prompt: noticePrompt(route, items) }));
    if (tab === "unverified")
      return data.unverified.map((u, i) => ({ key: `u${i}`, title: u.area, sub: "Built, but not proven to work", lines: [u.note], prompt: unverifiedPrompt(u.area, u.note) }));
    const shown = tab === "done" ? GAPS.filter((g) => byId.get(g.id)?.state === "done") : left.filter((g) => tab === "all" || g.kind === tab);
    return shown.map((g) => ({
      key: g.id,
      gapId: g.id,
      state: byId.get(g.id),
      title: g.title,
      sub: `${g.area} · ${g.routes.join(", ")}`,
      badge: { tint: TINT[g.kind], label: KINDS.find((k) => k.key === g.kind)!.label },
      lines: [`Today: ${g.evidence}`, `Done when: ${g.todo}`],
      prompt: gapPrompt(g),
    }));
  }, [tab, screens, left, byId]);

  const needle = q.trim().toLowerCase();
  const list = rows.filter((r) => !needle || `${r.title} ${r.sub} ${r.lines.join(" ")}`.toLowerCase().includes(needle));
  const tabs: { key: Tab; label: string; count: number }[] = [
    { key: "all", label: "Left to build", count: left.length },
    ...KINDS.map((k) => ({ key: k.key as Tab, label: k.label, count: left.filter((g) => g.kind === k.key).length })),
    { key: "done", label: "Done", count: built },
    { key: "screens", label: "Screens with a message", count: screens.length },
    { key: "unverified", label: "Not verified", count: data.unverified.length },
  ];
  const help =
    tab === "done"
      ? "Built and merged. An admin can reopen one that turns out to be incomplete."
      : tab === "screens"
      ? "Every screen of the web app that tells the user something is not built, with the exact words."
      : tab === "unverified"
        ? "Rows of CURRENT_STATE.md that say the work was not compiled, run or tried. Some may be out of date."
        : (KINDS.find((k) => k.key === tab)?.help ?? "Copying a prompt marks the item as yours. Merging its pull request moves it to Done.");

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader
        title="Not built yet"
        subtitle={states ? `${left.length} of ${GAPS.length} left to build, ${built} done. One prompt per item.` : "What the code still lacks, even where the board shows Done. One prompt per item."}
        actions={
          <Button variant="primary" disabled={list.length === 0 || tab === "done"} onClick={() => copy(list.map((r) => r.prompt).join("\n\n---\n\n"), `${list.length} prompts`)}>
            <Copy className="size-3.5" /> Copy {list.length} prompts
          </Button>
        }
      />

      <div className="mb-2 flex flex-wrap items-center gap-2">
        <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Kind of gap">
          {tabs.map((t) => (
            <button key={t.key} role="tab" aria-selected={tab === t.key} onClick={() => setTab(t.key)} className={cn("rounded-ctl px-2.5 py-1 text-[12.5px] shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover", tab === t.key && "bg-ink text-paper shadow-none hover:bg-ink")}>
              {t.label} <span className="font-mono text-[11px] opacity-70">{t.count}</span>
            </button>
          ))}
        </div>
        <label className="relative ml-auto min-w-[220px] flex-1 md:max-w-[300px] md:flex-none">
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-3.5 text-ink-4" />
          <Input className="pl-8" placeholder="Search feature or screen" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search" />
        </label>
      </div>
      <p className="mb-3 text-[12.5px] text-ink-3">{help}</p>

      {list.length === 0 ? (
        <p className="card p-4 text-[13px] text-ink-3">Nothing matches.</p>
      ) : (
        <ul className="card divide-y divide-line">
          {list.map((r) => {
            const isOpen = open === r.key;
            return (
              <li key={r.key} className="px-4 py-2.5">
                <div className="flex flex-wrap items-center gap-3">
                  <button className="flex min-w-0 flex-1 items-start gap-2 text-left" aria-expanded={isOpen} onClick={() => setOpen(isOpen ? null : r.key)}>
                    <ChevronDown className={cn("mt-0.5 size-4 shrink-0 transition-transform", isOpen && "rotate-180")} />
                    <span className="min-w-0">
                      <span className="block text-[13.5px] font-medium">{r.title}</span>
                      <span className="block break-words text-[12px] text-ink-3">{r.sub}</span>
                    </span>
                  </button>
                  {r.badge && <Badge tint={r.badge.tint}>{r.badge.label}</Badge>}
                  {r.state?.state === "started" && <Badge tint="amber">In progress · {r.state.by}</Badge>}
                  {r.state?.state === "done" && (
                    <>
                      <Badge tint="green">Done · {r.state.by}</Badge>
                      {r.state.pr && (
                        <a className="text-[12.5px] underline" href={r.state.pr} target="_blank" rel="noreferrer">
                          Pull request
                        </a>
                      )}
                    </>
                  )}
                  {r.gapId && r.state?.state === "started" && (admin || r.state.by === me?.name) && (
                    <Button variant="ghost" onClick={() => void change(r.gapId!, "release")}>
                      Release
                    </Button>
                  )}
                  {r.gapId && admin && (
                    <Button variant="ghost" onClick={() => void change(r.gapId!, r.state?.state === "done" ? "reopen" : "done")}>
                      {r.state?.state === "done" ? "Reopen" : "Mark done"}
                    </Button>
                  )}
                  {r.state?.state !== "done" && (
                    <Button onClick={() => void copyRow(r)}>
                      <Copy className="size-3.5" /> Copy prompt
                    </Button>
                  )}
                </div>
                {isOpen && (
                  <div className="mt-3 grid gap-3 pl-6 lg:grid-cols-2">
                    <ul className="space-y-1.5 text-[12.5px] text-ink-2">
                      {r.lines.map((l) => (
                        <li key={l} className="break-words">
                          {l}
                        </li>
                      ))}
                    </ul>
                    <pre className="max-h-72 overflow-auto whitespace-pre-wrap rounded-ctl bg-sunken p-3 font-mono text-[11.5px] leading-relaxed text-ink-2">{r.prompt}</pre>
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
