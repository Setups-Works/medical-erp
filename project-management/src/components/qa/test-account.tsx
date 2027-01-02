"use client";

import { Copy } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Button, Skeleton } from "@/components/ui";
import { api, refresh, useMe } from "@/lib/client";
import { useQaAccounts } from "./shared";

const copy = (text: string, what: string) => navigator.clipboard.writeText(text).then(() => toast.success(`Copied the ${what}.`), () => toast.error("Couldn’t copy. Select the text instead."));

/** The one sign-in everybody tests with. `compact` is the version on a page's or flow's own screen. */
export function TestAccount({ compact }: { compact?: boolean }) {
  const { data, error } = useQaAccounts();
  const { data: me } = useMe();
  const [busy, setBusy] = useState(false);
  const [sure, setSure] = useState(false);
  const ready = !!data?.A && !!data.B;

  async function make(again: boolean) {
    setBusy(true);
    try {
      const { failed } = await api<{ failed: string[] }>("/api/qa/account", { method: "POST", json: { again } });
      if (failed.length) toast.warning(`Ready, but some sample records were refused: ${failed.join(", ")}`);
      else toast.success("The test business is ready.");
      setSure(false);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Couldn’t make it. Try again.");
    } finally {
      await refresh("/api/qa/account");
      setBusy(false);
    }
  }

  return (
    <section className="card p-4">
      <h2 className="text-[14.5px] font-semibold">Test business</h2>
      {error && <p className="mt-2 text-[13px] text-critical">{(error as Error).message}</p>}
      {!data && !error && <Skeleton className="mt-2 h-16" />}
      {data && !ready && (
        <>
          <p className="mt-1 text-[13px] text-ink-2">One made-up business on staging that everyone tests in. Takes about half a minute.</p>
          <Button variant="primary" className="mt-3" disabled={busy} onClick={() => void make(false)}>
            {busy ? "Making it…" : "Make the test business"}
          </Button>
        </>
      )}
      {ready && (
        <div className={compact ? "mt-2 grid gap-3 sm:grid-cols-2" : "mt-2 space-y-3"}>
          {(["A", "B"] as const).map((slot) => {
            const a = data[slot]!;
            return (
              <div key={slot} className="min-w-0 text-[13px]">
                <p className="text-ink-3">{slot === "A" ? "Business A: test here" : "Business B: must not see A"}</p>
                {([["email", a.email], ["password", a.password]] as const).map(([what, v]) => (
                  <p key={what} className="flex items-center gap-1">
                    <span className="min-w-0 flex-1 truncate font-mono text-[12px]" title={v}>{v}</span>
                    <Button variant="ghost" size="icon" aria-label={`Copy the ${what} of business ${slot}`} onClick={() => void copy(v, what)}>
                      <Copy className="size-3.5" />
                    </Button>
                  </p>
                ))}
              </div>
            );
          })}
          {!compact && me?.role === "admin" && (
            <div className="border-t border-line pt-3">
              {sure && <p className="mb-2 text-[13px] text-ink-2">Everyone moves to a new, empty business. Records made in the old one are no longer used.</p>}
              <div className="flex gap-2">
                <Button disabled={busy} onClick={() => (sure ? void make(true) : setSure(true))}>
                  {busy ? "Making it…" : sure ? "Yes, start again" : "Start with a new business"}
                </Button>
                {sure && !busy && <Button variant="ghost" onClick={() => setSure(false)}>Cancel</Button>}
              </div>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
