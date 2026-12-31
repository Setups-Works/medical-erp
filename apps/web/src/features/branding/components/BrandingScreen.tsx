"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { Branding } from "@marunthagam/api-client";
import { Button, Callout, Card, Field, Input, PageHeader, Skeleton, Textarea } from "@marunthagam/ui";
import { brandingForm, type BrandingValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useBranding, useSaveBranding } from "../queries";

const MAX_BYTES = 200 * 1024;

/** /admin/branding (ADM-20): logo, accent colour, custom domain and message footers. */
export function BrandingScreen() {
  const permissions = usePermissions();
  const branding = useBranding();
  if (!permissions.isPending && !permissions.has("tenancy.branding.manage")) return <Callout tone="critical">You don&rsquo;t have permission to change the branding.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Branding" description="Your logo and colour in the app, and your words under your messages." />
      {branding.isError && <Callout tone="critical">{problemMessage(branding.error, "Couldn't load the branding.")}</Callout>}
      {branding.isPending && <Skeleton className="h-40" />}
      {branding.data && <BrandingForm saved={branding.data} />}
    </div>
  );
}

function BrandingForm({ saved }: { saved: Branding }) {
  const save = useSaveBranding();
  const [logo, setLogo] = useState(saved.logo ?? "");
  const [logoError, setLogoError] = useState<string>();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<BrandingValues>({
    resolver: zodResolver(brandingForm),
    defaultValues: { accent: saved.accent ?? "", customDomain: saved.customDomain ?? "", emailFooter: saved.emailFooter ?? "", whatsappFooter: saved.whatsappFooter ?? "" },
  });
  const errors = form.formState.errors;

  const pick = (file: File | undefined) => {
    if (!file) return;
    if (!["image/png", "image/jpeg"].includes(file.type) || file.size > MAX_BYTES) {
      setLogoError("Use a PNG or JPEG picture of at most 200 KB.");
      return;
    }
    setLogoError(undefined);
    const reader = new FileReader();
    reader.onload = () => setLogo(String(reader.result));
    reader.readAsDataURL(file);
  };
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync({ ...v, logo: logo || undefined });
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });

  return (
    <Card className="p-4">
      <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="branding-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Logo" hint="PNG or JPEG, at most 200 KB." error={logoError}>
          <Input type="file" accept="image/png,image/jpeg" onChange={(e) => pick(e.target.files?.[0])} />
        </Field>
        {logo && (
          <div className="flex items-center gap-3">
            {/* eslint-disable-next-line @next/next/no-img-element -- a data URL preview */}
            <img src={logo} alt="Logo preview" className="h-10 max-w-48 object-contain" />
            <Button type="button" variant="ghost" size="sm" onClick={() => setLogo("")}>
              Remove logo
            </Button>
          </div>
        )}
        <Field label="Accent colour" hint="Like # followed by six digits. Shown as a line above each page." error={errors.accent?.message}>
          <Input maxLength={7} {...form.register("accent")} />
        </Field>
        <Field label="Custom domain" hint="Recorded here; Marunthagam connects it (DNS and certificate) separately." error={errors.customDomain?.message}>
          <Input maxLength={253} {...form.register("customDomain")} />
        </Field>
        <Field label="Email footer" error={errors.emailFooter?.message}>
          <Textarea rows={3} maxLength={500} {...form.register("emailFooter")} />
        </Field>
        <Field label="WhatsApp template footer" hint="Used when your templates are registered with the provider." error={errors.whatsappFooter?.message}>
          <Textarea rows={2} maxLength={200} {...form.register("whatsappFooter")} />
        </Field>
        <div className="flex items-center gap-3">
          <Button type="submit" size="sm" loading={save.isPending}>
            Save branding
          </Button>
          {save.isSuccess && <span className="text-[12.5px] text-ink-3">Saved.</span>}
        </div>
      </form>
    </Card>
  );
}
