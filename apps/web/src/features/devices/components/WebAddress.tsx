"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Button, Field, Input } from "@marunthagam/ui";
import { appBridge } from "@/lib/publicAddress";

/** The web app's public address on this computer (desktop app only): a bill's QR and the links sent to customers use it. */
export function WebAddress() {
  const bridge = appBridge();
  const [kept, setKept] = useState(() => bridge?.addresses?.().web ?? "");
  const [value, setValue] = useState(kept);
  const [error, setError] = useState<string>();
  if (!bridge?.setWebAddress) return null;
  const save = async () => {
    const result = await bridge.setWebAddress?.(value.trim());
    if (!result) return setError("Enter a full address, for example https://shop.example.in.");
    setError(undefined);
    setKept(result.web ?? "");
    setValue(result.web ?? "");
    toast.success("Saved on this computer.");
  };
  return (
    <section className="flex flex-col gap-3" data-testid="web-address">
      <Field label="Web address of Marunthagam" error={error} hint={kept ? "Used in the QR on bills and in links sent to customers." : "Not set: bills print without their QR, and links for customers can't be made on this computer."}>
        <Input inputMode="url" autoComplete="off" placeholder="https://" value={value} onChange={(e) => setValue(e.target.value)} data-testid="web-address-input" />
      </Field>
      <div><Button variant="outline" onClick={() => void save()} data-testid="web-address-save">Save web address</Button></div>
    </section>
  );
}
