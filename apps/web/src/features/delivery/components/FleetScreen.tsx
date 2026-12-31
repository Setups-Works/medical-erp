"use client";

import { useState } from "react";
import type { FleetRider, FleetShift, FleetVehicle, FleetZone } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, PageHeader, Select, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { daysText, paperState } from "../fleet";
import { useFleet } from "../queries";
import { RiderForm, ShiftForm, VehicleForm, ZoneForm } from "./FleetForms";
import { RiderPerformancePanel } from "./RiderPerformancePanel";

type Kind = "riders" | "vehicles" | "shifts" | "zones";
const ADD: Record<Kind, string> = { riders: "New rider", vehicles: "New vehicle", shifts: "New shift", zones: "New delivery area" };

function Paper({ until, today, what }: { until?: string; today: string; what?: string }) {
  if (!until) return null;
  const state = paperState(until, today);
  return <span className="flex flex-wrap items-center gap-1.5 whitespace-nowrap"><span>{formatDate(until)}</span>{state && <Badge tint={state.tint}>{what ? `${what} ${state.label}` : state.label === "ended" ? "Ended" : "Ends soon"}</Badge>}</span>;
}
const Name = ({ row }: { row: { name?: string; active?: boolean } }) => <span className="flex items-center gap-2"><span className="font-medium text-ink">{row.name}</span>{!row.active && <Badge tint="slate">Off</Badge>}</span>;

