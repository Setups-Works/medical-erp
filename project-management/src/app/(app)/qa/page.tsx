"use client";

import { Search } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useMemo, useState } from "react";
import { PageHeader } from "@/components/page";
import { HowTo } from "@/components/qa/how-to";
import { Runner } from "@/components/qa/runner";
import { STATE, count, stateOf, useCatalogue, useQaStates, type CheckState } from "@/components/qa/shared";
import { TesterPicker } from "@/components/qa/tester-picker";
import { Avatar, Badge, Empty, Input, Progress, Skeleton } from "@/components/ui";
import { cn } from "@/lib/cn";
import { useMe, useUsers } from "@/lib/client";
import type { QaRow, QaState } from "@/lib/qa";
import type { QaKind } from "@/lib/qa-cases";

type Tab = "how" | QaKind | "bugs";
const TABS: { key: Tab; label: string }[] = [
  { key: "how", label: "How to test" },
  { key: "flow", label: "Whole software" },
  { key: "page", label: "Pages" },
  { key: "endpoint", label: "Endpoints" },
  { key: "bugs", label: "Bugs" },
];
const SHOW: { key: string; label: string; match: (c: ReturnType<typeof count>) => boolean }[] = [
  { key: "", label: "Any result", match: () => true },
  { key: "todo", label: "Not finished", match: (c) => c.none > 0 || c.again > 0 },
  { key: "fresh", label: "Not started", match: (c) => c.tested === 0 },
  { key: "bug", label: "Has a bug", match: (c) => c.bug > 0 },
  { key: "again", label: "Fixed, test again", match: (c) => c.again > 0 },
  { key: "blocked", label: "Blocked", match: (c) => c.blocked > 0 },
  { key: "passed", label: "Passed", match: (c) => c.ok > 0 && c.ok + c.skipped === c.total },
];
const STEP = 60;
const field = "h-8 max-w-full rounded-ctl bg-raised px-2 text-[13px] shadow-[inset_0_0_0_1px_var(--line-2)]";

export default function QaPage() {
  return (
    <Suspense>
      <Qa />
    </Suspense>
  );
}

