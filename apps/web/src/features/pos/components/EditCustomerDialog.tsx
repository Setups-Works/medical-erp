"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type CustomerDetail, type PartyOptions } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Select, Skeleton, SuggestInput } from "@marunthagam/ui";
import { customerContactForm, toCustomerContact, type CustomerContactValues } from "@marunthagam/validation";
import { CustomerHealthCard } from "@/features/party/components/CustomerHealthCard";
import { WhatsAppConsentField, useCanRecordConsent } from "@/features/party/components/WhatsAppConsent";
import { useChangeCustomerContact, useCustomer, usePartyOptions } from "@/features/party/queries";
import { useRecordWhatsappConsent, useReminders } from "@/features/party/taxQueries";
import { PARTY_CODES } from "@/features/party/utils";
import { PinLookup } from "@/features/reference/components/PinLookup";
import { citySuggestions, usePincode } from "@/features/reference/queries";
import { problemMessage } from "@/lib/problem";
import type { BillCustomer } from "./PosCustomerCard";

type Props = { id: string; onClose: () => void; onClosed: () => void; onSaved: (customer: BillCustomer) => void };

/** POS-31: correct the chosen customer without leaving the bill. GST, licences and credit stay on the customer's own page. */
export function EditCustomerDialog({ id, onClose, onClosed, onSaved }: Props) {
  const customer = useCustomer(id);
  const options = usePartyOptions();
  const failed = customer.error ?? options.error;
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-[520px]" title="Edit customer" description="Bills already made keep the details they were printed with." onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}>
        <div className="flex max-h-[70dvh] flex-col gap-4 overflow-y-auto p-0.5">
          {failed ? (
            <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => { void customer.refetch(); void options.refetch(); }}>Try again</Button>}>{problemMessage(failed, "Couldn't load this customer.")}</Callout>
          ) : customer.data && options.data ? (
            <>
              <ContactForm key={customer.data.version} customer={customer.data} options={options.data} onClose={onClose} onSaved={onSaved} />
              <CustomerHealthCard customerId={id} />
            </>
          ) : (
            <Skeleton className="h-64" />
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}

function ContactForm({ customer, options, onClose, onSaved }: { customer: CustomerDetail; options: PartyOptions } & Pick<Props, "onClose" | "onSaved">) {
  const change = useChangeCustomerContact(customer.id ?? "");
  const [failure, setFailure] = useState<string | null>(null);
  const reminders = useReminders(customer.id ?? "");
  const recordConsent = useRecordWhatsappConsent();
  const canRecordConsent = useCanRecordConsent();
  // Null until the person touches it, so the saved answer shows once it has loaded.
  const [picked, setPicked] = useState<boolean | null>(null);
  const consented = reminders.data?.whatsappOptIn ?? false;
  const billing = customer.profile?.addresses?.find((a) => a.type === PARTY_CODES.billing);
  const states = (options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));
  const form = useForm<CustomerContactValues>({
    resolver: zodResolver(customerContactForm),
    defaultValues: {
      name: customer.name ?? "", mobile: customer.phone ?? "", line1: billing?.line1 ?? "", line2: billing?.line2 ?? "", pincode: billing?.pincode ?? "",
      stateCode: billing?.stateCode ?? "", district: billing?.district ?? "", city: billing?.city ?? "",
    },
  });
  const { errors } = form.formState;
  const pin = form.watch("pincode");
  const place = usePincode(pin);
  const submit = form.handleSubmit(async (v) => {
    setFailure(null);
    try {
      const updated = await change.mutateAsync({ body: toCustomerContact(v, PARTY_CODES.billing), version: customer.version ?? 0 });
      if (picked !== null && picked !== consented) await recordConsent.mutateAsync({ partyId: customer.id ?? "", agreed: picked }).catch(() => undefined);
      onSaved({ id: updated.id ?? "", name: updated.name ?? v.name, phone: updated.phone });
    } catch (e) {
      const message = problemMessage(e, "Couldn't save the customer. Try again.");
      const field = isApiError(e) ? e.problem.field : undefined;
      if (field === "name") form.setError("name", { type: "server", message });
      else if (field === "address.stateCode") form.setError("stateCode", { type: "server", message });
      else setFailure(message);
    }
  });
  return (
    <form noValidate onSubmit={submit} className="flex flex-col gap-4" data-testid="pos-edit-customer">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Mobile" required error={errors.mobile?.message}><Input prefix="+91" type="tel" inputMode="numeric" data-testid="pos-edit-mobile" {...form.register("mobile")} /></Field>
        <Field label="Name" required error={errors.name?.message}><Input autoComplete="off" data-testid="pos-edit-name" {...form.register("name")} /></Field>
        <Field label="Address" className="sm:col-span-2" error={errors.line1?.message}><Input autoComplete="off" {...form.register("line1")} /></Field>
        <Field label="PIN code" error={errors.pincode?.message}><Input inputMode="numeric" maxLength={6} {...form.register("pincode")} /></Field>
        <Field label="City" error={errors.city?.message}><Controller control={form.control} name="city" render={({ field }) => <SuggestInput {...field} suggestions={citySuggestions(place.data)} />} /></Field>
        <div className="empty:hidden sm:col-span-2">
          <PinLookup
            pin={pin}
            stateCode={form.watch("stateCode")}
            states={states}
            onFound={(info) => {
              if (!form.getValues("stateCode")) form.setValue("stateCode", info.stateCode ?? "");
              if (!form.getValues("district")) form.setValue("district", info.district ?? "");
              if (!form.getValues("city")) form.setValue("city", citySuggestions(info)[0] ?? "");
            }}
          />
        </div>
        <Field label="State" error={errors.stateCode?.message}><Controller control={form.control} name="stateCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} placeholder="Choose the state" />} /></Field>
      </div>
      {canRecordConsent && reminders.data && <WhatsAppConsentField checked={picked ?? consented} onChange={setPicked} />}
      {failure && <Callout tone="critical">{failure}</Callout>}
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variant="outline" onClick={onClose}>Cancel (Esc)</Button>
        <Button type="submit" loading={change.isPending} data-testid="pos-edit-save">Save</Button>
      </div>
    </form>
  );
}
