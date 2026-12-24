"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, type UseFormReturn } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type GstinView, type PartyOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, DatePicker, Field, FormPage, Input, Select, Skeleton, SuggestInput } from "@marunthagam/ui";
import { checkGstin, partyForm, toPartyRequest, type GstinRule, type PartyFormInput, type PartyFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useGstinLookup } from "@/features/onboarding/queries";
import { gstStatusTone } from "@/features/onboarding/utils";
import { PinLookup } from "@/features/reference/components/PinLookup";
import { citySuggestions, usePincode } from "@/features/reference/queries";
import { useAddCustomer, useAddSupplier, usePartyOptions } from "../queries";
import { useRecordWhatsappConsent } from "../taxQueries";
import { PARTY_CODES, PARTY_RULES_NOTE, customerHref, supplierHref } from "../utils";
import { WhatsAppConsentField, useCanRecordConsent } from "./WhatsAppConsent";

type Mode = "supplier" | "customer";
type Item = { code?: string; label?: string };
const toSelect = (items: readonly Item[] | undefined) => (items ?? []).map((i) => ({ value: i.code ?? "", label: i.label ?? "" }));

const COPY = {
  supplier: {
    title: "Add supplier",
    description: "Someone you buy medicines from: identity, GST, contacts, addresses and licences.",
    permission: "party.supplier.create",
    save: "Save supplier",
    noun: "supplier",
    kindLabel: "Supplier type",
    list: "/masters/suppliers/",
  },
  customer: {
    title: "Add customer",
    description: "A retail customer or a retailer you sell to: identity, GST, contacts, addresses, licences and credit.",
    permission: "party.customer.create",
    save: "Save customer",
    noun: "customer",
    kindLabel: "Customer type",
    list: "/masters/customers/",
  },
} as const;

const emptyContact = (type: string) => ({ type, person: "", designation: "", email: "", mobile: "", officeNo: "" });
const emptyAddress = (type: string) => ({ type, name: "", line1: "", line2: "", pincode: "", stateCode: "", district: "", city: "" });
const emptyLicence = () => ({ kind: "", form: "", number: "", validFrom: "", validTo: "" });

/** The message of a field or of an array as a whole (RHF keeps the array's own error under `root` or directly). */
const arrayMessage = (e: unknown): string | undefined => {
  const err = e as { message?: string; root?: { message?: string } } | undefined;
  return err?.message ?? err?.root?.message;
};

/**
 * Add supplier (/masters/suppliers/new) and Add customer (/masters/customers/new), PTY-01/02/03, PTY-16 to PTY-19,
 * PTY-24: identity, GST registration, one primary contact plus more, one billing address plus shipping / godown (a PIN
 * fills state, district and city suggestions), licence rows and credit terms. Every option list comes from the API;
 * the schema is built from the registration types' GSTIN rule. The API repeats every rule and has the last word.
 * Not on this page yet: GSTIN fetch, bank accounts, TDS / MSME, patient profile, licence scans.
 */
export function PartyFormScreen({ mode }: { mode: Mode }) {
  const copy = COPY[mode];
  const permissions = usePermissions();
  const options = usePartyOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(copy.permission);
  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-display text-[22px] font-semibold text-ink">{copy.title}</h1>
        <Callout tone="warning">You don&rsquo;t have permission to add a {copy.noun}. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (options.isError) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-display text-[22px] font-semibold text-ink">{copy.title}</h1>
        <Callout tone="critical">{problemMessage(options.error, "Couldn’t load the lists for this form.")}</Callout>
        <div><Button variant="outline" onClick={() => void options.refetch()}>Try again</Button></div>
      </div>
    );
  }
  if (!options.data) {
    return (
      <div className="flex flex-col gap-4" role="status" aria-label="Loading the form">
        <Skeleton className="h-8 w-48" />
        <Skeleton className="h-64 w-full" />
      </div>
    );
  }
  return <PartyForm mode={mode} options={options.data} />;
}

/**
 * The party's own form (PTY-33, /register?token=): the same customer form with no sign-in. It has no GSTIN fetch, PIN lookup,
 * code, rate mode or credit (those are staff's to set); `submit` sends it to the registration link; `fixedKind` is a customer
 * type the link already chose. Staff review it before the party exists.
 */
export type PublicMode = { submit: (request: ReturnType<typeof toPartyRequest>) => Promise<unknown>; fixedKind?: string; title: string; description: string; submitLabel: string };