/** /delivery/fleet (DLV-03): riders, vehicles, shifts, delivery areas and how the riders do. */
export function FleetScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("sales.fleet.view");
  const [picked, setPicked] = useState("");
  const [tab, setTab] = useState<string>("riders");
  const [open, setOpen] = useState<{ kind: Kind; id?: string } | null>(null);
  const first = useFleet("", allowed);
  const branches = first.data?.branches ?? [];
  const branchId = picked || (branches[0]?.id ?? "");
  const fleet = useFleet(branchId, allowed && branchId !== "");
  const d = fleet.data;
  const today = d?.today ?? "";
  const edit = (kind: Kind) => (d?.canManage ? (row: { id?: string }) => setOpen({ kind, id: row.id }) : undefined);
  const named = (rows: { id?: string; name?: string }[] | undefined, id?: string) => rows?.find((r) => r.id === id)?.name ?? "";

  const riders: TableColumn<FleetRider>[] = [
    { key: "name", header: "Name", className: "min-w-[130px]", cell: (r) => <Name row={r} /> },
    { key: "phone", header: "Mobile", cell: (r) => r.phone },
    { key: "shift", header: "Shift", className: "min-w-[120px]", cell: (r) => <span className="flex flex-wrap items-center gap-1.5"><span>{named(d?.shifts, r.shiftId)}</span>{r.onShift && r.active && <Badge tint="green">Working now</Badge>}</span> },
    { key: "vehicle", header: "Vehicle", cell: (r) => named(d?.vehicles, r.vehicleId) },
    { key: "licence", header: "Licence until", cell: (r) => <Paper until={r.licenceUntil} today={today} /> },
  ];
  const vehicles: TableColumn<FleetVehicle>[] = [
    { key: "name", header: "Name", className: "min-w-[130px]", cell: (v) => <Name row={v} /> },
    { key: "kind", header: "Kind", cell: (v) => d?.vehicleKinds?.find((k) => k.code === v.kind)?.label },
    { key: "reg", header: "Registration", cell: (v) => <span className="font-mono text-[12.5px]" translate="no">{v.registrationNo}</span> },
    { key: "insurance", header: "Insurance until", cell: (v) => <Paper until={v.insuranceUntil} today={today} /> },
    { key: "pollution", header: "Pollution certificate until", cell: (v) => <Paper until={v.pollutionUntil} today={today} /> },
  ];
  const shifts: TableColumn<FleetShift>[] = [
    { key: "name", header: "Name", className: "min-w-[130px]", cell: (s) => <Name row={s} /> },
    { key: "time", header: "Time", className: "whitespace-nowrap", cell: (s) => `${s.startsAt} to ${s.endsAt}` },
    { key: "days", header: "Days", cell: (s) => daysText(s.days ?? []) },
    { key: "riders", header: "Riders", numeric: true, cell: (s) => d?.riders?.filter((r) => r.shiftId === s.id && r.active).length ?? 0 },
  ];
  const zones: TableColumn<FleetZone>[] = [
    { key: "name", header: "Name", className: "min-w-[130px]", cell: (z) => <Name row={z} /> },
    { key: "charge", header: "Charge", numeric: true, cell: (z) => formatMoney(z.charge) },
    { key: "free", header: "Free from", numeric: true, cell: (z) => (z.freeFrom ? formatMoney(z.freeFrom) : "Never") },
    { key: "pins", header: "PIN codes", className: "min-w-[180px]", cell: (z) => <span className="line-clamp-2">{z.pincodes?.join(", ")}</span> },
  ];

  if (!permissions.isPending && !allowed) return <Callout tone="warning">You don&rsquo;t have permission to see the fleet.</Callout>;
  const isKind = tab in ADD;
  const row = <R extends { id?: string }>(rows?: R[]) => rows?.find((r) => r.id === open?.id);
  const close = () => setOpen(null);
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title="Fleet and riders"
        description="Who delivers, with what, when and where."
        className="mb-2"
        actions={d?.canManage && isKind && <Button onClick={() => setOpen({ kind: tab as Kind })}>{ADD[tab as Kind]}</Button>}
      />
      {(first.isError || fleet.isError) && <Callout tone="critical">{problemMessage(first.error ?? fleet.error, "Couldn’t load the fleet.")}</Callout>}
      {first.isPending && allowed && <Skeleton className="h-32" />}
      {first.data && branches.length === 0 && <Callout tone="info">Add a branch first.</Callout>}
      {branches.length > 1 && <Select className="max-w-64" aria-label="Branch" value={branchId} onValueChange={setPicked} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />}
      {branchId && !fleet.isError && (
        <Tabs value={tab} onValueChange={setTab}>
          <TabsList aria-label="Fleet">
            <TabsTrigger value="riders">Riders</TabsTrigger>
            <TabsTrigger value="vehicles">Vehicles</TabsTrigger>
            <TabsTrigger value="shifts">Shifts</TabsTrigger>
            <TabsTrigger value="zones">Delivery areas</TabsTrigger>
            <TabsTrigger value="performance">Performance</TabsTrigger>
          </TabsList>
          <TabsContent value="riders"><DataTable label="Riders" rows={d?.riders ?? []} getKey={(r) => r.id ?? ""} columns={riders} loading={fleet.isPending} onRowClick={edit("riders")} emptyTitle="No riders yet." /></TabsContent>
          <TabsContent value="vehicles"><DataTable label="Vehicles" rows={d?.vehicles ?? []} getKey={(r) => r.id ?? ""} columns={vehicles} loading={fleet.isPending} onRowClick={edit("vehicles")} emptyTitle="No vehicles yet." /></TabsContent>
          <TabsContent value="shifts"><DataTable label="Shifts" rows={d?.shifts ?? []} getKey={(r) => r.id ?? ""} columns={shifts} loading={fleet.isPending} onRowClick={edit("shifts")} emptyTitle="No shifts yet." /></TabsContent>
          <TabsContent value="zones"><DataTable label="Delivery areas" rows={d?.zones ?? []} getKey={(r) => r.id ?? ""} columns={zones} loading={fleet.isPending} onRowClick={edit("zones")} emptyTitle="No delivery areas yet." /></TabsContent>
          <TabsContent value="performance">{today && <RiderPerformancePanel key={branchId} branchId={branchId} today={today} />}</TabsContent>
        </Tabs>
      )}
      {d && open?.kind === "riders" && <RiderForm row={row(d.riders)} fleet={d} branchId={branchId} onClose={close} />}
      {d && open?.kind === "vehicles" && <VehicleForm row={row(d.vehicles)} fleet={d} branchId={branchId} onClose={close} />}
      {d && open?.kind === "shifts" && <ShiftForm row={row(d.shifts)} fleet={d} branchId={branchId} onClose={close} />}
      {d && open?.kind === "zones" && <ZoneForm row={row(d.zones)} fleet={d} branchId={branchId} onClose={close} />}
    </div>
  );
}
