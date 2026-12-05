import { cn } from "../cn";
import { Card, PageHeader } from "../components/display";

export type ReportFigure = { label: string; value: React.ReactNode; hint?: React.ReactNode };

type ReportPageProps = {
  eyebrow?: React.ReactNode;
  title: React.ReactNode;
  description?: React.ReactNode;
  /** Export / Print buttons. Say "Prepares" not "files": exports are downloads, never filings (rule 15). */
  actions?: React.ReactNode;
  /** A <FilterBar> (period, branch, party...). */
  filters?: React.ReactNode;
  /** Totals above the table (count, amount). Amounts come formatted from formatMoney. */
  figures?: readonly ReportFigure[];
  /** The <DataTable> / <DataList>, or an error / empty state. */
  children: React.ReactNode;
  /** <Pagination> */
  footer?: React.ReactNode;
  className?: string;
};

/** Report shell: header with export, filter bar, figures, the table, the pager. Filters live in the URL or screen state, data in TanStack Query. */
export function ReportPage({ eyebrow, title, description, actions, filters, figures, children, footer, className }: ReportPageProps) {
  return (
    <div className={cn("flex flex-col gap-4", className)}>
      <PageHeader eyebrow={eyebrow} title={title} description={description} actions={actions} className="mb-0" />
      {filters}
      {figures && figures.length > 0 && (
        <dl className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="report-figures">
          {figures.map((f) => (
            <Card key={f.label} className="flex flex-col gap-1 p-4">
              <dt className="text-[12px] text-ink-3">{f.label}</dt>
              <dd className="font-display text-[22px] leading-none font-semibold tabular-nums text-ink">{f.value}</dd>
              {f.hint && <dd className="text-[12px] text-ink-3">{f.hint}</dd>}
            </Card>
          ))}
        </dl>
      )}
      {children}
      {footer}
    </div>
  );
}
