"use client";

import { useState } from "react";
import { Callout, Card, DataTable, Field, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { RegisterPage } from "./RegisterPage";
import { useCashForecast } from "./queries";

const WEEKS = ["4", "8", "13", "26"].map((v) => ({ value: v, label: `${v} weeks` }));

/** /finance/cash-forecast (ACX-18). */
export function CashForecastScreen() {
  return (
    <RegisterPage title="Cash-flow forecast" description="Expected receipts and payments by week.">
      {() => <Body />}
    </RegisterPage>
  );
}

function Body() {
  const [weeks, setWeeks] = useState("8");
  const q = useCashForecast(weeks);
  return (
    <>
      <div className="max-w-48">
        <Field label="Look ahead">
          <Select value={weeks} onValueChange={setWeeks} options={WEEKS} />
        </Field>
      </div>
      {q.isError && <Callout tone="critical">{problemMessage(q.error, "Couldn’t build the forecast.")}</Callout>}
      <Card className="p-0">
        <DataTable label="Forecast" rows={q.data?.weeks ?? []} loading={q.isPending} emptyTitle="Nothing expected" getKey={(r) => r.from ?? ""}
          columns={[
            { key: "week", header: "Week from", cell: (r) => formatDate(r.from ?? "") },
            { key: "receipts", header: "Receipts", cell: (r) => formatMoney(r.receipts), numeric: true },
            { key: "in", header: "PDCs in", cell: (r) => formatMoney(r.chequesIn), numeric: true },
            { key: "payments", header: "Payments", cell: (r) => formatMoney(r.payments), numeric: true },
            { key: "out", header: "PDCs out", cell: (r) => formatMoney(r.chequesOut), numeric: true },
            { key: "expenses", header: "Expenses", cell: (r) => formatMoney(r.expenses), numeric: true },
            { key: "net", header: "Net", cell: (r) => formatMoney(r.net), numeric: true },
            { key: "running", header: "Running total", cell: (r) => formatMoney(r.running), numeric: true },
          ]} />
      </Card>
      <ul className="list-disc pl-5 text-[12.5px] text-ink-3">{(q.data?.notes ?? []).map((n) => <li key={n}>{n}</li>)}</ul>
    </>
  );
}
