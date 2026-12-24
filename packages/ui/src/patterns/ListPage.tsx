import { cn } from "../cn";
import { PageHeader } from "../components/display";

type ListPageProps = {
  eyebrow?: React.ReactNode;
  title: React.ReactNode;
  description?: React.ReactNode;
  /** Primary actions top right (Add, Import). Hidden from people without the permission by the caller. */
  actions?: React.ReactNode;
  /** A strip of headline figures between the header and the toolbar. */
  figures?: React.ReactNode;
  /** The <SearchInput> and the filters (Segmented, Select) in one row. */
  toolbar?: React.ReactNode;
  /** Hint under the toolbar, e.g. "Type at least 2 letters to search." */
  hint?: React.ReactNode;
  /** The body: <DataList>, an error <Callout>, an <EmptyState> or a skeleton. */
  children: React.ReactNode;
  /** <Pagination> */
  footer?: React.ReactNode;
  /** One quiet centred line under the list: what the screen does or does not do yet. */
  note?: React.ReactNode;
  className?: string;
};

/**
 * The shell of every master / admin list: header, one toolbar row, the list, the pager. It draws no data and holds no
 * state, so server data stays in TanStack Query hooks and the permission check stays in the screen.
 */
export function ListPage({ eyebrow, title, description, actions, figures, toolbar, hint, children, footer, note, className }: ListPageProps) {
  return (
    <div className={cn("flex flex-col gap-4", className)}>
      <PageHeader eyebrow={eyebrow} title={title} description={description} actions={actions} className="mb-0" />
      {figures}
      {(toolbar || hint) && (
        <div className="flex flex-col gap-3">
          {toolbar && <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">{toolbar}</div>}
          {hint && <p className="text-[12.5px] text-ink-3">{hint}</p>}
        </div>
      )}
      {children}
      {footer}
      {note && <p className="mt-3 text-center text-[12px] text-ink-4">{note}</p>}
    </div>
  );
}
