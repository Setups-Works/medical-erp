"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Callout, Card, DatePicker, Field, ReportPage, Skeleton, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { StatementActions } from "./StatementActions";

const ACTIVITIES = ["Operating", "Investing", "Financing"];

/** /finance/cash-flow (ACX-12): cash and bank movement by activity, direct method. */
export function CashFlowStatementScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("reporting.cashflow.view");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const bad = Boolean(from && to && from > to);
  const query = { from: from || undefined, to: to || undefined };
  const report = useQuery({ queryKey: keys.analyticsReport("cash-flow", query), queryFn: () => api.get("/api/v1/reports/cash-flow", { query }), enabled: allowed && !bad });
  const header = { eyebrow: "Finance", title: "Cash flow", description: "Where cash and bank money came from and went, by activity (direct method)." };
  if (!permissions.isPending && !allowed) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the cash-flow statement. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = report.data;
  const rows = d?.rows ?? [];
  return (
    <ReportPage
      {...header}
      actions={<StatementActions name="cash-flow.csv" rows={d && [["Activity", "Head", "In", "Out", "Net"], ...rows, ...(d.totals ?? []).map((t) => [t.label ?? "", "", "", "", t.value ?? ""])]} />}
      filters={
        <div className="flex flex-wrap items-end gap-3">
          <Field label="From" error={bad ? "The start date is after the end date." : undefined} optional>
            <DatePicker value={from || d?.from || ""} onChange={setFrom} />
          </Field>
          <Field label="To" optional>
            <DatePicker value={to || d?.to || ""} onChange={setTo} />
          </Field>
        </div>
      }
    >
      {report.isError ? (
        <Callout tone="critical">{problemMessage(report.error, "Couldn’t build the statement.")}</Callout>
      ) : !d ? (
        <Skeleton className="h-64 w-full" />
      ) : (
        <div className="flex flex-col gap-3" data-testid="cash-flow-statement">
          {ACTIVITIES.map((activity) => (
            <Card key={activity} className="flex flex-col gap-1 p-4">
              <h3 className="text-[13px] font-medium text-ink-2">{activity} activities</h3>
              {rows.filter((r) => r[0] === activity).map((r) => (
                <div key={r[1]} className="flex justify-between gap-3 text-[13.5px] text-ink">
                  <span>{r[1]}</span>
                  <span className="tabular-nums">{formatMoney(r[4] ?? "0")}</span>
                </div>
              ))}
              {!rows.some((r) => r[0] === activity) && <p className="text-[12.5px] text-ink-3">Nothing in this period.</p>}
            </Card>
          ))}
          <Card className="flex flex-col gap-1 p-4">
            {(d.totals ?? []).map((t) => (
              <div key={t.label} className="flex justify-between gap-3 text-[13.5px] font-medium text-ink">
                <span>{t.label}</span>
                <span className="tabular-nums">{formatMoney(t.value ?? "0")}</span>
              </div>
            ))}
          </Card>
          {d.note && <p className="text-[12.5px] text-ink-3">{d.note}</p>}
        </div>
      )}
    </ReportPage>
  );
}
