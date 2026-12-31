"use client";

import { Controller, useForm, type Control, type FieldPath, type FieldValues } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { Fleet, FleetRider, FleetShift, FleetVehicle, FleetZone } from "@marunthagam/api-client";
import { Button, Checkbox, DatePicker, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { fleetRiderForm, fleetShiftForm, fleetVehicleForm, fleetZoneForm, pincodeList, type FleetRiderValues, type FleetShiftValues, type FleetVehicleValues, type FleetZoneValues } from "@marunthagam/validation";
import { DAYS } from "../fleet";
import { useSaveRider, useSaveShift, useSaveVehicle, useSaveZone, type Target } from "../queries";
import { FleetSheet } from "./FleetSheet";

const NONE = "NONE";
type Props<R> = { row?: R; fleet: Fleet; branchId: string; onClose: () => void };
const target = (branchId: string, row?: { id?: string; version?: number }): Target => ({ branchId, id: row?.id, version: row?.version });

function DateField<T extends FieldValues>({ control, name, label }: { control: Control<T>; name: FieldPath<T>; label: string }) {
  return (
    <Controller control={control} name={name} render={({ field }) => (
      <div className="flex items-end gap-2">
        <div className="min-w-0 flex-1"><Field label={label}><DatePicker value={field.value} onChange={field.onChange} /></Field></div>
        {field.value && <Button type="button" variant="ghost" aria-label={`Clear ${label}`} onClick={() => field.onChange("")}>Clear</Button>}
      </div>
    )} />
  );
}

export function RiderForm({ row, fleet, branchId, onClose }: Props<FleetRider>) {
  const save = useSaveRider();
  const form = useForm<FleetRiderValues>({ resolver: zodResolver(fleetRiderForm), defaultValues: { name: row?.name ?? "", phone: row?.phone ?? "", vehicleId: row?.vehicleId ?? "", shiftId: row?.shiftId ?? "", licenceUntil: row?.licenceUntil ?? "", active: row?.active ?? true } });
  const e = form.formState.errors;
  const choices = (rows: { id?: string; name?: string; active?: boolean }[] | undefined, chosen?: string) => [{ value: NONE, label: "None" }, ...(rows ?? []).filter((r) => r.active || r.id === chosen).map((r) => ({ value: r.id ?? "", label: r.name ?? "" }))];
  return (
    <FleetSheet title={row ? "Change rider" : "New rider"} form={form} isNew={!row} onClose={onClose} errorFields={{ SALES_FLEET_TAKEN: "phone", SALES_FLEET_VEHICLE: "vehicleId", SALES_FLEET_SHIFT: "shiftId" }}
      save={(v) => save.mutateAsync({ to: target(branchId, row), body: { ...v, vehicleId: v.vehicleId || undefined, shiftId: v.shiftId || undefined, licenceUntil: v.licenceUntil || undefined } })}>
      <Field label="Name" error={e.name?.message} required><Input autoFocus autoComplete="off" maxLength={100} {...form.register("name")} /></Field>
      <Field label="Mobile number" error={e.phone?.message} required><Input inputMode="numeric" autoComplete="off" maxLength={10} {...form.register("phone")} /></Field>
      <Controller control={form.control} name="shiftId" render={({ field }) => (
        <Field label="Shift" error={e.shiftId?.message}><Select value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={choices(fleet.shifts, row?.shiftId)} /></Field>
      )} />
      <Controller control={form.control} name="vehicleId" render={({ field }) => (
        <Field label="Vehicle" error={e.vehicleId?.message}><Select value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={choices(fleet.vehicles, row?.vehicleId)} /></Field>
      )} />
      <DateField control={form.control} name="licenceUntil" label="Driving licence valid until" />
    </FleetSheet>
  );
}

export function VehicleForm({ row, fleet, branchId, onClose }: Props<FleetVehicle>) {
  const save = useSaveVehicle();
  const form = useForm<FleetVehicleValues>({ resolver: zodResolver(fleetVehicleForm), defaultValues: { name: row?.name ?? "", kind: row?.kind ?? "", registrationNo: row?.registrationNo ?? "", insuranceUntil: row?.insuranceUntil ?? "", pollutionUntil: row?.pollutionUntil ?? "", active: row?.active ?? true } });
  const e = form.formState.errors;
  return (
    <FleetSheet title={row ? "Change vehicle" : "New vehicle"} form={form} isNew={!row} onClose={onClose} errorFields={{ SALES_FLEET_TAKEN: "name", SALES_FLEET_KIND: "kind" }}
      save={(v) => save.mutateAsync({ to: target(branchId, row), body: { ...v, registrationNo: v.registrationNo || undefined, insuranceUntil: v.insuranceUntil || undefined, pollutionUntil: v.pollutionUntil || undefined } })}>
      <Field label="Name" hint="What people call it, for example Red scooter." error={e.name?.message} required><Input autoFocus autoComplete="off" maxLength={60} {...form.register("name")} /></Field>
      <Controller control={form.control} name="kind" render={({ field }) => (
        <Field label="Kind" error={e.kind?.message} required><Select value={field.value} onValueChange={field.onChange} options={(fleet.vehicleKinds ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }))} /></Field>
      )} />
      <Field label="Registration number" error={e.registrationNo?.message}><Input autoComplete="off" autoCapitalize="characters" maxLength={20} {...form.register("registrationNo")} /></Field>
      <DateField control={form.control} name="insuranceUntil" label="Insurance valid until" />
      <DateField control={form.control} name="pollutionUntil" label="Pollution certificate valid until" />
    </FleetSheet>
  );
}