export function PartyForm({ mode, options, publicMode }: { mode: Mode; options: PartyOptions; publicMode?: PublicMode }) {
  const copy = COPY[mode];
  const router = useRouter();
  const addSupplier = useAddSupplier();
  const addCustomer = useAddCustomer();
  const save = publicMode ? { mutateAsync: publicMode.submit, isPending: false } : mode === "supplier" ? addSupplier : addCustomer;
  const lookups = !publicMode;
  const [formError, setFormError] = useState<string | null>(null);
  const [whatsapp, setWhatsapp] = useState(false);
  const recordConsent = useRecordWhatsappConsent();
  const canRecordConsent = useCanRecordConsent();
  const askConsent = mode === "customer" && !publicMode && canRecordConsent;
  const lookup = useGstinLookup();
  const [fetched, setFetched] = useState<GstinView | null>(null);

  const rules = useMemo(() => Object.fromEntries((options.registrationTypes ?? []).map((r) => [r.code ?? "", (r.gstinRule ?? "OPTIONAL") as GstinRule])), [options]);
  const schema = useMemo(() => partyForm(rules, PARTY_CODES), [rules]);
  const states = useMemo(() => (options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" })), [options]);
  const kinds = toSelect(mode === "supplier" ? options.supplierTypes : options.customerTypes);
  const registrationTypes = (options.registrationTypes ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }));
  const extraContactTypes = toSelect(options.contactTypes).filter((o) => o.value !== PARTY_CODES.primary);
  const extraAddressTypes = toSelect(options.addressTypes).filter((o) => o.value !== PARTY_CODES.billing);
  const licenceKinds = toSelect(options.licenceKinds);
  const drugForms = toSelect(options.drugLicenceForms);

  const form = useForm<PartyFormInput, unknown, PartyFormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      code: "", name: "", printName: "", kind: publicMode?.fixedKind ?? "", registrationType: "", gstin: "", rateMode: "", creditDays: "", creditLimit: "",
      contacts: [emptyContact(PARTY_CODES.primary)],
      addresses: [emptyAddress(PARTY_CODES.billing)],
      licences: [],
    },
  });
  const { errors } = form.formState;
  const contacts = useFieldArray({ control: form.control, name: "contacts" });
  const addresses = useFieldArray({ control: form.control, name: "addresses" });
  const licences = useFieldArray({ control: form.control, name: "licences" });

  const registrationType = form.watch("registrationType");
  const gstin = form.watch("gstin");
  const rule = rules[registrationType];
  const registration = (options.registrationTypes ?? []).find((r) => r.code === registrationType);
  const gstinOk = gstin.length === 15 && checkGstin(gstin) === null;
  const gstinState = gstinOk ? gstin.slice(0, 2) : "";

  // The billing state follows a valid GSTIN (the most common GST set-up mistake is a wrong state).
  useEffect(() => {
    if (gstinState && form.getValues("addresses.0.stateCode") !== gstinState) form.setValue("addresses.0.stateCode", gstinState, { shouldValidate: form.formState.isSubmitted });
  }, [gstinState, form]);
  // A registration type that takes no GSTIN clears what was typed, so a stale value is never sent.
  useEffect(() => {
    if (rule === "NOT_ALLOWED" && form.getValues("gstin")) form.setValue("gstin", "");
  }, [rule, form]);

  /** GSTIN Fetch (PTY-15): fills the name, registration type and billing address only where they are still empty. */
  const onFetch = async () => {
    const value = form.getValues("gstin").trim().toUpperCase();
    if (!value) return form.setError("gstin", { type: "manual", message: "Enter the GSTIN to fetch details." });
    if (value.length !== 15 || checkGstin(value) !== null) return form.setError("gstin", { type: "manual", message: "Check the GSTIN: it must be 15 characters with the right last character." });
    form.clearErrors("gstin");
    try {
      const g = await lookup.mutateAsync(value);
      setFetched(g);
      form.setValue("gstin", value, { shouldDirty: true });
      if (!form.getValues("name").trim()) form.setValue("name", g.tradeName || g.legalName || "", { shouldDirty: true });
      if (!form.getValues("registrationType") && g.registrationType && (options.registrationTypes ?? []).some((r) => r.code === g.registrationType)) {
        form.setValue("registrationType", g.registrationType, { shouldDirty: true });
      }
      const a = g.address;
      if (a && !form.getValues("addresses.0.line1").trim()) {
        form.setValue("addresses.0.line1", a.line1 ?? "", { shouldDirty: true });
        if (!form.getValues("addresses.0.line2").trim()) form.setValue("addresses.0.line2", a.line2 ?? "", { shouldDirty: true });
        if (!form.getValues("addresses.0.pincode").trim()) form.setValue("addresses.0.pincode", a.pin ?? "", { shouldDirty: true });
        if (!form.getValues("addresses.0.city").trim()) form.setValue("addresses.0.city", a.city ?? "", { shouldDirty: true });
      }
    } catch {
      setFetched(null); // the message comes from `lookupMessage`
    }
  };
  const lookupMessage = (() => {
    if (!lookup.isError) return null;
    const code = isApiError(lookup.error) ? lookup.error.code : "";
    if (code === "PARTY_GSTIN_SERVICE_UNAVAILABLE") return "Couldn't verify now. Enter the details by hand; you can save without it.";
    if (code === "PARTY_GSTIN_NOT_FOUND") return "The GST portal doesn't know this GSTIN. Check it on the GST certificate.";
    return problemMessage(lookup.error, "Couldn't fetch the GSTIN details.");
  })();
  const tone = fetched ? gstStatusTone(fetched.status) : null;

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      const created = await save.mutateAsync(toPartyRequest(values));
      if (publicMode) return;
      toast.success(`${copy.noun === "supplier" ? "Supplier" : "Customer"} saved.`);
      const id = (created as { id?: string }).id ?? "";
      if (askConsent && whatsapp) await recordConsent.mutateAsync({ partyId: id, agreed: true }).catch(() => undefined);
      router.push(mode === "supplier" ? supplierHref(id) : customerHref(id));
    } catch (e) {
      setFormError(placeApiError(e, form));
    }
  });

  return (
    <FormPage
      eyebrow={publicMode ? undefined : "Masters"}
      title={publicMode?.title ?? copy.title}
      description={publicMode?.description ?? copy.description}
      error={formError}
      onSubmit={(e) => void onSubmit(e)}
      submitLabel={publicMode?.submitLabel ?? copy.save}
      onCancel={publicMode ? undefined : () => router.push(copy.list)}
      saving={save.isPending}
      data-testid={`${mode}-form`}
    >
      <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Identity</h2>
        <div className="grid gap-4 md:grid-cols-2">
          <Field label={mode === "supplier" ? "Supplier name" : "Customer name"} error={errors.name?.message} required>
            <Input autoComplete="off" data-testid="party-name" {...form.register("name")} />
          </Field>
          <Field label="Print name" error={errors.printName?.message} hint="Shown on documents if different from the name." optional>
            <Input {...form.register("printName")} />
          </Field>
          {!publicMode?.fixedKind && (
            <Field label={copy.kindLabel} error={errors.kind?.message} required>
              <Controller control={form.control} name="kind" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={kinds} placeholder="Choose the type" />} />
            </Field>
          )}
          {lookups && (
            <Field label="Code" error={errors.code?.message} hint="Leave empty to get the next code automatically." optional>
              <Input className="font-mono uppercase" maxLength={30} data-testid="party-code" {...form.register("code")} />
            </Field>
          )}
        </div>
      </Card>

      <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">GST</h2>
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="GST registration type" error={errors.registrationType?.message} required>
            <Controller control={form.control} name="registrationType" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={registrationTypes} placeholder="Choose the registration type" />} />
          </Field>
          <Field
            label="GSTIN"
            error={errors.gstin?.message}
            hint={rule === "NOT_ALLOWED" ? "This registration type has no GSTIN." : rule === "REQUIRED" ? "Required for this registration type." : "Leave empty if there is none."}
            required={rule === "REQUIRED"}
            optional={rule !== "REQUIRED"}
          >
            <Input
              autoCapitalize="characters"
              maxLength={15}
              disabled={rule === "NOT_ALLOWED"}
              className="font-mono uppercase tracking-wide"
              data-testid="party-gstin"
              {...form.register("gstin", { setValueAs: (v: string) => v.toUpperCase(), onChange: () => setFetched(null) })}
              suffix={
                lookups ? (
                  <Button type="button" size="sm" variant="outline" disabled={rule === "NOT_ALLOWED"} onClick={onFetch} loading={lookup.isPending} data-testid="gstin-fetch">
                    Fetch
                  </Button>
                ) : undefined
              }
            />
          </Field>
          {(lookupMessage || fetched) && (
            <div className="md:col-span-2" data-testid="gstin-result">
              {lookupMessage && <Callout tone="warning">{lookupMessage}</Callout>}
              {fetched && tone === "blocked" && (
                <Callout tone="critical" title="GSTIN cancelled">
                  The GST portal shows this GSTIN as cancelled{fetched.cancelledOn ? ` on ${fetched.cancelledOn}` : ""}, so it can&rsquo;t be saved. Check it on the certificate, or clear it and save without one.
                </Callout>
              )}
              {fetched && tone === "warning" && <Callout tone="warning" title="GSTIN suspended">The GST portal shows this GSTIN as suspended. You can save it; bills to or from them need care.</Callout>}
              {fetched && tone === "ok" && <Callout tone="success">{fetched.legalName ? `${fetched.legalName}. ` : ""}Name, registration type and address filled from the GST portal where they were empty. Check them before saving.</Callout>}
            </div>
          )}
          {lookups && (
            <Field label="Rates on their bills" error={errors.rateMode?.message} hint="The default when entering their bills; it can change per bill." optional>
              <Controller control={form.control} name="rateMode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={toSelect(options.rateModes)} placeholder="Choose" />} />
            </Field>
          )}
        </div>
        {registration?.inputCredit === false && <Callout tone="info">A {registration.label?.toLowerCase()} {copy.noun} gives no input tax credit on their bills.</Callout>}
      </Card>

      <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Contacts</h2>
        {contacts.fields.map((f, i) => (
          <div key={f.id} className="flex flex-col gap-3 border-t border-line pt-4 first:border-t-0 first:pt-0" data-testid={`contact-${i}`}>
            <div className="flex items-center justify-between">
              <span className="text-[12.5px] text-ink-3">{i === 0 ? "Primary contact" : `Contact ${i + 1}`}</span>
              {i > 0 && <Button size="sm" variant="ghost" onClick={() => contacts.remove(i)} aria-label={`Remove contact ${i + 1}`}>Remove</Button>}
            </div>
            <div className="grid gap-4 md:grid-cols-3">
              {i > 0 && (
                <Field label="Type" error={errors.contacts?.[i]?.type?.message} required>
                  <Controller control={form.control} name={`contacts.${i}.type`} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={extraContactTypes} placeholder="Choose" />} />
                </Field>
              )}
              <Field label="Person" error={errors.contacts?.[i]?.person?.message} required>
                <Input autoComplete="off" data-testid={`contact-${i}-person`} {...form.register(`contacts.${i}.person`)} />
              </Field>
              <Field label="Designation" error={errors.contacts?.[i]?.designation?.message} optional>
                <Input {...form.register(`contacts.${i}.designation`)} />
              </Field>
              <Field label="Mobile" error={errors.contacts?.[i]?.mobile?.message} required={i === 0} optional={i > 0}>
                <Input prefix="+91" type="tel" inputMode="numeric" data-testid={`contact-${i}-mobile`} {...form.register(`contacts.${i}.mobile`)} />
              </Field>
              <Field label="Email" error={errors.contacts?.[i]?.email?.message} optional>
                <Input type="email" inputMode="email" {...form.register(`contacts.${i}.email`)} />
              </Field>
              <Field label="Office number" error={errors.contacts?.[i]?.officeNo?.message} optional>
                <Input type="tel" {...form.register(`contacts.${i}.officeNo`)} />
              </Field>
            </div>
          </div>
        ))}
        {arrayMessage(errors.contacts) && <p className="text-[12.5px] text-critical" role="alert">{arrayMessage(errors.contacts)}</p>}
        <div>
          <Button variant="outline" size="sm" onClick={() => contacts.append(emptyContact(extraContactTypes[0]?.value ?? ""))} data-testid="add-contact">+ Add another contact</Button>
        </div>
      </Card>

      <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Addresses</h2>
        {addresses.fields.map((f, i) => (
          <AddressFields key={f.id} form={form} index={i} lookups={lookups} states={states} stateLocked={i === 0 && Boolean(gstinState)} typeOptions={extraAddressTypes} onRemove={() => addresses.remove(i)} />
        ))}
        {arrayMessage(errors.addresses) && <p className="text-[12.5px] text-critical" role="alert">{arrayMessage(errors.addresses)}</p>}
        <div>
          <Button variant="outline" size="sm" onClick={() => addresses.append(emptyAddress(extraAddressTypes[0]?.value ?? ""))} data-testid="add-address">+ Add shipping or godown address</Button>
        </div>
      </Card>

      <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Licences</h2>
        <p className="text-[12.5px] text-ink-3">Drug licence forms, FSSAI and narcotic (NDPS) licences, one row each. Pharma suppliers and wholesale retailers usually have a drug licence.</p>
        {licences.fields.map((f, i) => {
          const kind = form.watch(`licences.${i}.kind`);
          return (
            <div key={f.id} className="flex flex-col gap-3 border-t border-line pt-4 first:border-t-0 first:pt-0" data-testid={`licence-${i}`}>
              <div className="flex items-center justify-between">
                <span className="text-[12.5px] text-ink-3">Licence {i + 1}</span>
                <Button size="sm" variant="ghost" onClick={() => licences.remove(i)} aria-label={`Remove licence ${i + 1}`}>Remove</Button>
              </div>
              <div className="grid gap-4 md:grid-cols-3">
                <Field label="Kind" error={errors.licences?.[i]?.kind?.message} required>
                  <Controller
                    control={form.control}
                    name={`licences.${i}.kind`}
                    render={({ field }) => (
                      <Select
                        ref={field.ref}
                        value={field.value}
                        onValueChange={(v) => {
                          field.onChange(v);
                          if (v !== PARTY_CODES.drug) form.setValue(`licences.${i}.form`, "");
                        }}
                        options={licenceKinds}
                        placeholder="Choose"
                      />
                    )}
                  />
                </Field>
                {kind === PARTY_CODES.drug && (
                  <Field label="Form" error={errors.licences?.[i]?.form?.message} required>
                    <Controller control={form.control} name={`licences.${i}.form`} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={drugForms} placeholder="Choose" />} />
                  </Field>
                )}
                <Field label="Number" error={errors.licences?.[i]?.number?.message} hint={kind === PARTY_CODES.fssai ? "14 digits." : undefined} required>
                  <Input className="font-mono" {...form.register(`licences.${i}.number`)} />
                </Field>
                <Field label="Valid from" error={errors.licences?.[i]?.validFrom?.message} optional>
                  <Controller control={form.control} name={`licences.${i}.validFrom`} render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
                </Field>
                <Field label="Valid to" error={errors.licences?.[i]?.validTo?.message} required>
                  <Controller control={form.control} name={`licences.${i}.validTo`} render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
                </Field>
              </div>
            </div>
          );
        })}
        <div>
          <Button variant="outline" size="sm" onClick={() => licences.append(emptyLicence())} data-testid="add-licence">+ Add a licence</Button>
        </div>
        <p className="text-[12px] text-ink-4">{PARTY_RULES_NOTE} Scans and expiry reminders are not built yet.</p>
      </Card>

      {askConsent && <Card className="flex flex-col gap-2 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Messages</h2>
        <WhatsAppConsentField checked={whatsapp} onChange={setWhatsapp} />
        <p className="text-[12.5px] text-ink-3">Bills and reminders go to the primary contact’s mobile only when this is ticked.</p>
      </Card>}

      {lookups && <Card className="flex flex-col gap-4 p-4">
        <h2 className="text-[13.5px] font-medium text-ink">Credit</h2>
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Credit days" error={errors.creditDays?.message} hint="Whole days, 0 to 9999." optional>
            <Input inputMode="numeric" maxLength={4} data-testid="party-credit-days" {...form.register("creditDays")} />
          </Field>
          <Field label="Credit limit" error={errors.creditLimit?.message} hint="In rupees, up to 2 decimals." optional>
            <Input prefix="₹" inputMode="decimal" data-testid="party-credit-limit" {...form.register("creditLimit")} />
          </Field>
        </div>
      </Card>}

      {mode === "customer" && lookups && (
        <Callout tone="info" title="After you save">
          <span data-testid="customer-after-save">On the customer&rsquo;s page you can record the patient profile (age, allergies, long-term conditions, regular doctor, ABHA number) with the customer&rsquo;s agreement, set interest on overdue payments, and link the same business as a supplier. These are asked there so each is done with the customer in front of you.</span>
        </Callout>
      )}
    </FormPage>
  );
}

