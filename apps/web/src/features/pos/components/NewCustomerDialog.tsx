"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type PartyOptions } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Select, Skeleton, SuggestInput } from "@marunthagam/ui";
import { INDIAN_MOBILE_PATTERN, partyForm, toPartyRequest, type GstinRule, type PartyFormInput, type PartyFormValues } from "@marunthagam/validation";
import { WhatsAppConsentField, useCanRecordConsent } from "@/features/party/components/WhatsAppConsent";
import { useAddCustomer, useCustomers, usePartyOptions } from "@/features/party/queries";
import { useRecordWhatsappConsent } from "@/features/party/taxQueries";
import { PARTY_CODES } from "@/features/party/utils";
import { PinLookup } from "@/features/reference/components/PinLookup";
import { citySuggestions, usePincode } from "@/features/reference/queries";
import { toast } from "sonner";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { NO_NOTES, anyNotes, notesBody, notesProblem, type PatientNotes } from "../patient";
import { PatientNotesFields } from "./PatientNotesFields";
import type { BillCustomer } from "./PosCustomerCard";

/** What was already typed about this person at the counter, so it is not typed twice (POS-31). */
export type CustomerSeed = { mobile?: string; name?: string; address?: string; age?: string; gender?: string };
type Props = {
  seed: CustomerSeed;
  /** Set only for someone who may keep health notes: the choices and the notice the customer agrees to. */
  patient?: { genders: { code?: string; label?: string }[]; consentText: string };
  onClose: () => void;
  onClosed: () => void;
  onSaved: (customer: BillCustomer) => void;
};

/** Alt+N (POS-31): the few fields a new customer needs, saved to the same customer master as Masters → Customers. */
export function NewCustomerDialog({ seed, patient, onClose, onClosed, onSaved }: Props) {
  const options = usePartyOptions();
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        className="sm:max-w-[520px]"
        title="New customer"
        description="Saved in Masters → Customers without a GSTIN. Add GST, licence and credit details there."
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
      >
        {options.isError ? (
          <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn’t load the lists for this form.")}</Callout>
        ) : options.data ? (
          <CustomerForm options={options.data} seed={seed} patient={patient} onClose={onClose} onSaved={onSaved} />
        ) : (
          <Skeleton className="h-64" />
        )}
      </DialogContent>
    </Dialog>
  );
}

