"use client";

import { Badge, Button, Callout, Card, Skeleton, deviceName, formatInstantInZone } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEndOtherSessions, useEndSession, useSignInSessions } from "../sessionQueries";

const ZONE = "Asia/Kolkata";

/** Where you are signed in (PLT-11): sign a lost or shared computer out. */
export function SessionsCard() {
  const sessions = useSignInSessions();
  const end = useEndSession();
  const endOthers = useEndOtherSessions();
  const others = (sessions.data?.items ?? []).filter((s) => !s.current).map((s) => s.id ?? "");
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="sessions">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Where you are signed in</h2>
        {others.length > 0 && (
          <Button variant="outline" size="sm" loading={endOthers.isPending} onClick={() => endOthers.mutate(others)}>
            Sign out all other sessions
          </Button>
        )}
      </div>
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
                  <span className="truncate" title={s.device}>{deviceName(s.device)}</span>
                  {s.current && <Badge tint="green">This session</Badge>}
                </p>
                <p className="text-[12.5px] text-ink-3">
                  Signed in {formatInstantInZone(s.signedInAt, ZONE)} · last used {formatInstantInZone(s.lastUsedAt, ZONE)}
                  {s.ip ? ` · ${s.ip}` : ""}
                </p>
              </div>
              {!s.current && (
                <Button variant="ghost" size="sm" loading={end.isPending && end.variables === s.id} onClick={() => end.mutate(s.id ?? "")} aria-label={`Sign out ${deviceName(s.device)}`}>
                  Sign out
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {endOthers.isError && <Callout tone="critical">{problemMessage(endOthers.error, "Couldn't sign the other sessions out.")}</Callout>}
      {end.isError && <Callout tone="critical">{problemMessage(end.error, "Couldn't sign that session out.")}</Callout>}
    </Card>
  );
}
