"use client";

import { useState } from "react";
import { Callout, Card, DatePicker, EmptyState, Field, PageHeader, Pagination, Segmented, Select, Skeleton, formatInstantInZone, instantFromZone } from "@marunthagam/ui";
import { loginHistoryPeriod } from "@marunthagam/validation";
import { SessionsCard } from "@/features/devices/components/SessionsCard";
import { useAuditEvents, useAuditOptions } from "@/features/reports/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";

const ZONE = "Asia/Kolkata";
const ALL = "all";

/** The instant just after a day ends in the business's zone (the API's "to" is exclusive). */
function dayAfter(date: string): string {
  const next = new Date(`${date}T00:00:00Z`);
  next.setUTCDate(next.getUTCDate() + 1);
  return instantFromZone(next.toISOString().slice(0, 10), "00:00", ZONE);
}

/** /admin/login-history (ADM-05): who signed in, from where and when, and your own active sessions. */
export function LoginHistoryScreen() {
  const permissions = usePermissions();
  const canSeeAll = permissions.has("audit.log.view");
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Login history" description="Sign-ins to your business, and the places you are signed in now." />
      <SessionsCard />
      {canSeeAll ? <History /> : !permissions.isPending && <Callout tone="info">You can see your own sessions. The business&rsquo;s sign-in history needs the audit permission.</Callout>}
    </div>
  );
}

function History() {
  const options = useAuditOptions();
  const [userId, setUserId] = useState(ALL);
  const [action, setAction] = useState("SIGN_IN");
  const [period, setPeriod] = useState({ from: "", to: "" });
  const [page, setPage] = useState(0);
  const checked = loginHistoryPeriod.safeParse(period);
  const events = useAuditEvents(
    {
      action: action as "SIGN_IN" | "SIGN_OUT_ALL",
      userId: userId === ALL ? undefined : userId,
      from: checked.success && period.from ? instantFromZone(period.from, "00:00", ZONE) : undefined,
      to: checked.success && period.to ? dayAfter(period.to) : undefined,
    },
    page,
  );
  const items = events.data?.items ?? [];
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };

  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="login-history">
      <h2 className="text-[14px] font-medium text-ink">History</h2>
      <Segmented
        aria-label="Kind of event"
        value={action}
        onValueChange={reset(setAction)}
        options={[
          { value: "SIGN_IN", label: "Sign-ins" },
          { value: "SIGN_OUT_ALL", label: "Signed out everywhere" },
        ]}
      />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Person">
          <Select aria-label="Person" value={userId} onValueChange={reset(setUserId)} options={[{ value: ALL, label: "Everyone" }, ...(options.data?.people ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))]} />
        </Field>
        <Field label="From">
          <DatePicker value={period.from} max={period.to || undefined} onChange={(v) => reset(setPeriod)({ ...period, from: v })} placeholder="Any day" />
        </Field>
        <Field label="To" error={checked.success ? undefined : checked.error.issues[0]?.message}>
          <DatePicker value={period.to} min={period.from || undefined} onChange={(v) => reset(setPeriod)({ ...period, to: v })} placeholder="Today" />
        </Field>
      </div>
      {events.isPending ? (
        <Skeleton className="h-32" aria-busy="true" />
      ) : events.isError ? (
        <Callout tone="critical">{problemMessage(events.error, "Couldn't load the history.")}</Callout>
      ) : items.length === 0 ? (
        <EmptyState title="Nothing in this period." />
      ) : (
        <>
          <ul className="flex flex-col divide-y divide-line">
            {items.map((e) => (
              <li key={e.id} className="flex flex-col gap-1 py-2 sm:flex-row sm:justify-between sm:gap-3" data-testid="login-row">
                <span className="text-[13.5px] text-ink">{e.userName || e.summary}</span>
                <span className="text-[12.5px] text-ink-3">
                  {formatInstantInZone(e.at, ZONE)}
                  {e.ip ? ` · ${e.ip}` : ""}
                </span>
              </li>
            ))}
          </ul>
          <Pagination page={page} size={events.data?.size ?? 50} totalItems={events.data?.totalItems ?? 0} totalPages={events.data?.totalPages ?? 0} onPageChange={setPage} busy={events.isFetching} noun="events" />
        </>
      )}
    </Card>
  );
}
