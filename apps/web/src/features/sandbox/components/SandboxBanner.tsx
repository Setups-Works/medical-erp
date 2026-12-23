"use client";

import { Callout } from "@meno/ui";
import { useSandbox } from "../queries";

/** Says plainly that nothing done here is real. */
export function SandboxBanner() {
  const { data } = useSandbox();
  if (!data?.practiceCopy) return null;
  return (
    <div className="mb-3" data-testid="sandbox-banner">
      <Callout tone="warning">Practice copy. Nothing is emailed, texted or sent on WhatsApp from here.</Callout>
    </div>
  );
}