/** One address row: the PIN looks up state, district and city suggestions; the billing row's state follows the GSTIN. */
function AddressFields({ form, index: i, lookups, states, stateLocked, typeOptions, onRemove }: { form: UseFormReturn<PartyFormInput, unknown, PartyFormValues>; index: number; lookups: boolean; states: { value: string; label: string }[]; stateLocked: boolean; typeOptions: { value: string; label: string }[]; onRemove: () => void }) {
  const errors = form.formState.errors.addresses?.[i];
  const pin = form.watch(`addresses.${i}.pincode`);
  const cities = citySuggestions(usePincode(lookups ? pin : undefined).data);
  return (
    <div className="flex flex-col gap-3 border-t border-line pt-4 first:border-t-0 first:pt-0" data-testid={`address-${i}`}>
      <div className="flex items-center justify-between">
        <span className="text-[12.5px] text-ink-3">{i === 0 ? "Billing address" : `Address ${i + 1}`}</span>
        {i > 0 && <Button size="sm" variant="ghost" onClick={onRemove} aria-label={`Remove address ${i + 1}`}>Remove</Button>}
      </div>
      <div className="grid gap-4 md:grid-cols-2">
        {i > 0 && (
          <Field label="Type" error={errors?.type?.message} required>
            <Controller control={form.control} name={`addresses.${i}.type`} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={typeOptions} placeholder="Choose" />} />
          </Field>
        )}
        <Field label="Name" error={errors?.name?.message} hint="For example Head office or Godown 2." optional>
          <Input {...form.register(`addresses.${i}.name`)} />
        </Field>
        <Field label="Address line 1" error={errors?.line1?.message} required>
          <Input autoComplete="off" data-testid={`address-${i}-line1`} {...form.register(`addresses.${i}.line1`)} />
        </Field>
        <Field label="Address line 2" error={errors?.line2?.message} optional>
          <Input {...form.register(`addresses.${i}.line2`)} />
        </Field>
      </div>
      <div className="grid gap-4 sm:grid-cols-3">
        <Field label="PIN code" error={errors?.pincode?.message} required>
          <Input inputMode="numeric" maxLength={6} className="font-mono" data-testid={`address-${i}-pin`} {...form.register(`addresses.${i}.pincode`)} />
        </Field>
        <Field label="City" error={errors?.city?.message} hint={cities.length ? "Pick a post office or type the city." : undefined} required>
          <Controller control={form.control} name={`addresses.${i}.city`} render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value ?? ""} onChange={field.onChange} onBlur={field.onBlur} suggestions={cities} />} />
        </Field>
        <Field label="District" error={errors?.district?.message} optional>
          <Input data-testid={`address-${i}-district`} {...form.register(`addresses.${i}.district`)} />
        </Field>
      </div>
      {lookups && <PinLookup
        pin={pin}
        stateCode={form.watch(`addresses.${i}.stateCode`)}
        states={states}
        onFound={(p) => {
          // Fill only what is still empty: never overwrite what the person entered.
          if (!form.getValues(`addresses.${i}.district`) && p.district) form.setValue(`addresses.${i}.district`, p.district, { shouldDirty: true });
          if (!stateLocked && !form.getValues(`addresses.${i}.stateCode`) && p.stateCode) form.setValue(`addresses.${i}.stateCode`, p.stateCode, { shouldDirty: true, shouldValidate: true });
        }}
      />}
      <Field label="State" error={errors?.stateCode?.message} hint={stateLocked ? "Set by the GSTIN's first two digits." : undefined} required>
        <Controller control={form.control} name={`addresses.${i}.stateCode`} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={states} disabled={stateLocked} placeholder="Choose the state" />} />
      </Field>
    </div>
  );
}

/**
 * Puts the API's answer next to its field (`field` on the problem, or `errors[]` with `contacts[0].mobile` turned into
 * `contacts.0.mobile`) and returns the sentence for the form-level callout when nothing field-bound explains it.
 */
function placeApiError(e: unknown, form: UseFormReturn<PartyFormInput, unknown, PartyFormValues>): string {
  if (!isApiError(e)) return problemMessage(e);
  const set = (field: string, message: string) => form.setError(field as never, { type: "server", message });
  const named = e.problem.field;
  if (typeof named === "string") {
    set(named, problemMessage(e));
    // The whole-array errors are shown under their card; the toast-sized callout says where to look.
    return "Some details need a fix. Check the highlighted fields.";
  }
  for (const fe of e.fieldErrors) set(fe.field.replace(/\[(\d+)\]/g, ".$1"), fe.message ?? "Check this field.");
  return e.fieldErrors.length ? "Some details need a fix. Check the highlighted fields." : problemMessage(e);
}
