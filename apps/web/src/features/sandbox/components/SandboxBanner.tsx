"use client";

import { Callout } from "@marunthagam/ui";
import { usePractising } from "@/stores/practice";
import { useSandbox } from "../queries";

/** Says plainly that nothing done here is real. */
export function SandboxBanner() {
  const { data } = useSandbox();
  // The practice company of the tour has its own bar.
  const practising = usePractising();
  if (!data?.practiceCopy || practising) return null;
  return (
    <div className="mb-3" data-testid="sandbox-banner">
      <Callout tone="warning">Practice copy. Nothing is emailed, texted or sent on WhatsApp from here.</Callout>
    </div>
  );
}
