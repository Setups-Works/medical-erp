"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Button, Callout, Card, Checkbox, Field, Select } from "@marunthagam/ui";
import { routeForm } from "@marunthagam/validation";
import { RegisterForm } from "@/features/financeRegisters/RegisterForm";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { PlanningPage } from "./PlanningPage";
import { useRefresh, useRoutePlans } from "./queries";

const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

/** /wholesale/routes (WHS-11). */
export function RoutesScreen() {
  return (
    <PlanningPage title="Route management" description="Delivery and visit routes: the days and the retailers." view="sales.challan.view" manage="sales.challan.manage">
      {(canManage) => <Body canManage={canManage} />}
    </PlanningPage>
  );
}

function Body({ canManage }: { canManage: boolean }) {
  const routes = useRoutePlans();
  const customers = useQuery({ queryKey: keys.wholesalePlanning("customers"), queryFn: () => api.get("/api/v1/customers", { query: { size: 100 } }), enabled: canManage });
  const refresh = useRefresh();
  const [failure, setFailure] = useState("");
  const run = (write: Promise<unknown>) => {
    setFailure("");
    refresh(write).catch((e) => setFailure(problemMessage(e, "Couldn’t save it.")));
  };
  return (
    <>
      {canManage && (
        <RegisterForm title="Add a route" submit="Add route" schema={routeForm} fields={[{ key: "name", label: "Route name" }]}
          onSubmit={(v) => refresh(api.post("/api/v1/document-masters/{kind}", { params: { kind: "routes" }, body: { name: v.name } as never }))} />
      )}
      {failure && <Callout tone="critical">{failure}</Callout>}
      {routes.data?.length === 0 && <Callout>No routes yet.</Callout>}
      {(routes.data ?? []).map((r) => (
        <Card key={r.id} className="flex flex-col gap-3 p-4" data-testid="route-card">
          <h2 className="text-[14px] font-medium text-ink">{r.name}</h2>
          <fieldset className="flex flex-wrap gap-3" disabled={!canManage}>
            <legend className="sr-only">Visit days</legend>
            {DAYS.map((day, i) => (
              <label key={day} className="flex items-center gap-1.5 text-[13px] text-ink">
                <Checkbox checked={(r.days ?? []).includes(i + 1)}
                  onChange={(e) => run(api.put("/api/v1/wholesale-planning/routes/{id}/days", { params: { id: r.id ?? "" }, body: { days: e.target.checked ? [...(r.days ?? []), i + 1] : (r.days ?? []).filter((d) => d !== i + 1) } }))} />
                {day}
              </label>
            ))}
          </fieldset>
          <ul className="divide-y divide-line">
            {(r.retailers ?? []).map((c) => (
              <li key={c.id} className="flex items-center justify-between gap-2 py-1 text-[13px] text-ink">
                <span>{c.name}</span>
                {canManage && <Button size="sm" variant="ghost" onClick={() => run(api.delete("/api/v1/wholesale-planning/routes/{id}/retailers/{customerId}", { params: { id: r.id ?? "", customerId: c.id ?? "" } }))}>Remove</Button>}
              </li>
            ))}
          </ul>
          {canManage && (
            <div className="max-w-sm">
              <Field label="Add a retailer">
                <Select value="" placeholder="Choose" options={(customers.data?.items ?? []).map((c) => ({ value: c.id ?? "", label: c.name ?? "" }))}
                  onValueChange={(customerId) => run(api.put("/api/v1/wholesale-planning/routes/{id}/retailers/{customerId}", { params: { id: r.id ?? "", customerId } }))} />
              </Field>
            </div>
          )}
        </Card>
      ))}
    </>
  );
}
