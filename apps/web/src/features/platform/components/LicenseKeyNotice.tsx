"use client";

import { useCallback, useState } from "react";
import { Button, Callout } from "@marunthagam/ui";
import { PrintOnly } from "./PrintOnly";

/** A full license key, shown the one time it exists. */
export function LicenseKeyNotice({ licenseKey, emailed }: { licenseKey: string; emailed?: boolean }) {
  const [copied, setCopied] = useState(false);
  const [printing, setPrinting] = useState(false);
  const printed = useCallback(() => setPrinting(false), []);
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
      <Button type="button" variant="outline" size="sm" className="ml-2 mt-2" onClick={() => setPrinting(true)}>
        Print / save as PDF
      </Button>
      {printing && (
        <PrintOnly onDone={printed}>
          <h1>Marunthagam license key</h1>
          <p className="font-mono">{licenseKey}</p>
          <p>Enter it in Marunthagam under License. Keep this safe: it is not shown again.</p>
        </PrintOnly>
      )}
    </Callout>
  );
}
