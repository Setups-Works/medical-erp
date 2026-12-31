import { Button, Callout } from "@marunthagam/ui";

/** A dashboard or widget that could not load, with a way to try again. */
export function DashboardError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}>
      {message}
    </Callout>
  );
}
