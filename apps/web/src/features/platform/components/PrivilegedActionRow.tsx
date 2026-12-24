"use client";

import type { PrivilegedAction } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useUpdatePrivilegedAction } from "../privilegedQueries";

/** One gated action: does it need an elevation, and (if destructive) a second person. */
export function PrivilegedActionRow({ action: a, canManage }: { action: PrivilegedAction; canManage: boolean }) {
  const update = useUpdatePrivilegedAction();
  const code = a.code ?? "";
  const set = (patch: { elevationRequired?: boolean; twoPerson?: boolean }) =>
    update.mutate({ code, version: a.version ?? 0, elevationRequired: patch.elevationRequired ?? !!a.elevationRequired, twoPerson: patch.twoPerson ?? !!a.twoPerson });
  return (
    <div className="flex flex-col gap-2 px-4 py-3" data-testid={`pact-${code}`}>
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{a.label}</span>
            {a.destructive && <Badge tint="red">Destructive</Badge>}
            <Badge tint={a.elevationRequired ? "green" : "slate"}>{a.elevationRequired ? "Needs elevation" : "No elevation"}</Badge>
            {a.destructive && <Badge tint={a.twoPerson ? "green" : "slate"}>{a.twoPerson ? "Needs a second person" : "One person"}</Badge>}
          </p>
          <p className="mt-0.5 text-[12px] text-ink-3">Right checked: {a.permissionCode}</p>
        </div>
        {canManage && (
          <div className="flex gap-1">
            <Button variant="outline" size="sm" disabled={update.isPending} onClick={() => set({ elevationRequired: !a.elevationRequired })} data-testid={`pact-elevation-${code}`}>
              {a.elevationRequired ? "Don't need elevation" : "Need elevation"}
            </Button>
            {a.destructive && (
              <Button variant="outline" size="sm" disabled={update.isPending} onClick={() => set({ twoPerson: !a.twoPerson })} data-testid={`pact-two-${code}`}>
                {a.twoPerson ? "One person is enough" : "Need a second person"}
              </Button>
            )}
          </div>
        )}
      </div>
      {update.error && <Callout tone="critical">{problemMessage(update.error, "Couldn't change the action.")}</Callout>}
    </div>
  );
}
