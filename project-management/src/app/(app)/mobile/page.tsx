"use client";

import { Copy, Search } from "lucide-react";
import { useMemo, useState } from "react";
import { toast } from "sonner";
import { PageHeader } from "@/components/page";
import { Badge, Button, Input, Progress } from "@/components/ui";
import { api, refresh, useMe, useTasks } from "@/lib/client";
import { cn } from "@/lib/cn";
import { MOBILE, MOBILE_ALL_PROMPT, type MobileFoundation, type MobileScreen, foundationPrompt, isFoundationCard, screenPrompt } from "@/lib/mobile";
import { useProductMap } from "@/lib/product";
import { type PageRow, activeHolder, allPages, pageAllFeaturesPrompt } from "@/lib/ship";

type Tint = "green" | "amber" | "violet" | "slate";
const SCREEN_STATUS: Record<PageRow["status"], [string, Tint]> = { completed: ["Complete", "green"], partial: ["Partly built", "amber"], review: ["In review", "violet"], started: ["In progress", "amber"], free: ["To build", "slate"] };
const CARD_STATUS: Record<string, [string, Tint]> = { in_progress: ["In progress", "amber"], review: ["In review", "violet"], qa: ["QA", "violet"], done: ["Complete", "green"] };

const chip = (on: boolean) => cn("rounded-ctl px-2.5 py-1 text-[12.5px] shadow-[inset_0_0_0_1px_var(--line)] hover:bg-hover", on && "bg-ink text-paper shadow-none hover:bg-ink");

