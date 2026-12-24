"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type CompanyProfileOptions, type CompanyProfileView } from "@marunthagam/api-client";
import { Button, Callout, Field, FieldGroup, Icon, Input, PageHeader, Select, Skeleton } from "@marunthagam/ui";
import { companyProfileForm, type CompanyProfileForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCompanyProfile, useCompanyProfileOptions, useSaveCompanyProfile } from "../queries";
import { formToProfileRequest, profileToForm } from "../utils";

/** API errors that belong to one field. */
const API_FIELDS = { TENANCY_OPTION_INVALID: "businessType" } as const;

/**
 * Company profile (/admin/company, PLT-01 / PLT-02): the business name, business profile and the main firm's legal
 * name, address and contact, changed after set-up. The registration (type, GSTIN, PAN, state) is shown but fixed: a
 * different GSTIN is a different firm (see Firms). Needs tenancy.company.view to look and tenancy.company.manage to
 * change (the business owner); the API checks every call.
 */
export function CompanyProfileScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("tenancy.company.view");
  const canManage = permissions.has("tenancy.company.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const profile = useCompanyProfile(canView);
  const options = useCompanyProfileOptions(canView);
  // Kept here, not in the form: a save changes the version, which remounts the form.
  const [saved, setSaved] = useState(false);

  const header = <PageHeader eyebrow="Administration" title="Company profile" description="Your business details, as shown on bills and reports." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to the company profile. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (profile.isError || options.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([profile.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(profile.error ?? options.error, "Couldn't load the company profile.")}
        </Callout>
      </div>
    );
  }
  if (!profile.data || !options.data) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-64" />
      </div>
    );
  }
  // Keyed by version: after a save (or a reload that found someone else's change) the form starts from the saved values.
  return (
    <div className="flex flex-col gap-4">
      {header}
      <ProfileForm key={profile.data.version} profile={profile.data} options={options.data} canManage={canManage} saved={saved} onSaved={setSaved} />
    </div>
  );
}

const asOptions = (list: { code?: string; label?: string }[] | undefined) => (list ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }));

function ProfileForm({ profile, options, canManage, saved, onSaved }: { profile: CompanyProfileView; options: CompanyProfileOptions; canManage: boolean; saved: boolean; onSaved: (v: boolean) => void }) {
  const save = useSaveCompanyProfile();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CompanyProfileForm>({ resolver: zodResolver(companyProfileForm) as never, defaultValues: profileToForm(profile) });
  const { errors, isSubmitting, isDirty } = form.formState;
  const readOnly = !canManage;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    onSaved(false);
    try {
      await save.mutateAsync({ body: formToProfileRequest(v), version: profile.version ?? 0 });
      onSaved(true);
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed the company profile. It has been reloaded; check the values and save again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  const select = (name: "businessType" | "branchCount" | "catalogueSize" | "currentSoftware" | "language", list: { code?: string; label?: string }[] | undefined, placeholder: string) => (
    <Controller control={form.control} name={name} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={asOptions(list)} placeholder={placeholder} disabled={readOnly} />} />
  );

  return (
    <form onSubmit={onSubmit} noValidate className="flex max-w-[760px] flex-col gap-6" data-testid="company-profile-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {saved && !isDirty && <Callout tone="success">Saved.</Callout>}

      <FieldGroup title="Business">
        <Field label="Business name" error={errors.businessName?.message} hint="How your business is named across Marunthagam." required>
          <Input autoComplete="organization" readOnly={readOnly} {...form.register("businessName")} />
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Kind of business" error={errors.businessType?.message} required>
            {select("businessType", options.businessTypes, "Choose the kind")}
          </Field>
          <Field label="Branches" error={errors.branchCount?.message} required>
            {select("branchCount", options.branchCounts, "Choose how many")}
          </Field>
          <Field label="Medicines stocked" error={errors.catalogueSize?.message} required>
            {select("catalogueSize", options.catalogueSizes, "Choose a range")}
          </Field>
          <Field label="Software used before" error={errors.currentSoftware?.message} required>
            {select("currentSoftware", options.currentSoftware, "Choose one")}
          </Field>
          <Field label="Language" error={errors.language?.message} hint="Everyone starts with this language. Each person can choose another in the account menu." required>
            {select("language", options.languages, "Choose the language")}
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Main firm" description="Printed on bills and returns.">
        <p className="flex items-start gap-2 text-[12.5px] text-ink-3" data-testid="registration-locked">
          <Icon name="lock" className="mt-0.5 text-ink-4" />
          <span>
            {profile.registrationTypeLabel}
            {profile.gstin && (
              <>
                {" · "}
                <span className="font-mono">{profile.gstin}</span>
              </>
            )}
            {profile.pan && (
              <>
                {" · PAN "}
                <span className="font-mono">{profile.pan}</span>
              </>
            )}
            {" · "}
            {profile.stateName}. The registration can&rsquo;t change here: add a new firm under Firms for a new GSTIN.
          </span>
        </p>
        <Field label="Legal name" error={errors.legalName?.message} hint="Exactly as on the GST registration." required>
          <Input autoComplete="off" readOnly={readOnly} {...form.register("legalName")} />
        </Field>
        <Field label="Trade name" error={errors.tradeName?.message} hint="Printed on bills." optional>
          <Input autoComplete="off" readOnly={readOnly} {...form.register("tradeName")} />
        </Field>
      </FieldGroup>

      <FieldGroup title="Address">
        <Field label="Address line 1" error={errors.addressLine1?.message} required>
          <Input autoComplete="off" readOnly={readOnly} {...form.register("addressLine1")} />
        </Field>
        <Field label="Address line 2" error={errors.addressLine2?.message} optional>
          <Input autoComplete="off" readOnly={readOnly} {...form.register("addressLine2")} />
        </Field>
        <div className="grid gap-4 sm:grid-cols-3">
          <Field label="PIN code" error={errors.pin?.message} required>
            <Input inputMode="numeric" maxLength={6} className="font-mono" readOnly={readOnly} {...form.register("pin")} />
          </Field>
          <Field label="City" error={errors.city?.message} required>
            <Input readOnly={readOnly} {...form.register("city")} />
          </Field>
          <Field label="District" error={errors.district?.message} optional>
            <Input readOnly={readOnly} {...form.register("district")} />
          </Field>
        </div>
      </FieldGroup>

      <FieldGroup title="Contact on bills" description="Optional. Shown on printed bills.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Phone" error={errors.phone?.message} optional>
            <Input prefix="+91" type="tel" inputMode="numeric" readOnly={readOnly} {...form.register("phone")} />
          </Field>
          <Field label="Email" error={errors.email?.message} optional>
            <Input type="email" inputMode="email" readOnly={readOnly} {...form.register("email")} />
          </Field>
        </div>
      </FieldGroup>

      {canManage ? (
        <div className="flex items-center justify-end gap-1">
          <Button variant="ghost" size="sm" onClick={() => form.reset(profileToForm(profile))} disabled={!isDirty}>
            Reset
          </Button>
          <Button type="submit" size="sm" loading={isSubmitting} disabled={!isDirty}>
            Save
          </Button>
        </div>
      ) : (
        <p className="text-[12.5px] text-ink-3">Only the business owner can change these details.</p>
      )}
    </form>
  );
}
