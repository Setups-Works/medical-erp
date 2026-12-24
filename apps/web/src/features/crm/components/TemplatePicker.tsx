"use client";

import { Field, Select } from "@marunthagam/ui";
import { useWhatsAppLibrary, useWhatsAppTemplates } from "@/features/whatsappUsage/queries";
import { usePermissions } from "@/hooks/usePermissions";

const NONE = "none";

type Props = {
  label: string;
  /** The library wording offered for this message. */
  readyMade: string;
  value: string;
  onChange: (name: string) => void;
  /** Lets the business leave this message off. */
  optional?: boolean;
  disabled?: boolean;
  error?: string;
  "data-testid"?: string;
};

/** Picks the wording of one WhatsApp message and shows what the customer will read, so nobody types a template name. */
export function TemplatePicker({ label, readyMade, value, onChange, optional, disabled, error, "data-testid": testId }: Props) {
  const canView = usePermissions().has("notification.whatsapp.view");
  const own = useWhatsAppTemplates(canView).data ?? [];
  const library = useWhatsAppLibrary(canView).data ?? [];
  const approved = own.filter((t) => t.status === "APPROVED").map((t) => t.name ?? "");
  const names = [...new Set([readyMade, ...approved, ...(value ? [value] : [])])];
  const options = [
    ...(optional ? [{ value: NONE, label: "Don’t send" }] : []),
    ...names.map((name) => ({ value: name, label: name === readyMade ? "Ready-made message" : name })),
  ];
  const body = own.find((t) => t.name === value && t.body)?.body ?? library.find((t) => t.name === value)?.body;
  return (
    <div className="flex min-w-0 flex-col gap-1.5" data-testid={testId}>
      <Field label={label} error={error}>
        <Select value={value || NONE} onValueChange={(v) => onChange(v === NONE ? "" : v)} options={options} disabled={disabled} />
      </Field>
      {value && body && <p className="rounded-tile bg-sunken p-3 text-[13px] break-words text-ink-2">{body}</p>}
    </div>
  );
}