function CustomerForm({ options, seed, patient, onClose, onSaved }: { options: PartyOptions } & Omit<Props, "onClosed">) {
  const add = useAddCustomer();
  const [failure, setFailure] = useState<string | null>(null);
  const [whatsapp, setWhatsapp] = useState(false);
  const recordConsent = useRecordWhatsappConsent();
  const canRecordConsent = useCanRecordConsent();
  const schema = useMemo(() => partyForm(Object.fromEntries((options.registrationTypes ?? []).map((r) => [r.code ?? "", (r.gstinRule ?? "OPTIONAL") as GstinRule])), PARTY_CODES, { addressOptional: true }), [options]);
  const kinds = (options.customerTypes ?? []).map((k) => ({ value: k.code ?? "", label: k.label ?? "" }));
  const states = (options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));
  const mobileTyped = Boolean(seed.mobile);
  const queryClient = useQueryClient();
  const [notes, setNotes] = useState<PatientNotes>({ ...NO_NOTES, age: patient ? (seed.age ?? "") : "", gender: patient ? (seed.gender ?? "") : "" });
  const [notesError, setNotesError] = useState<string | null>(null);
  const form = useForm<PartyFormInput, unknown, PartyFormValues>({
    // An address left wholly blank is not sent; a started one must be complete.
    resolver: (values, context, resolverOptions) => {
      const blank = values.addresses.every((a) => !`${a.line1}${a.pincode}${a.stateCode}${a.city}`.trim());
      return zodResolver(schema)(blank ? { ...values, addresses: [] } : values, context, resolverOptions);
    },
    defaultValues: {
      code: "", name: seed.name ?? "", printName: "", gstin: "", rateMode: "", creditDays: "", creditLimit: "",
      kind: kinds[0]?.value ?? "",
      // The first registration type that takes no GSTIN: someone at the counter without one.
      registrationType: options.registrationTypes?.find((r) => r.gstinRule === "NOT_ALLOWED")?.code ?? "",
      contacts: [{ type: PARTY_CODES.primary, person: "", designation: "", email: "", mobile: seed.mobile ?? "", officeNo: "" }],
      addresses: [{ type: PARTY_CODES.billing, name: "", line1: (seed.address ?? "").slice(0, 200), line2: "", pincode: "", stateCode: "", district: "", city: "" }],
      licences: [],
    },
  });
  const { errors } = form.formState;
  const address = errors.addresses?.[0];
  const mobile = form.watch("contacts.0.mobile").replace(/[\s-]/g, "");
  const pin = form.watch("addresses.0.pincode");
  const place = usePincode(pin);
  const complete = INDIAN_MOBILE_PATTERN.test(mobile);
  const same = useCustomers({ q: complete ? mobile : undefined, active: true }, 0);
  const existing = complete && !same.isPlaceholderData ? same.data?.items?.find((c) => c.phone?.replace(/\D/g, "").endsWith(mobile)) : undefined;

  const submit = form.handleSubmit(async (values) => {
    setFailure(null);
    const problem = notesProblem(notes);
    setNotesError(problem);
    if (problem) return;
    try {
      const created = await add.mutateAsync(toPartyRequest(values));
      if (anyNotes(notes) && created.id) await saveNotes(created.id);
      if (whatsapp && created.id) await recordConsent.mutateAsync({ partyId: created.id, agreed: true }).catch(() => undefined);
      onSaved({ id: created.id ?? "", name: created.name ?? values.name, phone: values.contacts[0]?.mobile });
    } catch (e) {
      const named = isApiError(e) ? e.problem.field : undefined;
      const message = problemMessage(e, "Couldn’t save the customer. Try again.");
      if (named === "name" || named === "contacts.0.mobile") form.setError(named, { type: "server", message });
      else setFailure(message);
    }
  });
  /** The customer is already saved: a failure here only means the notes must be added again. */
  const saveNotes = async (customerId: string) => {
    try {
      await api.put("/api/v1/customers/{customerId}/health", { params: { customerId }, body: notesBody(notes) });
      await queryClient.invalidateQueries({ queryKey: keys.party.customerHealth(customerId) });
    } catch (e) {
      toast.warning(problemMessage(e, "The customer is saved, but the age, doctor and allergies were not. Add them with Edit customer."));
    }
  };
  const save = () => {
    // The person to call is the customer themself.
    form.setValue("contacts.0.person", form.getValues("name").trim().slice(0, 100));
    void submit();
  };

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      data-testid="pos-new-customer"
      onSubmit={(e) => { e.preventDefault(); save(); }}
      onKeyDown={(e) => {
        if (!(e.ctrlKey || e.metaKey) || e.key.toLowerCase() !== "s") return;
        e.preventDefault();
        save();
      }}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Mobile" required error={errors.contacts?.[0]?.mobile?.message}>
          <Input autoFocus={!mobileTyped} prefix="+91" type="tel" inputMode="numeric" data-testid="pos-new-mobile" {...form.register("contacts.0.mobile")} />
        </Field>
        <Field label="Name" required error={errors.name?.message}>
          <Input autoFocus={mobileTyped} autoComplete="off" data-testid="pos-new-name" {...form.register("name")} />
        </Field>
        {existing && (
          <div className="sm:col-span-2" data-testid="pos-new-existing">
            <Callout tone="info" action={<Button size="sm" variant="outline" onClick={() => onSaved({ id: existing.id ?? "", name: existing.name ?? "", phone: existing.phone })}>Use this customer</Button>}>
              This mobile is already saved as {existing.name}.
            </Callout>
          </div>
        )}
        <Field label="Address" optional className="sm:col-span-2" error={address?.line1?.message}>
          <Input autoComplete="off" placeholder="House, street, area" data-testid="pos-new-address" {...form.register("addresses.0.line1")} />
        </Field>
        <Field label="PIN code" error={address?.pincode?.message}>
          <Input inputMode="numeric" maxLength={6} data-testid="pos-new-pin" {...form.register("addresses.0.pincode")} />
        </Field>
        <Field label="City" error={address?.city?.message}>
          <Controller control={form.control} name="addresses.0.city" render={({ field }) => <SuggestInput {...field} suggestions={citySuggestions(place.data)} data-testid="pos-new-city" />} />
        </Field>
        <div className="empty:hidden sm:col-span-2">
          <PinLookup
            pin={pin}
            stateCode={form.watch("addresses.0.stateCode")}
            states={states}
            onFound={(info) => {
              if (!form.getValues("addresses.0.stateCode")) form.setValue("addresses.0.stateCode", info.stateCode ?? "");
              if (!form.getValues("addresses.0.district")) form.setValue("addresses.0.district", info.district ?? "");
              if (!form.getValues("addresses.0.city")) form.setValue("addresses.0.city", citySuggestions(info)[0] ?? "");
            }}
          />
        </div>
        <Field label="State" error={address?.stateCode?.message}>
          <Controller control={form.control} name="addresses.0.stateCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} placeholder="Choose the state" />} />
        </Field>
        <Field label="Customer type" required error={errors.kind?.message}>
          <Controller control={form.control} name="kind" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={kinds} />} />
        </Field>
      </div>
      {canRecordConsent && <WhatsAppConsentField checked={whatsapp} onChange={setWhatsapp} />}
      {patient && <PatientNotesFields value={notes} onChange={(next) => { setNotes(next); setNotesError(null); }} genders={patient.genders} consentText={patient.consentText} error={notesError} />}
      {failure && <Callout tone="critical">{failure}</Callout>}
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variant="outline" onClick={onClose}>Cancel (Esc)</Button>
        <Button type="submit" loading={form.formState.isSubmitting} data-testid="pos-new-save">Save & select (Ctrl S)</Button>
      </div>
    </form>
  );
}
