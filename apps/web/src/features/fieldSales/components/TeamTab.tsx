"use client";

import { useState } from "react";
import { Button, Callout, DataTable, DatePicker, Field, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useFieldTeam } from "../queries";
import { SalesmanLoginsSection } from "./SalesmanLoginsSection";
import { VisitsTab } from "./VisitsTab";

/** Every salesman on one day. Choosing one narrows the visits below. */
export function TeamTab({ canLink, today }: { canLink: boolean; today: string }) {
  const [date, setDate] = useState(today);
  const [salesman, setSalesman] = useState<{ id: string; name: string } | null>(null);
  const team = useFieldTeam(date);
  return (
    <div className="flex flex-col gap-6" data-testid="field-team">
      <div className="flex flex-col gap-3">
        <Field label="Day" className="max-w-[220px]">
          <DatePicker value={date} onChange={(v) => setDate(v || today)} max={today} />
        </Field>
        {team.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void team.refetch()}>
                Try again
              </Button>
            }
          >
            {problemMessage(team.error, "Couldn't load the team.")}
          </Callout>
        ) : (
          <DataTable
            label="Salesmen"
            rows={team.data?.salesmen ?? []}
            getKey={(r) => r.salesmanId ?? ""}
            loading={team.isPending}
            emptyTitle="No salesmen yet. Add them under Masters, Salesmen."
            columns={[
              {
                key: "name",
                header: "Salesman",
                cell: (r) => (
                  <Button size="sm" variant="ghost" aria-label={`Show the visits of ${r.salesmanName}`} onClick={() => setSalesman({ id: r.salesmanId ?? "", name: r.salesmanName ?? "" })}>
                    {r.salesmanName}
                  </Button>
                ),
              },
              { key: "planned", header: "On the route", numeric: true, cell: (r) => r.planned },
              { key: "visited", header: "Visited", numeric: true, cell: (r) => r.visited },
              { key: "orders", header: "Orders", numeric: true, cell: (r) => r.orders },
              { key: "value", header: "Before GST", numeric: true, cell: (r) => formatMoney(r.value ?? "0") },
            ]}
          />
        )}
      </div>
      <section className="flex flex-col gap-3" aria-label="Visits of the day">
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-[15px] font-medium text-ink">{salesman ? `Visits by ${salesman.name}` : "Visits of the day"}</h2>
          {salesman && (
            <Button size="sm" variant="ghost" onClick={() => setSalesman(null)}>
              Show everyone
            </Button>
          )}
        </div>
        <VisitsTab key={`${date}-${salesman?.id ?? ""}`} filter={{ team: true, salesmanId: salesman?.id, from: date, to: date }} />
      </section>
      {canLink && <SalesmanLoginsSection />}
    </div>
  );
}
