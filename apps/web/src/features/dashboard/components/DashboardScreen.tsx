"use client";

import Link from "next/link";
import { useMemo } from "react";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { Badge, Button, Callout, Card, Icon, PageHeader, Progress, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { buildMenu, canOpen } from "@/config/nav";
import { landingPath } from "@/features/auth/utils";
import { useChecklist } from "@/features/onboarding/queries";
import { progress, todayIso } from "@/features/onboarding/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { groupWidgets, insightText, redirectTarget, widgetValue } from "../home";
import { useHomeDashboard } from "../queries";
import { KpiGrid } from "./KpiGrid";
import { KpiTile } from "./KpiTile";

const ONBOARDING_VIEW = "tenancy.onboarding.view";

const LANDED_KEY = "meno.landed";

/**
 * Home dashboard (/dashboard): RPT-01 the owner's day, DSH-08 the widget library, DSH-01 role-based landing and ANX-05
 * highlights. Everything comes from GET /api/v1/dashboard/home: the API sends only the widgets this person's permissions
 * allow and the route they land on (configuration, not code). The first time per sign-in, a person whose landing is
 * elsewhere (the counter, the stock or finance dashboard) is moved there; the menu's Dashboard item still comes here.
 */
export function DashboardScreen() {
  const user = useSessionUser();
  const permissions = usePermissions();
  const router = useRouter();
  const home = useHomeDashboard();
  const firstName = user?.fullName?.split(" ")[0];
  const ready = useMemo(
    () => buildMenu(null, permissions.has).flatMap((g) => g.sections.flatMap((s) => s.items)).filter((i) => i.route !== "/dashboard" && canOpen(i, permissions.has)),
    [permissions],
  );
  const landing = home.data?.landing;
  useEffect(() => {
    if (!landing) return;
    const target = redirectTarget(landing, sessionStorage.getItem(LANDED_KEY) === "1");
    sessionStorage.setItem(LANDED_KEY, "1");
    if (target) router.replace(target);
  }, [landing, router]);

  const groups = groupWidgets(home.data?.widgets ?? []);
  const insights = home.data?.insights ?? [];

  return (
    <div data-testid="dashboard">
      <PageHeader eyebrow={formatDate(todayIso())} title={firstName ? `Hello, ${firstName}` : "Hello"} description="Your pharmacy at a glance." />
      {home.isError && (
        <Callout tone="critical" className="mb-3" action={<Button variant="outline" size="sm" onClick={() => void home.refetch()}>Try again</Button>}>
          {problemMessage(home.error, "Couldn’t load the dashboard.")}
        </Callout>
      )}
      {insights.length > 0 && (
        <Card className="mb-3 flex flex-col gap-2" data-testid="dashboard-insights">
          <h2 className="text-[15px] font-medium text-ink">Worth a look</h2>
          <ul className="flex flex-col gap-1.5">
            {insights.map((i, n) => (
              <li key={`${i.code}-${n}`} className="flex items-start gap-2 text-[13.5px] text-ink-2" data-testid={`insight-${i.code}`}>
                <Badge tint={i.tone === "GOOD" ? "green" : i.tone === "WARN" ? "amber" : "slate"}>{i.tone === "GOOD" ? "Good" : i.tone === "WARN" ? "Watch" : "Note"}</Badge>
                <Link href={`${i.route}/`} className="min-w-0 flex-1 underline-offset-2 hover:underline">
                  {insightText(i)}
                </Link>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {home.isPending && (
        <div className="mb-3 grid gap-3 sm:grid-cols-2 xl:grid-cols-4" aria-busy="true" aria-label="Loading">
          {Array.from({ length: 4 }, (_, i) => (
            <Skeleton key={i} className="h-[92px] rounded-card" />
          ))}
        </div>
      )}
      {groups.map(({ group, widgets }) => (
        <section key={group} className="mb-4" aria-labelledby={`group-${group}`} data-testid={`group-${group}`}>
          <h2 id={`group-${group}`} className="mb-2 text-[13px] font-medium text-ink-3">{group}</h2>
          <KpiGrid>
            {widgets.map((w) =>
              w.kind === "LIST" ? (
                <Card key={w.code} className="flex h-full flex-col gap-2" data-testid={`tile-${w.code}`}>
                  <Link href={`${w.route}/`} className="text-[13px] font-medium text-ink-3 hover:text-ink">{w.label}</Link>
                  {(w.rows ?? []).length ? (
                    <ol className="flex flex-col gap-1 text-[13.5px]">
                      {(w.rows ?? []).map((r) => (
                        <li key={r.label} className="flex justify-between gap-2">
                          <span className="min-w-0 truncate text-ink-2">{r.label}</span>
                          <span className="font-mono tabular-nums text-ink">{w.code === "BRANCH_PERFORMANCE" ? formatMoney(r.value) : r.value}</span>
                        </li>
                      ))}
                    </ol>
                  ) : (
                    <p className="text-[13.5px] text-ink-3">Nothing yet.</p>
                  )}
                </Card>
              ) : (
                <WidgetTile key={w.code} code={w.code ?? ""} title={w.label ?? ""} value={widgetValue(w)} reason={w.reason} route={w.route} />
              ),
            )}
          </KpiGrid>
        </section>
      ))}
      <div className="mt-3 grid gap-3 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        {permissions.has(ONBOARDING_VIEW) && <SetupCard />}
        <Card className="flex flex-col gap-3">
          <h2 className="text-[15px] font-medium text-ink">Open now</h2>
          {permissions.isPending ? (
            <Skeleton className="h-16" />
          ) : ready.length ? (
            <ul className="flex flex-col gap-1" data-testid="dashboard-ready">
              {ready.map((i) => (
                <li key={i.route}>
                  <Link href={`${i.route}/`} className="flex h-9 items-center gap-2 rounded-ctl px-2 text-[13.5px] text-ink-2 hover:bg-hover hover:text-ink">
                    <span className="flex-1">{i.label}</span>
                    <span className="text-[12px] text-ink-4">{i.group}</span>
                    <Icon name="arrow-right" className="text-ink-4" />
                  </Link>
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-[13.5px] text-ink-3">Nothing else is open to you yet. Your owner can give you access from Users & Roles.</p>
          )}
        </Card>
      </div>
    </div>
  );
}

/** A widget tile that links to the screen that explains the figure. */
function WidgetTile({ code, title, value, reason, route }: { code: string; title: string; value: string | null; reason?: string | null; route?: string }) {
  const tile = <KpiTile id={code} title={title} value={value} reason={reason} />;
  return route ? (
    <Link href={`${route}/`} className="block h-full rounded-card focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring">
      {tile}
    </Link>
  ) : (
    tile
  );
}

/** Set-up progress until go-live. Hidden once live, and for people who can't see onboarding. */
function SetupCard() {
  const checklist = useChecklist();
  if (checklist.isPending) return <Skeleton className="h-[148px] rounded-card" />;
  if (checklist.isError || !checklist.data || checklist.data.live) return null;
  const { done, total } = progress(checklist.data);
  return (
    <Card className="flex flex-col gap-3" data-testid="dashboard-setup">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-[15px] font-medium text-ink">Finish setting up</h2>
        <span className="font-mono text-[12.5px] text-ink-3 tabular-nums">
          {done}/{total}
        </span>
      </div>
      <Progress value={done} max={Math.max(total, 1)} label="Required set-up steps done" />
      <p className="text-[13.5px] text-ink-3">Billing opens after go-live. Pick up where you left off.</p>
      <div>
        <Link href={landingPath(checklist.data)} className="inline-flex h-8 items-center gap-1.5 rounded-ctl bg-ink px-3 text-[13px] font-medium text-paper hover:opacity-90">
          Continue set-up
          <Icon name="arrow-right" />
        </Link>
      </div>
    </Card>
  );
}
