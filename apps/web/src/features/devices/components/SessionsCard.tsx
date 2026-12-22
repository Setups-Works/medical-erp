"use client";

import { Badge, Button, Callout, Card, Skeleton, formatInstantInZone } from "@meno/ui";
import { problemMessage } from "@/lib/problem";
import { useEndSession, useSignInSessions } from "../sessionQueries";

const ZONE = "Asia/Kolkata";

/** Where you are signed in (PLT-11): sign a lost or shared computer out. */
export function SessionsCard() {
  const sessions = useSignInSessions();
  const end = useEndSession();
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="sessions">
      <h2 className="text-[14px] font-medium text-ink">Where you are signed in</h2>
      {sessions.isPending ? (
        <Skeleton className="h-20" aria-busy="true" />
      ) : sessions.isError ? (
        <Callout tone="critical">{problemMessage(sessions.error, "Couldn't load your sessions.")}</Callout>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {(sessions.data?.items ?? []).map((s) => (
            <li key={s.id} className="flex flex-col gap-1 py-2 sm:flex-row sm:items-center sm:gap-3" data-testid="session-row">
              <div className="min-w-0 flex-1">
                <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
                  <span className="truncate">{s.device || "Unknown browser"}</span>
                  {s.current && <Badge tint="green">This session</Badge>}
                </p>
                <p className="text-[12.5px] text-ink-3">
                  Signed in {formatInstantInZone(s.signedInAt, ZONE)} · last used {formatInstantInZone(s.lastUsedAt, ZONE)}
                  {s.ip ? ` · ${s.ip}` : ""}
                </p>
              </div>
              {!s.current && (
                <Button variant="ghost" size="sm" loading={end.isPending && end.variables === s.id} onClick={() => end.mutate(s.id ?? "")} aria-label={`Sign out ${s.device || "session"}`}>
                  Sign out
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {end.isError && <Callout tone="critical">{problemMessage(end.error, "Couldn't sign that session out.")}</Callout>}
    </Card>
  );
}
