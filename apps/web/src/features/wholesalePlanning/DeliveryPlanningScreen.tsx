"use client";

import { useState } from "react";
import { Button, Callout, Card, Checkbox, formatDate } from "@marunthagam/ui";
import { deliveryTripForm } from "@marunthagam/validation";
import { RegisterForm } from "@/features/financeRegisters/RegisterForm";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { PlanningPage } from "./PlanningPage";
import { useDeliveryPlan, useRefresh, useRoutePlans } from "./queries";

/** /wholesale/delivery-planning (WHS-12). */
export function DeliveryPlanningScreen() {
  return (
    <PlanningPage title="Delivery planning" description="Put packed challans on a route and vehicle, with a pick list for the trip." view="sales.challan.view" manage="sales.challan.manage">
      {(canManage) => <Body canManage={canManage} />}
    </PlanningPage>
  );
}

function Body({ canManage }: { canManage: boolean }) {
  const plan = useDeliveryPlan();
  const routes = useRoutePlans();
  const refresh = useRefresh();
  const [chosen, setChosen] = useState<string[]>([]);
  const [failure, setFailure] = useState("");
  return (
    <>
      {canManage && (
        <>
          <Card className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">Challans waiting</h2>
            {(plan.data?.waiting ?? []).length === 0 && <p className="text-[12.5px] text-ink-3">No packed challans are waiting.</p>}
            {(plan.data?.waiting ?? []).map((c) => (
              <label key={c.id} className="flex items-center gap-2 text-[13px] text-ink">
                <Checkbox checked={chosen.includes(c.id ?? "")} onChange={(e) => setChosen(e.target.checked ? [...chosen, c.id ?? ""] : chosen.filter((id) => id !== c.id))} />
                {c.docNo} · {c.customerName}
              </label>
            ))}
          </Card>
          <RegisterForm title="Plan a trip" submit="Plan trip" schema={deliveryTripForm}
            fields={[{ key: "date", label: "Date", type: "date" }, { key: "routeId", label: "Route", options: (routes.data ?? []).map((r) => ({ value: r.id ?? "", label: r.name ?? "" })) }, { key: "vehicleNo", label: "Vehicle number" }, { key: "driver", label: "Driver" }]}
            onSubmit={async (v, id) => {
              await refresh(api.post("/api/v1/wholesale-planning/trips", { body: { id, date: v.date ?? "", routeId: v.routeId ?? "", vehicleNo: v.vehicleNo ?? "", driver: v.driver ?? "", challanIds: chosen } }));
              setChosen([]);
            }} />
        </>
      )}
      {failure && <Callout tone="critical">{failure}</Callout>}
      {(plan.data?.trips ?? []).map((t) => (
        <Card key={t.id} className="flex flex-col gap-2 p-4">
          <h2 className="text-[14px] font-medium text-ink">{formatDate(t.date ?? "")} · {t.routeName} · {t.vehicleNo} · {t.driver}{t.status === "CANCELLED" ? " · cancelled" : ""}</h2>
          {(t.challans ?? []).map((c) => <p key={c.id} className="text-[13px] text-ink-2">{c.docNo} · {c.customerName}</p>)}
          {(t.pickList ?? []).length > 0 && <h3 className="text-[13px] font-medium text-ink">Pick list</h3>}
          {(t.pickList ?? []).map((p) => (
            <p key={p.itemName} className="flex justify-between gap-2 text-[13px] text-ink"><span>{p.itemName}{p.rack && <span className="text-ink-3">{` · Rack ${p.rack}`}</span>}</span><span className="tabular-nums">{p.qty}</span></p>
          ))}
          {canManage && t.status === "PLANNED" && (
            <div>
              <Button size="sm" variant="outline" onClick={() => { setFailure(""); refresh(api.post("/api/v1/wholesale-planning/trips/{id}/cancel", { params: { id: t.id ?? "" } })).catch((e) => setFailure(problemMessage(e, "Couldn’t cancel it."))); }}>Cancel trip</Button>
            </div>
          )}
        </Card>
      ))}
    </>
  );
}
