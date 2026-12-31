"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { BranchSettingsView, StorePageSettings } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Skeleton, Textarea } from "@marunthagam/ui";
import { hoursText, parseHours, storePageForm, type StorePageValues } from "@marunthagam/validation";
import { toast } from "sonner";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSaveStorePage, useStorePageSettings } from "../queries";
import { WEEKDAYS } from "../storePage";

/** Settings of a branch's public page (OMN-01). */
export function StorePageForm({ branch, onDone }: { branch: BranchSettingsView; onDone: () => void }) {
  const settings = useStorePageSettings(branch.id ?? "");
  if (settings.isError) return <Callout tone="critical">{problemMessage(settings.error, "Couldn’t load the store page.")}</Callout>;
  if (!settings.data) return <Skeleton className="h-64" />;
  return <Form key={settings.data.version} branch={branch} settings={settings.data} onDone={onDone} />;
}

function Form({ branch, settings, onDone }: { branch: BranchSettingsView; settings: StorePageSettings; onDone: () => void }) {
  const save = useSaveStorePage(branch.id ?? "");
  const [error, setError] = useState<string | null>(null);
  const form = useForm<StorePageValues>({
    resolver: zodResolver(storePageForm),
    defaultValues: {
      slug: settings.slug ?? "",
      published: settings.published ?? false,
      about: settings.about ?? "",
      whatsapp: (settings.whatsapp ?? branch.phone ?? "").replace(/^\+91/, ""),
      days: WEEKDAYS.map((_, i) => ({ text: hoursText((settings.hours ?? []).filter((h) => h.day === i + 1)) })),
    },
  });
  const e = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync({
        version: settings.version ?? 0,
        body: { slug: v.slug, published: v.published, about: v.about || undefined, whatsapp: v.whatsapp ? `+91${v.whatsapp}` : undefined, hours: v.days.flatMap((d, i) => parseHours(i + 1, d.text) ?? []) },
      });
      toast.success(v.published ? "Saved. The page is public." : "Saved. The page is not public.");
      onDone();
    } catch (x) {
      setError(applyApiError(x, form.setError, { TENANCY_STORE_ADDRESS_TAKEN: "slug" }));
    }
  });
  const sameEveryDay = () => {
    const first = form.getValues("days.0.text");
    WEEKDAYS.forEach((_, i) => form.setValue(`days.${i}.text`, first, { shouldValidate: true }));
  };
  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4" data-testid="store-page-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <p className="text-[12.5px] text-ink-3">A public page with the address, contact and hours of {branch.name}. Customers order by sending the shop a WhatsApp message.</p>
      <Field label="Page address" hint="Small letters, numbers and hyphens, for example sample-medicals-adyar." error={e.slug?.message} required><Input autoFocus autoComplete="off" autoCapitalize="none" maxLength={60} {...form.register("slug")} /></Field>
      <Field label="About the shop" error={e.about?.message}><Textarea rows={3} maxLength={500} {...form.register("about")} /></Field>
      <Field label="WhatsApp number for orders" hint="Leave empty to take no orders from the page." error={e.whatsapp?.message}><Input inputMode="numeric" autoComplete="off" maxLength={10} {...form.register("whatsapp")} /></Field>
      <fieldset className="flex flex-col gap-2">
        <legend className="mb-1 text-[13px] font-medium text-ink">Opening hours</legend>
        <p className="text-[12.5px] text-ink-3">Like 09:00-21:00, or 09:00-13:00, 17:00-21:00, or 24 hours. Empty means closed.</p>
        {WEEKDAYS.map((day, i) => <Field key={day} label={day} error={e.days?.[i]?.text?.message}><Input autoComplete="off" {...form.register(`days.${i}.text`)} /></Field>)}
        <div><Button type="button" size="sm" variant="outline" onClick={sameEveryDay}>Use Monday for every day</Button></div>
      </fieldset>
      <label className="flex items-center gap-2 text-[13px] text-ink"><Checkbox {...form.register("published")} /><span>Anyone can see this page</span></label>
      {settings.published && settings.url && <p className="text-[13px]"><a className="break-all underline underline-offset-2" href={settings.url} target="_blank" rel="noopener noreferrer">{settings.url}</a></p>}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onDone}>Cancel</Button>
        <Button type="submit" loading={form.formState.isSubmitting}>Save</Button>
      </div>
    </form>
  );
}
