"use client";

import { useState } from "react";
import { Button, Callout, Card, Field, Input } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useActivateLicense } from "../queries";

/** LIC-10: a new key replaces the license now. */
export function RenewForm() {
  const activate = useActivateLicense();
  const [key, setKey] = useState("");
  return (
    <Card className="p-4">
      <form
        className="flex flex-col gap-3"
        data-testid="renew-form"
        onSubmit={(e) => {
          e.preventDefault();
          if (key.trim()) activate.mutate(key.trim(), { onSuccess: () => setKey("") });
        }}
      >
        <h2 className="text-[14px] font-medium text-ink">Renew or upgrade</h2>
        <p className="text-[12.5px] text-ink-3">A renewal of the same plan starts the day after your license ends. A different plan starts on the date set on its key.</p>
        {activate.isError && <Callout tone="critical">{problemMessage(activate.error, "Couldn't use that key.")}</Callout>}
        {activate.isSuccess && <Callout tone="info">Your license is updated.</Callout>}
        <Field label="New license key">
          <Input autoComplete="off" value={key} onChange={(e) => setKey(e.target.value)} />
        </Field>
        <div>
          <Button type="submit" size="sm" loading={activate.isPending} disabled={!key.trim()}>
            Use this key
          </Button>
        </div>
      </form>
    </Card>
  );
}
