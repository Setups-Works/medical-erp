import { Button, Callout } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export function LoadError({ error, what, onRetry }: { error: unknown; what: string; onRetry: () => void }) {
  return (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}>
      {problemMessage(error, `Couldn't load ${what}.`)}
    </Callout>
  );
}
