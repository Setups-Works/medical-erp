import { Button, Skeleton } from "@marunthagam/ui";

/** Loading and error states inside a home card, kept small so one failed card never takes over the page. */
export function CardState({ query }: { query: { isPending: boolean; isError: boolean; refetch: () => unknown } }) {
  if (query.isError) {
    return (
      <p className="flex items-center gap-2 text-[13.5px] text-ink-3">
        Couldn’t load this.
        <Button variant="outline" size="sm" onClick={() => void query.refetch()}>
          Retry
        </Button>
      </p>
    );
  }
  return query.isPending ? <Skeleton className="h-40" /> : null;
}