/** Hub → Mobile app: the one app for every role, its foundation and screens with a mock-up and a prompt each. */
export default function MobileApp() {
  const { data: map } = useProductMap();
  const { data: cards } = useTasks(`phase=${MOBILE.phase}&limit=500`);
  const { data: me } = useMe();
  const [menu, setMenu] = useState("all");
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);

  // Live state exists only after the plan was imported into the Hub; until then the page shows the plan itself.
  const rows = useMemo(() => new Map((map ? allPages(map) : []).map((r) => [r.page.route, r] as const)), [map]);
  const imported = MOBILE.screens.some((s) => rows.has(s.route));
  const cardOf = (f: MobileFoundation) => cards?.find((t) => isFoundationCard(t.title, f.id));
  const built = MOBILE.screens.filter((s) => rows.get(s.route)?.status === "completed").length + MOBILE.foundation.filter((f) => cardOf(f)?.column === "done").length;
  const total = MOBILE.screens.length + MOBILE.foundation.length;

  const needle = q.trim().toLowerCase();
  const shown = MOBILE.screens.filter((s) => (menu === "all" || s.menus.includes("all") || s.menus.includes(menu)) && (!needle || `${s.name} ${s.route} ${s.features.join(" ")} ${s.what}`.toLowerCase().includes(needle)));

  async function copy(text: string, done: string) {
    try {
      await navigator.clipboard.writeText(text);
      toast.success(done);
      return true;
    } catch {
      toast.error("Couldn’t copy. Open the item and copy the prompt from its box.");
      return false;
    }
  }

  /** Same rule as Pages + prompts: copying a screen's prompt takes the screen, so two people never build it. */
  async function copyScreen(s: MobileScreen) {
    const row = rows.get(s.route);
    const holder = row ? activeHolder(row) : null;
    const mine = holder?.toLowerCase() === me?.name.toLowerCase();
    if (holder && !mine) return void toast.error(`${s.name} is being built by ${holder}. Pick another screen.`);
    if (!(await copy(row ? pageAllFeaturesPrompt(row, me?.name) : screenPrompt(s), `Copied the prompt for ${s.name}.`))) return;
    if (!row || holder || row.status === "completed") return;
    try {
      await api("/api/pages/task", { method: "POST", json: { group: row.page.group, name: row.page.name } });
      refresh("/api/product-map", "/api/tasks", "/api/boards");
      toast.success(`${s.name} is now In progress under your name.`);
    } catch (e) {
      toast.warning(`Copied, but the screen was not marked In progress: ${(e as Error).message}`);
    }
  }

  return (
    <div className="mx-auto max-w-[1180px]">
      <PageHeader
        title="Mobile app"
        subtitle="One Marunthagam app for retailers, distributors and salesmen. The sign-in decides the screens."
        actions={
          <Button variant="primary" onClick={() => void copy(MOBILE_ALL_PROMPT, "Copied the prompt that builds the app piece by piece.")}>
            <Copy className="size-3.5" /> Copy build-the-app prompt
          </Button>
        }
      />

      <section className="card mb-6 p-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <p className="text-[14px] font-medium">
            {built} of {total} parts complete
          </p>
          <p className="text-[12.5px] text-ink-3">
            {MOBILE.foundation.length} foundation parts, {MOBILE.screens.length} screens
          </p>
        </div>
        <Progress value={(built / total) * 100} className="mt-3" />
        {map && !imported && <p className="mt-3 text-[12.5px] text-ink-3">The plan is not imported into the Hub yet, so nothing can be marked In progress. An admin runs the seed once; the prompts work already.</p>}
      </section>

      <h2 className="mb-1 text-[15.5px] font-semibold">Who sees what</h2>
      <p className="mb-3 text-[12.5px] text-ink-3">The bottom menu comes from permissions. Somebody with more than one job finds the other screens under More. Pick a menu to filter the screens.</p>
      <div className="scroll-thin mb-6 flex gap-3 overflow-x-auto pb-2">
        {MOBILE.menus.map((m) => (
          <button key={m.key} aria-pressed={menu === m.key} onClick={() => setMenu(menu === m.key ? "all" : m.key)} className={cn("card flex w-[204px] shrink-0 flex-col justify-start overflow-hidden text-left hover:bg-hover", menu === m.key && "shadow-[inset_0_0_0_2px_var(--ink)]")}>
            <Shot name={m.picture} alt={`Home for ${m.name}`} className="h-[190px] w-full border-b border-line object-cover object-top" />
            <span className="block p-3">
              <span className="block text-[13.5px] font-medium">{m.name}</span>
              <span className="mt-0.5 block text-[12px] text-ink-3">{m.tabs.join(" · ")}</span>
            </span>
          </button>
        ))}
      </div>

      <h2 className="mb-1 text-[15.5px] font-semibold">Foundation, built first</h2>
      <p className="mb-3 text-[12.5px] text-ink-3">{MOBILE.stages[0].goal}</p>
      <ul className="card mb-6 divide-y divide-line">
        {MOBILE.foundation.map((f) => {
          const card = cardOf(f);
          const [label, tint] = CARD_STATUS[card?.column ?? ""] ?? ["To build", "slate"];
          const text = foundationPrompt(f, card?.number);
          return (
            <li key={f.id} className="px-4 py-2.5">
              <div className="flex flex-wrap items-center gap-3">
                <button className="min-w-0 flex-1 basis-[220px] text-left" aria-expanded={open === f.id} onClick={() => setOpen(open === f.id ? null : f.id)}>
                  <span className="block text-[13.5px] font-medium">
                    {f.title} <code className="ml-1 font-mono text-[11.5px] text-ink-4">{f.id}</code>
                  </span>
                  <span className="block text-[12px] text-ink-3">
                    {f.needs.length ? `After ${f.needs.join(", ")}` : "Start here"}
                    {card ? ` · card #${card.number}` : ""}
                  </span>
                </button>
                <Badge tint={tint}>{label}</Badge>
                <Button onClick={() => void copy(text, `Copied the prompt for ${f.title}.`)}>
                  <Copy className="size-3.5" /> Copy prompt
                </Button>
              </div>
              {open === f.id && (
                <div className="mt-3 grid gap-4 lg:grid-cols-2">
                  <div className="grid content-start gap-3">
                    <Lines title="Build" items={f.build} />
                    <Lines title="Done when" items={f.done} />
                  </div>
                  <Prompt text={text} />
                </div>
              )}
            </li>
          );
        })}
      </ul>

      <div className="mb-3 flex flex-wrap items-center gap-2">
        <h2 className="mr-2 text-[15.5px] font-semibold">Screens</h2>
        <button aria-pressed={menu === "all"} onClick={() => setMenu("all")} className={chip(menu === "all")}>
          All
        </button>
        {MOBILE.menus.map((m) => (
          <button key={m.key} aria-pressed={menu === m.key} onClick={() => setMenu(m.key)} className={chip(menu === m.key)}>
            {m.name}
          </button>
        ))}
        <label className="relative ml-auto min-w-[200px] flex-1 md:max-w-[280px]">
          <Search className="pointer-events-none absolute left-2.5 top-2.5 size-3.5 text-ink-4" />
          <Input className="pl-8" placeholder="Search screens" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search screens" />
        </label>
      </div>

      {shown.length === 0 && <p className="card p-4 text-[13px] text-ink-3">No screen matches.</p>}
      {MOBILE.stages.map((st) => {
        const list = shown.filter((s) => s.stage === st.key);
        if (!list.length) return null;
        return (
          <section key={st.key} className="mb-7">
            <h3 className="text-[14px] font-semibold">
              {st.name} <span className="ml-1 font-mono text-[11.5px] font-normal text-ink-4">{st.key}</span>
            </h3>
            <p className="mb-3 text-[12.5px] text-ink-3">Finished when: {st.exit}</p>
            <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
              {list.map((s) => {
                const row = rows.get(s.route);
                const holder = row ? activeHolder(row) : null;
                const [label, tint] = SCREEN_STATUS[row?.status ?? "free"];
                const isOpen = open === s.key;
                return (
                  <li key={s.key} className={cn("card overflow-hidden", isOpen && "sm:col-span-2 xl:col-span-3")}>
                    <div className="flex gap-3 p-3">
                      <Shot name={s.key} alt={`Mock-up of ${s.name}`} className={cn("shrink-0 self-start rounded-ctl border border-line", isOpen ? "w-[200px] max-sm:w-[104px]" : "w-[104px]")} />
                      <div className="flex min-w-0 flex-1 flex-col">
                        <p className="text-[13.5px] font-medium">{s.name}</p>
                        <p className="truncate font-mono text-[11px] text-ink-4">{s.route}</p>
                        <p className={cn("mt-1 text-[12.5px] text-ink-3", !isOpen && "line-clamp-3")}>{s.what}</p>
                        <p className="mt-2">
                          <Badge tint={tint}>{holder ? `${label} · ${holder}` : label}</Badge>
                        </p>
                        {isOpen && (
                          <div className="mt-3 hidden gap-3 sm:grid lg:grid-cols-2">
                            <ScreenFacts s={s} />
                          </div>
                        )}
                        <div className="mt-auto flex flex-wrap gap-1.5 pt-3">
                          <Button onClick={() => void copyScreen(s)}>
                            <Copy className="size-3.5" /> Copy prompt
                          </Button>
                          <Button variant="ghost" aria-expanded={isOpen} onClick={() => setOpen(isOpen ? null : s.key)}>
                            {isOpen ? "Close" : "Details"}
                          </Button>
                        </div>
                      </div>
                    </div>
                    {isOpen && (
                      <div className="grid gap-4 border-t border-line p-4">
                        <div className="grid gap-3 sm:hidden">
                          <ScreenFacts s={s} />
                        </div>
                        <Prompt text={row ? pageAllFeaturesPrompt(row, me?.name) : screenPrompt(s)} />
                      </div>
                    )}
                  </li>
                );
              })}
            </ul>
          </section>
        );
      })}
    </div>
  );
}

