"use client";

import { useState } from "react";
import { Button, Icon, Popover, PopoverContent, PopoverTrigger, Skeleton, formatDate } from "@marunthagam/ui";
import { usePrescriptionBilling, usePrescriptionGate, usePrescriptions } from "@/features/compliance/queries";
import { searchTerm } from "@/features/catalog/utils";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { usePosDoctors } from "../queries";
import { PosPanel, partyBadge, partyButton } from "./PosPanel";

type Props = {
  prescriptionId: string;
  onChange: (id: string) => void;
  branchId: string | undefined;
  itemIds: string[];
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onDone: () => void;
  /** POS-05: who prescribed, for a bill without a captured prescription (which has its own doctor). */
  doctor: BillDoctor | null;
  onDoctorChange: (doctor: BillDoctor | null) => void;
};

export type BillDoctor = { id: string; name: string };

/**
 * The prescription the bill supplies (F4, POS-06): one already captured at this branch and not yet billed. Shows the doctor and
 * the number, never the patient. The API decides whether the bill needs one, here as a warning and again when it is saved.
 */
export function PosPrescriptionCard({ prescriptionId, onChange, branchId, itemIds, open, onOpenChange, onDone, doctor, onDoctorChange }: Props) {
  const permissions = usePermissions();
  const canView = permissions.has("compliance.prescription.view");
  const canCheck = permissions.has("compliance.prescription.link");
  const canCapture = permissions.has("compliance.prescription.manage");
  const rx = usePrescriptionBilling(prescriptionId, canView || canCheck);
  const gate = usePrescriptionGate({ branchId: branchId ?? "", itemIds, prescriptionId: prescriptionId || undefined }, canCheck && Boolean(branchId));
  const decision = itemIds.length > 0 ? gate.data : undefined;
  const missing = Boolean(decision?.required && !decision.satisfied);
  const names = (decision?.requirements ?? []).map((r) => r.itemName).filter(Boolean).join(", ");

  return (
    <PosPanel title="Doctor and prescription" hotkey="F4" data-testid="pos-rx">
      <Popover open={open} onOpenChange={onOpenChange}>
        <PopoverTrigger asChild>
          <Button variant="ghost" className={partyButton} data-testid="pos-rx-open">
            <span aria-hidden className={partyBadge}><Icon name="file" className="size-3.5" /></span>
            <span className="min-w-0">
              {prescriptionId ? (
                <>
                  <span className="block truncate text-[13.5px] font-medium text-ink" data-testid="pos-rx-doctor">{rx.isPending && (canView || canCheck) ? "Loading…" : rx.data?.doctorName || "Doctor not recorded"}</span>
                  <span className="block truncate text-[12px] text-ink-3">{rx.data?.rxNumber ? `Rx ${rx.data.rxNumber}` : "Prescription added"}</span>
                </>
              ) : (
                <>
                  <span className="block truncate text-[13.5px] font-medium text-ink" data-testid="pos-doctor">{doctor?.name || (missing ? "Prescription required" : "No doctor")}</span>
                  <span className="block text-[12px] text-ink-3">{missing ? "This bill has prescription-only medicines" : doctor ? "No prescription added" : "Add a doctor or a prescription"}</span>
                </>
              )}
            </span>
          </Button>
        </PopoverTrigger>
        <PopoverContent align="start" className="w-[min(340px,calc(100vw-2rem))] p-3" onCloseAutoFocus={(e) => { e.preventDefault(); onDone(); }}>
          {!prescriptionId && <DoctorSearch onPick={(next) => { onDoctorChange(next); onOpenChange(false); }} />}
          {canView && <PrescriptionSearch branchId={branchId} canCapture={canCapture} onPick={(id) => { onChange(id); onOpenChange(false); }} />}
        </PopoverContent>
      </Popover>
      {prescriptionId && <Button variant="link" className="self-start text-[12px]" onClick={() => { onChange(""); onDone(); }} data-testid="pos-rx-clear">Remove prescription</Button>}
      {doctor && !prescriptionId && <Button variant="link" className="self-start text-[12px]" onClick={() => { onDoctorChange(null); onDone(); }} data-testid="pos-doctor-clear">Remove doctor</Button>}
      {missing && <p className="text-[12px] text-warning" data-testid="pos-rx-needed">{decision?.problem ?? `Add the prescription to bill ${names}.`}</p>}
    </PosPanel>
  );
}

function DoctorSearch({ onPick }: { onPick: (doctor: BillDoctor) => void }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text)) ?? "";
  const list = usePosDoctors(q);
  const rows = list.data?.items;
  return (
    <div className="mb-3">
      <SearchPicker
        label="Find a doctor"
        placeholder="Doctor's name or registration number"
        testId="pos-doctor-picker"
        text={text}
        onTextChange={setText}
        hits={rows?.map((d) => ({ id: d.id ?? "", title: d.name ?? "", code: d.regNo, detail: d.clinic }))}
        searching={list.isFetching}
        browse={{ settled: (searchTerm(text) ?? "") === q && !list.isPlaceholderData }}
        error={list.isError ? problemMessage(list.error, "Couldn't search the doctors.") : null}
        emptyText="No doctor matches." emptyAdd="doctor"
        onPick={(id) => onPick({ id, name: rows?.find((d) => d.id === id)?.name ?? "" })}
      />
    </div>
  );
}

function PrescriptionSearch({ branchId, canCapture, onPick }: { branchId: string | undefined; canCapture: boolean; onPick: (id: string) => void }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const list = usePrescriptions({ purpose: "DISPENSING", q: q || undefined }, 0);
  // A prescription is billed once, at the branch that captured it (the API refuses the others).
  const rows = list.data?.items?.filter((r) => r.branchId === branchId && !r.invoiceId);
  return (
    <div className="flex flex-col gap-2">
      {list.isPending ? <Skeleton className="h-24" /> : (
        <SearchPicker
          label="Find a captured prescription"
          placeholder="Prescription number"
          testId="pos-rx-picker"
          text={text}
          onTextChange={setText}
          hits={rows?.map((r) => ({ id: r.id ?? "", title: r.doctorName || "Doctor not recorded", code: r.rxNumber, detail: [r.rxDate ? formatDate(r.rxDate) : "", r.schedule].filter(Boolean).join(" · ") }))}
          searching={list.isFetching}
          active
          error={list.isError ? problemMessage(list.error, "Couldn't load the prescriptions.") : null}
          emptyText="No unbilled prescription matches at this branch."
          onPick={onPick}
        />
      )}
      {canCapture && <a className="text-[12.5px] font-medium text-ink underline underline-offset-2" href="/compliance/prescriptions/new/" target="_blank" rel="noreferrer">Capture a new prescription</a>}
    </div>
  );
}
