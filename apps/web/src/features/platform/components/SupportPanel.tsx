"use client";

import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { keys } from "@/lib/query/keys";
import { problemMessage } from "@/lib/problem";
import { sessionStore } from "@/lib/session";
import { supportSessionStore } from "@/stores/supportSession";
import { useOpenSupportSession, useSupportAccess } from "../businessQueries";
import { usePlatformStaff } from "../session";

const ZONE = "Asia/Kolkata";

/**
 * Support with consent (PLT-15): staff can look at a business only while its owner has allowed Marunthagam support (Set-up help).
 * The session is read-only, short, and every call is recorded where the owner can read it. Nothing here changes data.
 */
export function SupportPanel({ tenantId, businessName }: { tenantId: string; businessName: string }) {
  const staff = usePlatformStaff();
  const canStart = staff?.permissions?.includes("platform.support.start") ?? false;
  const access = useSupportAccess(tenantId, true);
  const open = useOpenSupportSession(tenantId);
  const qc = useQueryClient();
  const router = useRouter();

  const start = () =>
    open.mutate(undefined, {
      onSuccess: (s) => {
        // The staff member now sees the business's screens with a token that can only read; the banner says so.
        const tokens = { accessToken: s.accessToken, expiresIn: s.expiresIn, tokenType: "Bearer", user: { id: undefined, tenantId, fullName: `${s.staffName} (support)`, email: "", roles: [] } };
        qc.clear();
        sessionStore.set(tokens);
        qc.setQueryData(keys.session, tokens);
        supportSessionStore.set({ business: s.businessName ?? businessName, staffName: s.staffName ?? "", expiresAt: s.expiresAt ?? "", scope: s.scope ?? "VIEW" });
        router.push("/dashboard/");
      },
    });

  return (
    <div className="flex flex-col gap-3" data-testid="support-panel">
      {access.isError ? (
        <Callout tone="critical">{problemMessage(access.error, "Couldn't check support access.")}</Callout>
      ) : access.isPending ? (
        <Skeleton className="h-10" />
      ) : access.data?.granted ? (
        <>
          <p className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2">
            <Badge tint="green">Allowed by the owner</Badge>
            <span>{`until ${formatInstantInZone(access.data.expiresAt, ZONE)}`}</span>
          </p>
          {access.data.note && <p className="text-[12.5px] text-ink-3">{access.data.note}</p>}
          {canStart ? (
            <Button variant="outline" onClick={start} disabled={open.isPending} data-testid="open-support-session">
              Open a read-only support session
            </Button>
          ) : (
            <p className="text-[12.5px] text-ink-3">You don&rsquo;t have permission to open a support session.</p>
          )}
        </>
      ) : (
        <p className="text-[13px] text-ink-3" data-testid="support-not-granted">
          {businessName} hasn&rsquo;t allowed Marunthagam support to look at its account. Its owner can do that in Set-up help; it ends by itself.
        </p>
      )}
      {open.isError && <Callout tone="critical">{problemMessage(open.error, "Couldn't open the support session.")}</Callout>}
    </div>
  );
}