export function ShiftForm({ row, branchId, onClose }: Props<FleetShift>) {
  const save = useSaveShift();
  const form = useForm<FleetShiftValues>({ resolver: zodResolver(fleetShiftForm), defaultValues: { name: row?.name ?? "", startsAt: row?.startsAt ?? "", endsAt: row?.endsAt ?? "", days: row?.days ?? [], active: row?.active ?? true } });
  const e = form.formState.errors;
  return (
    <FleetSheet title={row ? "Change shift" : "New shift"} form={form} isNew={!row} onClose={onClose} errorFields={{ SALES_FLEET_TAKEN: "name", SALES_FLEET_SHIFT_TIMES: "endsAt" }} save={(body) => save.mutateAsync({ to: target(branchId, row), body })}>
      <Field label="Name" error={e.name?.message} required><Input autoFocus autoComplete="off" maxLength={60} {...form.register("name")} /></Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label="Starts" hint="24-hour time." error={e.startsAt?.message} required><Input inputMode="numeric" autoComplete="off" placeholder="09:00" maxLength={5} {...form.register("startsAt")} /></Field>
        <Field label="Ends" hint="24-hour time. May be after midnight." error={e.endsAt?.message} required><Input inputMode="numeric" autoComplete="off" placeholder="09:00" maxLength={5} {...form.register("endsAt")} /></Field>
      </div>
      <Controller control={form.control} name="days" render={({ field }) => (
        <fieldset aria-describedby={e.days ? "shift-days-error" : undefined}>
          <legend className="mb-2 text-[13px] font-medium text-ink">Days</legend>
          <div className="flex flex-wrap gap-x-4 gap-y-2">
            {DAYS.map((d) => (
              <label key={d.value} className="flex items-center gap-1.5 text-[13px] text-ink-2">
                <Checkbox checked={field.value.includes(d.value)} onChange={(x) => field.onChange(x.target.checked ? [...field.value, d.value] : field.value.filter((v) => v !== d.value))} />
                <span>{d.label}</span>
              </label>
            ))}
          </div>
          {e.days && <p id="shift-days-error" role="alert" className="mt-1.5 text-[12.5px] text-danger">{e.days.message}</p>}
        </fieldset>
      )} />
    </FleetSheet>
  );
}

export function ZoneForm({ row, branchId, onClose }: Props<FleetZone>) {
  const save = useSaveZone();
  const money = (v?: string) => (v ? v.replace(/(\.\d{2})\d+$/, "$1") : "");
  const form = useForm<FleetZoneValues>({ resolver: zodResolver(fleetZoneForm), defaultValues: { name: row?.name ?? "", pincodes: (row?.pincodes ?? []).join("\n"), charge: money(row?.charge), freeFrom: money(row?.freeFrom), active: row?.active ?? true } });
  const e = form.formState.errors;
  return (
    <FleetSheet title={row ? "Change delivery area" : "New delivery area"} form={form} isNew={!row} onClose={onClose} errorFields={{ SALES_FLEET_TAKEN: "name", SALES_FLEET_PINCODE_TAKEN: "pincodes" }}
      save={(v) => save.mutateAsync({ to: target(branchId, row), body: { ...v, pincodes: pincodeList(v.pincodes), freeFrom: v.freeFrom || undefined } })}>
      <Field label="Name" error={e.name?.message} required><Input autoFocus autoComplete="off" maxLength={60} {...form.register("name")} /></Field>
      <Field label="PIN codes" hint="One per line, or with commas." error={e.pincodes?.message} required><Textarea rows={4} inputMode="numeric" {...form.register("pincodes")} /></Field>
      <Field label="Delivery charge" hint="Shown when an order is taken, to put on the bill." error={e.charge?.message} required><Input inputMode="decimal" autoComplete="off" {...form.register("charge")} /></Field>
      <Field label="Free from" hint="No charge for orders of this amount or more. Leave empty to always charge." error={e.freeFrom?.message}><Input inputMode="decimal" autoComplete="off" {...form.register("freeFrom")} /></Field>
    </FleetSheet>
  );
}
