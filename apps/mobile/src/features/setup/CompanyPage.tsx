import { zodResolver } from "@hookform/resolvers/zod";
import { type CompanyDetails, type GstinView, isApiError, type OnboardingOptions } from "@marunthagam/api-client";
import { applyGstin, checkGstin, COMPANY_CODE_FIELDS, companyFormFrom, type CompanyForm, companyStep, type CompanyStep, gstStatusTone } from "@marunthagam/validation";
import { useEffect, useState } from "react";
import { type UseFormReturn, useForm, useWatch } from "react-hook-form";
import { applyApiError, problemMessage } from "@/api/problem";
import { Callout, Section } from "@/ui";
import { type Address, AddressFields } from "./AddressFields";
import { ChoiceField, TextField, toOptions } from "./fields";
import { useCompany, useGstin, useOptions, useSaveCompany } from "./queries";
import { StepScreen, useWay } from "./StepScreen";

const WORDS = { title: "Company and GSTIN", sub: "GSTIN, legal name and address." };

export function CompanyPage() {
  const options = useOptions();
  const saved = useCompany();
  return options.data && saved.data !== undefined ? <Form options={options.data} saved={saved.data} /> : <StepScreen {...WORDS} wait={[options, saved]} onContinue={() => undefined} />;
}

function gstinProblem(error: unknown) {
  const code = isApiError(error) ? error.code : "";
  if (code === "PARTY_GSTIN_SERVICE_UNAVAILABLE") return "Couldn't verify now. Enter the details by hand; you can save without it.";
  if (code === "PARTY_GSTIN_NOT_FOUND") return "The GST portal doesn't know this GSTIN. Check it on the GST certificate.";
  return problemMessage(error, "Couldn't fetch the GSTIN details.");
}

function Form({ options, saved }: { options: OnboardingOptions; saved: CompanyDetails | null }) {
  const { next } = useWay();
  const save = useSaveCompany();
  const lookup = useGstin();
  const [problem, setProblem] = useState<string | null>(null);
  const [found, setFound] = useState<GstinView | null>(null);
  const types = toOptions(options.lists?.registration_type);
  const states = (options.states ?? []).map((s) => ({ value: s.code ?? "", label: s.name ?? "" }));
  const form = useForm<CompanyForm, unknown, CompanyStep>({ resolver: zodResolver(companyStep), defaultValues: companyFormFrom(saved, {}) });
  const { control, getValues, setValue, setError } = form;
  const gstin = useWatch({ control, name: "gstin" });
  const known = gstin.length === 15 && checkGstin(gstin) === null;
  // What was found belongs to this GSTIN only.
  const status = found?.gstin === gstin ? gstStatusTone(found.status) : null;
  useEffect(() => {
    if (known && getValues("stateCode") !== gstin.slice(0, 2)) setValue("stateCode", gstin.slice(0, 2), { shouldValidate: form.formState.isSubmitted });
  }, [known, gstin, getValues, setValue, form]);

  const fetchDetails = async () => {
    if (!gstin) return setError("gstin", { type: "manual", message: "Enter the GSTIN to fetch details." });
    if (!(await form.trigger("gstin"))) return;
    lookup.mutate(gstin, {
      onSuccess: (g) => {
        form.reset(applyGstin(getValues(), g, types.map((t) => t.value)).values, { keepDefaultValues: true });
        setFound({ ...g, gstin });
      },
    });
  };
  const submit = form.handleSubmit(async (v) => {
    setProblem(null);
    if (status === "blocked") return setProblem("This GSTIN is cancelled on the GST portal. Use an active GSTIN or choose “Not registered”.");
    try {
      await save.mutateAsync({ ...v, gstin: v.gstin || "", phone: v.phone ?? "" });
      await next();
    } catch (e) {
      setProblem(applyApiError(e, setError, COMPANY_CODE_FIELDS));
    }
  });
  return (
    <StepScreen {...WORDS} problem={problem} busy={save.isPending} onContinue={() => void submit()}>
      <ChoiceField control={control} name="registrationType" label="Registration type" hint="Composition dealers print a Bill of Supply instead of a tax invoice." options={types} placeholder="Choose the type" />
      <TextField control={control} name="gstin" label="GSTIN" hint="Leave empty only if the business is not registered for GST." upper maxLength={15} action={{ title: "Fetch", label: "Fetch details from the GSTIN", loading: lookup.isPending, onPress: () => void fetchDetails() }} />
      {lookup.isError ? <Callout tone="warning">{gstinProblem(lookup.error)}</Callout> : null}
      {status === "ok" ? <Callout tone="success">Details filled from the GST portal. Check them before saving.</Callout> : null}
      {status === "warning" ? <Callout tone="warning" title="GSTIN suspended">You can save, but check the status with your tax consultant before billing.</Callout> : null}
      {status === "blocked" ? <Callout tone="critical" title="GSTIN cancelled">The GST portal shows this GSTIN as cancelled. It can&apos;t be used for billing.</Callout> : null}
      <TextField control={control} name="legalName" label="Legal name" hint="Exactly as on the GST registration." autoComplete="organization" textContentType="organizationName" autoCapitalize="words" />
      <TextField control={control} name="tradeName" label="Trade name" hint="Printed on bills." optional autoCapitalize="words" />
      <TextField control={control} name="pan" label="PAN" hint={known ? "Characters 3–12 of the GSTIN." : undefined} upper maxLength={10} />
      <Section title="Address">
        <AddressFields form={form as unknown as UseFormReturn<Address>} states={states} stateHint={known ? "Set by the GSTIN's first two digits." : undefined} />
      </Section>
      <Section title="Contact on bills">
        <TextField control={control} name="phone" label="Phone" optional prefix="+91" keyboardType="phone-pad" autoComplete="tel" textContentType="telephoneNumber" />
        <TextField control={control} name="email" label="Email" optional keyboardType="email-address" autoCapitalize="none" autoCorrect={false} autoComplete="email" textContentType="emailAddress" />
      </Section>
    </StepScreen>
  );
}
