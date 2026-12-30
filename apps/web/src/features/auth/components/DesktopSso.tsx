"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Field, Input } from "@marunthagam/ui";
import { ssoKeyFrom } from "../utils";

/** The desktop app has no address bar: the business's sign-on link (PLT-33) is pasted here once, then remembered on this computer. */
export function DesktopSso({ again }: { again: boolean }) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState("");
  const [error, setError] = useState<string>();
  if (!open) return <Button type="button" variant="ghost" onClick={() => setOpen(true)} data-testid="desktop-sso">{again ? "Use another sign-in link" : "Use single sign-on"}</Button>;
  const go = () => {
    const key = ssoKeyFrom(text);
    if (!key) return setError("Paste the sign-in link your business owner gave you.");
    localStorage.setItem(SSO_KEY, key);
    router.replace(`/login/?sso=${key}`);
    setOpen(false);
  };
  return (
    <div className="flex flex-col gap-2">
      <Field label="Your business's sign-in link" error={error}>
        <Input autoComplete="off" value={text} onChange={(e) => setText(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); go(); } }} data-testid="desktop-sso-link" />
      </Field>
      <Button type="button" variant="outline" onClick={go} data-testid="desktop-sso-go">Continue</Button>
    </div>
  );
}

const SSO_KEY = "meno.ssoKey";
export const rememberedSsoKey = (): string => (typeof window === "undefined" ? "" : (localStorage.getItem(SSO_KEY) ?? ""));
