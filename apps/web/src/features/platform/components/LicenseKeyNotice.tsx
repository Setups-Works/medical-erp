"use client";

import { useState } from "react";
import { Button, Callout } from "@meno/ui";

/** A full license key, shown the one time it exists. */
export function LicenseKeyNotice({ licenseKey, emailed }: { licenseKey: string; emailed?: boolean }) {
  const [copied, setCopied] = useState(false);
  return (
    <Callout tone="warning" title="Copy this key now: it is not shown again">
      <p className="break-all font-mono text-[15px] text-ink" data-testid="license-key">
        {licenseKey}
      </p>
      <p className="mt-1 text-[12.5px]">{emailed ? "It was also emailed to the buyer." : "It was not emailed: give it to the buyer yourself."}</p>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="mt-2"
        onClick={() => {
          void navigator.clipboard.writeText(licenseKey).then(() => setCopied(true));
        }}
      >
        {copied ? "Copied" : "Copy key"}
      </Button>
    </Callout>
  );
}
