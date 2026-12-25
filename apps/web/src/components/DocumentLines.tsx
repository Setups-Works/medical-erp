"use client";

type Props = {
  /** The search that adds a line; left out when the lines come from another document. */
  search?: React.ReactNode;
  heading?: string;
  count?: string;
  note?: React.ReactNode;
  empty?: { title: string; text?: string; testId?: string };
  error?: React.ReactNode;
  children?: React.ReactNode;
  "data-testid"?: string;
};

/** The lines of a document being typed: the search on top, then the grid edge to edge, or a quiet line while it is empty. */
export function DocumentLines({ search, heading, count, note, empty, error, children, "data-testid": testId }: Props) {
  return (
    <section aria-label="Lines" className="rounded-card border border-line bg-raised" data-testid={testId}>
      <div className="flex flex-wrap items-start gap-3 px-4 py-3.5">
        {search ? <div className="max-w-xl min-w-0 flex-1 basis-64">{search}</div> : heading && <h2 className="text-[14px] font-medium text-ink">{heading}</h2>}
        {count && <span className={search ? "text-[12.5px] text-ink-3 sm:pt-8" : "text-[12.5px] text-ink-3"}>{count}</span>}
        {note && <span className={search ? "text-[12.5px] text-ink-3 sm:ml-auto sm:pt-8" : "text-[12.5px] text-ink-3 sm:ml-auto"}>{note}</span>}
      </div>
      {empty ? (
        <div className="border-t border-line px-4 py-10 text-center text-[13.5px] text-ink-3" data-testid={empty.testId}>
          <p className="font-medium text-ink">{empty.title}</p>
          {empty.text && <p>{empty.text}</p>}
        </div>
      ) : (
        children
      )}
      {error && <div role="alert" className="border-t border-line px-4 py-2.5 text-[12.5px] text-critical">{error}</div>}
    </section>
  );
}
