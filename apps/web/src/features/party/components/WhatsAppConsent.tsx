"use client";

import { Checkbox } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useReminders, useSetWhatsappConsent } from "../taxQueries";

const LABEL = "Customer agreed to receive WhatsApp messages";

/** Recording consent is for whoever manages reminders or adds customers (the API checks the same). */
export function useCanRecordConsent() {
  const permissions = usePermissions();
  return permissions.has("party.reminder.manage") || permissions.has("party.customer.create");
}

/** The tick on a customer form; the form saves it after the customer. */
export function WhatsAppConsentField({ checked, onChange }: { checked: boolean; onChange: (agreed: boolean) => void }) {
  return (
    <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
      <Checkbox checked={checked} onChange={(e) => onChange(e.target.checked)} data-testid="whatsapp-consent-field" />
      <span>{LABEL}</span>
    </label>
  );
}

/**
 * The customer's yes to WhatsApp messages, saved as soon as it is ticked. {@code onlyWhenMissing} hides it once given,
 * for places that only need to ask.
 */
export function WhatsAppConsent({ partyId, onlyWhenMissing }: { partyId: string; onlyWhenMissing?: boolean }) {
  const canManage = useCanRecordConsent();
  const current = useReminders(partyId);
  const save = useSetWhatsappConsent(partyId);
  const data = current.data;
  if (!data) return null;
  const agreed = data.whatsappOptIn ?? false;
  if (onlyWhenMissing && (agreed || !canManage || !data.hasPhone)) return null;
  return (
    <div className="flex flex-col gap-1" data-testid="whatsapp-consent">
      <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox checked={agreed} disabled={!canManage || save.isPending || (!agreed && !data.hasPhone)} onChange={(e) => save.mutate(e.target.checked)} />
        <span>{LABEL}</span>
      </label>
      {!data.hasPhone && <p className="text-[12.5px] text-ink-3">Add a phone number to record this.</p>}
      {save.isError && <p className="text-[12.5px] text-critical" role="alert">{problemMessage(save.error, "Couldn’t save the consent.")}</p>}
    </div>
  );
}