function Qa() {
  const router = useRouter();
  const params = useSearchParams();
  const { data: rows, error } = useCatalogue();
  const { data: list, error: stateError } = useQaStates();
  const { data: users = [] } = useUsers();
  const { data: me } = useMe();
  const key = params.get("t");
  const who = params.get("who") ?? "";
  const tab = (TABS.find((t) => t.key === params.get("tab"))?.key ?? (who ? "page" : "flow")) as Tab;
  const [q, setQ] = useState("");
  const [group, setGroup] = useState("");
  const [show, setShow] = useState("");
  const [max, setMax] = useState(STEP);

  const states = useMemo(() => new Map((list ?? []).map((s) => [s.key, s] as [string, QaState])), [list]);
  const byKey = useMemo(() => new Map((rows ?? []).map((r) => [r.key, r] as [string, QaRow])), [rows]);
  // "GET /api/v1/x" and "/sales/pos" → their row, for the links between pages and endpoints
  const bySub = useMemo(() => new Map([...(rows ?? [])].reverse().map((r) => [r.sub, r] as [string, QaRow])), [rows]);

  /** Filters stay as they are while one target is open, so Back returns to the same list. */
  function go(change: Record<string, string | null>) {
    const next = new URLSearchParams(params.toString());
    for (const [k, v] of Object.entries(change)) if (v) next.set(k, v); else next.delete(k);
    router.push(`/qa${next.size ? `?${next}` : ""}`);
  }
  const reset = () => setMax(STEP);

  const person = who === "me" ? me?.id : who;
  const kind = tab === "how" || tab === "bugs" ? null : tab;
  const ofKind = useMemo(() => (rows ?? []).filter((r) => r.kind === kind), [rows, kind]);
  const groups = useMemo(() => [...new Set(ofKind.map((r) => r.group))], [ofKind]);
  const shown = useMemo(() => {
    const needle = q.trim().toLowerCase();
    const wanted = SHOW.find((s) => s.key === show)!;
    return ofKind.filter((r) => {
      const s = states.get(r.key);
      return (!group || r.group === group) && (!person || (person === "none" ? !s?.tester : s?.tester === person)) && (!needle || `${r.name} ${r.sub}`.toLowerCase().includes(needle)) && (!show || wanted.match(count([r], states)));
    });
  }, [ofKind, q, group, person, show, states]);

  if (error || stateError) return <p className="card mx-auto max-w-[1080px] p-4 text-[13.5px] text-critical">Couldn’t load the tests. Reload the page to try again.</p>;
  if (!rows || !list) return <div className="mx-auto max-w-[1080px] space-y-4"><PageHeader title="QA testing" /><Skeleton className="h-96" /></div>;

  const open = key ? byKey.get(key) : undefined;
  if (key) {
    const siblings = rows.filter((r) => r.kind === open?.kind && (!shown.length || open?.kind !== kind || shown.includes(r)));
    return (
      <div className="mx-auto max-w-[1080px]">
        {open ? (
          <Runner key={open.key} row={open} state={states.get(open.key)} users={users} related={bySub} next={siblings[siblings.indexOf(open) + 1]} onOpen={(k) => go({ t: k })} onBack={() => go({ t: null, tab: tab === "bugs" ? "bugs" : open.kind })} />
        ) : (
          <Empty>
            That test doesn’t exist any more. <Link className="underline" href="/qa">Back to QA testing</Link>
          </Empty>
        )}
      </div>
    );
  }

  const all = count(rows, states);
  const bugs = list.flatMap((s) => s.results.filter((r) => r.status === "bug").map((r) => ({ row: byKey.get(s.key)!, r }))).sort((a, b) => b.r.at.localeCompare(a.r.at));
  const stats: [string, number, CheckState | null][] = [["Checks", all.total, null], ["OK", all.ok, "ok"], ["Bugs", all.bug, "bug"], ["Test again", all.again, "again"], ["Blocked", all.blocked, "blocked"], ["Not tested", all.none, null]];

  return (
    <div className="mx-auto max-w-[1080px]">
      <PageHeader title="QA testing" subtitle="Test the software by hand, step by step, and mark each check OK or Bug." />
      <dl className="card mb-4 grid grid-cols-3 gap-y-3 p-4 sm:grid-cols-6">
        {stats.map(([label, n, s]) => (
          <div key={label}>
            <dt className="text-[12px] text-ink-3">{label}</dt>
            <dd className={cn("font-mono text-[18px] tabular-nums", s === "bug" && n > 0 && "text-critical", s === "ok" && n > 0 && "text-success")}>{n.toLocaleString("en-IN")}</dd>
          </div>
        ))}
      </dl>

      <div className="scroll-thin mb-4 flex gap-4 overflow-x-auto overflow-y-hidden border-b border-line" role="tablist" aria-label="What to test">
        {TABS.map((t) => (
          <button key={t.key} role="tab" aria-selected={tab === t.key} onClick={() => { setGroup(""); reset(); go({ tab: t.key }); }} className={cn("whitespace-nowrap border-b-2 pb-2 text-[13px] font-medium", tab === t.key ? "border-ink text-ink" : "border-transparent text-ink-3 hover:text-ink")}>
            {t.label} {t.key !== "how" && <span className="font-mono opacity-60">{t.key === "bugs" ? bugs.length : rows.filter((r) => r.kind === t.key).length}</span>}
          </button>
        ))}
      </div>

      {tab === "how" && <HowTo />}

      {tab === "bugs" &&
        (bugs.length === 0 ? (
          <Empty>No open bugs.</Empty>
        ) : (
          <ul className="card divide-y divide-line">
            {bugs.map(({ row, r }) => (
              <li key={`${row.key}#${r.caseId}`} className="flex flex-wrap items-center gap-3 px-4 py-3">
                <button className="min-w-0 flex-1 basis-64 text-left" onClick={() => go({ t: row.key })}>
                  <span className="block break-words text-[13.5px] font-medium">{r.note}</span>
                  <span className="block break-all text-[12px] text-ink-3">{row.name} · {row.sub}</span>
                </button>
                <Badge tint={STATE[stateOf(r)].tint}>{stateOf(r) === "again" ? "Fixed, test again" : "Open"}</Badge>
                {r.task && <Link className="text-[12.5px] underline" href={`/boards/${r.task.boardId}?task=${r.task.id}`}>Card #{r.task.number}</Link>}
                <Avatar user={users.find((u) => u.id === r.tester)} size={22} />
              </li>
            ))}
          </ul>
        ))}

      {kind && (
        <>
          <div className="mb-3 flex flex-wrap items-center gap-2">
            <label className="relative w-full sm:w-60">
              <Search className="pointer-events-none absolute left-2.5 top-2.5 size-3.5 text-ink-4" />
              <Input className="h-8 pl-8 text-[13px]" placeholder="Search name or address" aria-label="Search" value={q} onChange={(e) => { setQ(e.target.value); reset(); }} />
            </label>
            <select aria-label="Section" className={cn(field, "sm:max-w-56")} value={group} onChange={(e) => { setGroup(e.target.value); reset(); }}>
              <option value="">All sections</option>
              {groups.map((g) => <option key={g}>{g}</option>)}
            </select>
            <select aria-label="Result" className={field} value={show} onChange={(e) => { setShow(e.target.value); reset(); }}>
              {SHOW.map((s) => <option key={s.key} value={s.key}>{s.label}</option>)}
            </select>
            <select aria-label="Tester" className={field} value={who} onChange={(e) => { reset(); go({ who: e.target.value || null, tab }); }}>
              <option value="">Any tester</option>
              <option value="me">Me</option>
              <option value="none">No tester yet</option>
              {users.filter((u) => u.id !== me?.id).map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}
            </select>
            <span className="ml-auto">
              <TesterPicker keys={shown.map((r) => r.key)} tester={null} users={users} label={`Choose tester for all ${shown.length}`} />
            </span>
          </div>
          {shown.length === 0 ? (
            <Empty>Nothing matches these filters.</Empty>
          ) : (
            <ul className="card divide-y divide-line">
              {shown.slice(0, max).map((r, i) => {
                const s = states.get(r.key);
                const c = count([r], states);
                const passed = c.ok > 0 && c.ok + c.skipped === c.total;
                return (
                  <li key={r.key}>
                    {r.group !== shown[i - 1]?.group && <h2 className="bg-sunken px-4 py-1.5 text-[12px] font-medium text-ink-2">{r.group}</h2>}
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-2 px-4 py-2.5 hover:bg-hover">
                      <button className="min-w-0 flex-1 basis-64 text-left" onClick={() => go({ t: r.key, tab: kind })}>
                        <span className="block text-[13.5px] font-medium">{r.name}</span>
                        <span className="block break-all font-mono text-[11.5px] text-ink-3">{r.sub}</span>
                      </button>
                      {c.bug > 0 && <Badge tint="red">{c.bug} bug{c.bug === 1 ? "" : "s"}</Badge>}
                      {c.again > 0 && <Badge tint="violet">Test again</Badge>}
                      {c.blocked > 0 && <Badge tint="amber">Blocked</Badge>}
                      {passed && <Badge tint="green">Passed</Badge>}
                      <span className="flex w-28 items-center gap-2">
                        <Progress value={(c.tested / c.total) * 100} />
                        <span className="font-mono text-[11.5px] tabular-nums text-ink-3">{c.tested}/{c.total}</span>
                      </span>
                      <TesterPicker keys={[r.key]} tester={s?.tester ?? null} users={users} />
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
          {shown.length > max && (
            <button className="mt-3 w-full rounded-ctl py-2 text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover" onClick={() => setMax(max + STEP)}>
              Show more ({shown.length - max} left)
            </button>
          )}
        </>
      )}
    </div>
  );
}
