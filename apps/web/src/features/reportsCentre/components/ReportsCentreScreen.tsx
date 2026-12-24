"use client";

import Link from "next/link";
import type { ReportCentre, ReportCentreReport } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Icon, PageHeader, Skeleton, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useReportCentre, useSetFavourite } from "../queries";
import { groupReports, reportHref } from "../utils";
import { SavedFilters } from "./SavedFilters";

/**
 * Reports centre (/reports, RPT-13): the reports this person may open (each by the permission it names), starred
 * favourites on top, recently opened reports, and saved filters that open a report with the filter applied. Any
 * signed-in person; the API shows only what they may open.
 */
export function ReportsCentreScreen() {
  const centre = useReportCentre();
  return (
    <div className="flex flex-col gap-8" data-testid="reports-centre">
      <PageHeader eyebrow="Reports" title="Reports centre" description="Find a report, star the ones you use, and save the filters you repeat." className="mb-0" />
      {centre.isPending ? (
        <Skeleton className="h-64 w-full" />
      ) : centre.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void centre.refetch()} data-testid="reports-retry">Try again</Button>}>
          {problemMessage(centre.error, "Couldn't load the reports.")}
        </Callout>
      ) : (
        <Body centre={centre.data} />
      )}
    </div>
  );
}

function Body({ centre }: { centre: ReportCentre }) {
  const reports = centre.reports ?? [];
  const byCode = new Map(reports.map((r) => [r.code ?? "", r]));
  const favourites = reports.filter((r) => r.favourite);
  const recent = (centre.recent ?? []).flatMap((r) => {
    const report = byCode.get(r.code ?? "");
    return report ? [{ report, openedAt: r.openedAt }] : [];
  });
  if (reports.length === 0) {
    return <EmptyState title="No reports are available for your role yet. Ask the business owner if you need one." />;
  }
  return (
    <>
      {favourites.length > 0 && (
        <Section title="Favourites" testId="reports-favourites">
          <ReportList reports={favourites} />
        </Section>
      )}
      {recent.length > 0 && (
        <Section title="Recently opened" testId="reports-recent">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {recent.map(({ report, openedAt }) => (
              <li key={report.code} className="flex items-center justify-between gap-3 px-4 py-2.5">
                <Link href={reportHref(report.route)} className="text-[13.5px] text-ink underline-offset-2 hover:underline">{report.label}</Link>
                <span className="text-[12.5px] text-ink-3">{formatDate(openedAt)}</span>
              </li>
            ))}
          </ul>
        </Section>
      )}
      {groupReports(reports).map((g) => (
        <Section key={g.group} title={g.group} testId={`reports-group-${g.group}`}>
          <ReportList reports={g.reports} />
        </Section>
      ))}
      <SavedFilters centre={centre} />
    </>
  );
}

function Section({ title, testId, children }: { title: string; testId: string; children: React.ReactNode }) {
  return (
    <section className="flex flex-col gap-3" aria-label={title} data-testid={testId}>
      <h2 className="text-[14px] font-medium text-ink">{title}</h2>
      {children}
    </section>
  );
}

function ReportList({ reports }: { reports: ReportCentreReport[] }) {
  return (
    <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
      {reports.map((r) => (
        <ReportRow key={r.code} report={r} />
      ))}
    </ul>
  );
}

function ReportRow({ report }: { report: ReportCentreReport }) {
  const set = useSetFavourite();
  const code = report.code ?? "";
  const on = Boolean(report.favourite);
  return (
    <li className="flex items-start gap-3 px-4 py-3" data-testid={`report-${code}`}>
      <button
        type="button"
        className="mt-0.5 rounded-control p-1 text-ink-3 hover:text-ink focus-visible:outline-2 focus-visible:outline-ink"
        aria-pressed={on}
        aria-label={on ? `Remove ${report.label} from favourites` : `Add ${report.label} to favourites`}
        disabled={set.isPending}
        onClick={() => set.mutate({ code, on: !on })}
        data-testid={`report-${code}-favourite`}
      >
        <Icon name="star" className={on ? "fill-current text-ink" : undefined} />
      </button>
      <div className="flex min-w-0 flex-1 flex-col">
        <Link href={reportHref(report.route)} className="text-[13.5px] font-medium text-ink underline-offset-2 hover:underline">{report.label}</Link>
        <span className="text-[12.5px] text-ink-3">{report.description}</span>
      </div>
      {set.isError && <Badge tint="red">Couldn&rsquo;t save</Badge>}
    </li>
  );
}
