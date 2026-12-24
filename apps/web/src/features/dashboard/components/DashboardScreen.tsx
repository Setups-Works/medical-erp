"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import type { HomeWidget } from "@marunthagam/api-client";
import { Button, Callout, Kbd, PageHeader, Segmented, formatDayLong, formatMoney } from "@marunthagam/ui";
import { locate } from "@/config/nav";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { EXPIRY_PERMISSION, LOWSTOCK_VIEW } from "@/features/inventory/utils";
import { todayIso } from "@/features/onboarding/utils";
import { SALES_INVOICE_PERMISSION } from "@/features/sales/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { arrangeWidgets, redirectTarget, widgetValue } from "../home";
import { PERIODS } from "../overview";
import { useHomeDashboard, useHomeOverview } from "../queries";
import { DashCard } from "./DashCard";
import { DashboardSkeleton } from "./DashboardSkeleton";
import { KpiGrid } from "./KpiGrid";
import { KpiTile } from "./KpiTile";
import { MeterRow } from "./MeterRow";
import { BranchesCard } from "./home/BranchesCard";
import { ComplianceCard } from "./home/ComplianceCard";
import { DailySalesCard } from "./home/DailySalesCard";
import { InsightsCard } from "./home/InsightsCard";
import { LowStockCard } from "./home/LowStockCard";
import { NearExpiryCard } from "./home/NearExpiryCard";
import { OverviewStrip } from "./home/OverviewStrip";
import { PeriodModesCard } from "./home/PeriodModesCard";
import { PendingApprovalsCard } from "./home/PendingApprovalsCard";
import { RecentBillsCard } from "./home/RecentBillsCard";
import { SetupCard } from "./home/SetupCard";

const LANDED_KEY = "meno.landed";
const POS = locate("/sales/pos");

const greeting = () => {
  const hour = new Date().getHours();
  return hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
};

/**
 * Home dashboard (/dashboard): RPT-01 the owner's day, DSH-08 the widget library, DSH-01 role-based landing and ANX-05
 * highlights, laid out like docs/design/mockups/dashboard-demo.html. The period strip, the daily chart and the payment modes
 * come from GET /api/v1/dashboard/home/overview for the chosen period and branch; the rest from GET /api/v1/dashboard/home: the
 * API sends only the widgets this person's permissions allow and the route they land on (configuration, not code). Each
 * card below reads its own endpoint and shows only with its permission. The first time per sign-in, a person whose landing
 * is elsewhere (the counter, the stock or finance dashboard) is moved there; the menu's Dashboard item still comes here.
 */
