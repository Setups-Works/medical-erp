import Link from "next/link";
import { Callout } from "@marunthagam/ui";

/** "Merged into <name>" on a supplier / customer that Party merge (PTY-31) retired; links to the survivor. Nothing when it was not merged. */
export function PartyMergedNotice({ intoId, intoName, href, noun }: { intoId?: string; intoName?: string; href: (id: string) => string; noun: string }) {
  if (!intoId) return null;
  return (
    <div data-testid="party-merged-banner">
      <Callout tone="info">
        Merged into{" "}
        <Link href={href(intoId)} className="font-medium underline underline-offset-2" data-testid="party-merged-link">
          {intoName ?? `another ${noun}`}
        </Link>
        . This {noun} is inactive and can’t be changed.
      </Callout>
    </div>
  );
}
