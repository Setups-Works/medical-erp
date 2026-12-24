"use client";

import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { Button, Icon, formatInstantInZone } from "@marunthagam/ui";
import { sessionStore } from "@/lib/session";
import { supportSessionStore, useSupportSession } from "@/stores/supportSession";

const ZONE = "Asia/Kolkata";

/** Shown on every page of a support session (PLT-15): whose account this is, that it only reads, and a way out. */
export function SupportBanner() {
  const support = useSupportSession();
  const router = useRouter();
  const qc = useQueryClient();
  if (!support) return null;
  const end = () => {
    supportSessionStore.set(null);
    sessionStore.set(null);
    qc.clear();
    router.push("/platform/");
  };
  return (
    <div role="status" className="flex flex-wrap items-center gap-2 border-b border-line bg-hover px-4 py-2 text-[13px] text-ink-2" data-testid="support-banner">
      <Icon name="shield" className="text-ink-3" />
      <span className="min-w-0 flex-1">{`Support session on ${support.business}: read only, ends ${formatInstantInZone(support.expiresAt, ZONE)}. Everything you open is recorded for the owner.`}</span>
      <Button variant="outline" size="sm" onClick={end} data-testid="end-support-session">
        End session
      </Button>
    </div>
  );
}