export function DashboardScreen() {
  const user = useSessionUser();
  const { has } = usePermissions();
  const router = useRouter();
  const home = useHomeDashboard();
  const { items: branches, branch } = useActiveBranch();
  const [period, setPeriod] = useState<string>("TODAY");
  const overview = useHomeOverview(branch?.id, period);
  const shown = PERIODS.find((p) => p.value === period) ?? PERIODS[0];
  const kpis = overview.data?.kpis ?? [];
  const days = overview.data?.days ?? [];
  const firstName = user?.fullName?.split(" ")[0];
  const landing = home.data?.landing;
  useEffect(() => {
    if (!landing) return;
    const target = redirectTarget(landing, sessionStorage.getItem(LANDED_KEY) === "1");
    sessionStorage.setItem(LANDED_KEY, "1");
    if (target) router.replace(target);
  }, [landing, router]);

  // The Branches card shows branch performance, so its list widget is left out for people who get that card.
  const { headline, more, lists } = arrangeWidgets((home.data?.widgets ?? []).filter((w) => !(w.code === "BRANCH_PERFORMANCE" && has("reporting.branch.view"))));
  const place = branch?.name ?? (branches.length > 1 ? "All branches" : branches[0]?.name);

  return (
    <div data-testid="dashboard">
      <PageHeader
        eyebrow={[formatDayLong(todayIso()), place].filter(Boolean).join(" · ")}
        title={firstName ? `${greeting()}, ${firstName}` : greeting()}
        actions={
          <>
            {has("purchase.invoice.create") && (
              <Link href="/purchase/invoices/new/" className="inline-flex h-[34px] items-center rounded-ctl bg-raised px-3.5 text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover hover:text-ink">
                New purchase
              </Link>
            )}
            {POS?.permission && has(POS.permission) && (
              <Link href="/sales/pos/" className="inline-flex h-[34px] items-center gap-1.5 rounded-ctl bg-accent px-3.5 text-[13px] font-medium text-paper hover:opacity-90">
                New bill
                {POS.shortcut && <Kbd className="hidden text-paper opacity-80 shadow-none lg:inline-flex">{POS.shortcut}</Kbd>}
              </Link>
            )}
          </>
        }
      />
      {home.isError && (
        <Callout tone="critical" className="mb-4" action={<Button variant="outline" size="sm" onClick={() => void home.refetch()}>Try again</Button>}>
          {problemMessage(home.error, "Couldn’t load the dashboard.")}
        </Callout>
      )}
      {home.isPending && (
        <div className="mb-4" aria-busy="true" aria-label="Loading">
          <DashboardSkeleton tiles={6} />
        </div>
      )}
      <div className="mb-4">
        <Segmented aria-label="Period" value={period} onValueChange={setPeriod} options={PERIODS.map((p) => ({ value: p.value, label: p.label }))} />
      </div>
      {overview.isError && !home.isError && (
        <Callout tone="critical" className="mb-4" action={<Button variant="outline" size="sm" onClick={() => void overview.refetch()}>Try again</Button>}>
          {problemMessage(overview.error, "Couldn’t load the figures.")}
        </Callout>
      )}
      {kpis.length > 0 ? (
        <div className="mb-4" aria-busy={overview.isPlaceholderData}>
          <OverviewStrip kpis={kpis} versus={shown.versus} label={shown.label} />
        </div>
      ) : (
        // Someone with none of the period figures (a stock keeper, a counter operator) gets their own at the top.
        headline.length > 0 &&
        !overview.isPending && (
          <div className="mb-4">
            <Strip widgets={headline} label="Today" testId="home-headline" />
          </div>
        )
      )}
      <div className="grid gap-4 lg:grid-cols-12">
        {days.length > 0 && <DailySalesCard days={days} className="lg:col-span-8" />}
        {overview.data?.paymentTotal != null && <PeriodModesCard modes={overview.data.paymentModes ?? []} total={overview.data.paymentTotal} note={shown.label.toLowerCase()} className="lg:col-span-4" />}
        {has(EXPIRY_PERMISSION) && <NearExpiryCard className="lg:col-span-6" />}
        {has(LOWSTOCK_VIEW) && <LowStockCard className="lg:col-span-6" />}
        {has(SALES_INVOICE_PERMISSION) && <RecentBillsCard className="lg:col-span-8" />}
        {has("reporting.branch.view") && <BranchesCard className="lg:col-span-4" />}
        {has("approval.request.view") && <PendingApprovalsCard className="lg:col-span-6" />}
        {has("compliance.licence.view") && <ComplianceCard className="lg:col-span-6" />}
        {lists.map((w) => (
          <DashCard key={w.code} title={w.label ?? ""} href={`${w.route}/`} linkLabel="View all" className="lg:col-span-6" data-testid={`tile-${w.code}`}>
            {(w.rows ?? []).length ? (
              <ol>
                {(w.rows ?? []).map((r) => (
                  <MeterRow key={r.label} label={r.label} value={w.code === "BRANCH_PERFORMANCE" ? formatMoney(r.value) : r.value} />
                ))}
              </ol>
            ) : (
              <p className="text-[13.5px] text-ink-3">Nothing yet.</p>
            )}
          </DashCard>
        ))}
        <InsightsCard insights={home.data?.insights ?? []} className="lg:col-span-6" />
      </div>
      {more.length > 0 && (
        <div className="mt-4">
          <Strip widgets={more} label="More figures" testId="home-more" className="sm:grid-cols-[repeat(auto-fit,minmax(220px,1fr))]" />
        </div>
      )}
      {has("tenancy.onboarding.view") && (
        <div className="mt-4">
          <SetupCard />
        </div>
      )}
    </div>
  );
}

/** One strip of figures; each opens the screen that explains it. */
function Strip({ widgets, label, testId, className }: { widgets: HomeWidget[]; label: string; testId: string; className?: string }) {
  return (
    <section aria-label={label} data-testid={testId}>
      <KpiGrid className={className}>
        {widgets.map((w) => (
          <KpiTile key={w.code} id={w.code ?? ""} title={w.label ?? ""} value={widgetValue(w)} reason={w.reason} href={w.route ? `${w.route}/` : undefined} />
        ))}
      </KpiGrid>
    </section>
  );
}