function Shot({ name, alt, className }: { name: string; alt: string; className?: string }) {
  // eslint-disable-next-line @next/next/no-img-element -- small static mock-ups; the image optimiser would only add work
  return <img src={`/mobile/${name}.webp`} alt={alt} width={560} height={1213} loading="lazy" className={className} />;
}

function ScreenFacts({ s }: { s: MobileScreen }) {
  return (
    <>
      <Lines title="Shows" items={s.shows} />
      <Lines title="Does" items={s.does} />
      <Lines title="Without a connection" items={[s.offline]} />
      <Lines title="Stays on the computer" items={[s.notOnPhone]} />
      <Lines title="Permissions" items={s.permissions.length ? s.permissions : ["Signed in"]} mono={s.permissions.length > 0} />
      <Lines title="Endpoints" items={s.api.map((a) => a.replace("/api/v1", ""))} mono />
    </>
  );
}

function Lines({ title, items, mono }: { title: string; items: string[]; mono?: boolean }) {
  return (
    <div className="min-w-0">
      <h4 className="mb-1 text-[12px] font-medium text-ink-4">{title}</h4>
      <ul className={cn("space-y-0.5 text-[12.5px] text-ink-2", mono && "font-mono text-[11.5px]")}>
        {items.map((x) => (
          <li key={x} className="break-words">
            {x.replace(/`/g, "")}
          </li>
        ))}
      </ul>
    </div>
  );
}

function Prompt({ text }: { text: string }) {
  return (
    <div className="min-w-0">
      <h4 className="mb-1 text-[12px] font-medium text-ink-4">Prompt</h4>
      <pre className="max-h-72 overflow-auto whitespace-pre-wrap break-words rounded-ctl bg-sunken p-3 font-mono text-[11.5px] leading-relaxed text-ink-2">{text}</pre>
    </div>
  );
}
