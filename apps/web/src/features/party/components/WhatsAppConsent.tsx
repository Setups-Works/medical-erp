"use client";

import { Badge, Button, Card, Checkbox } from "@marunthagam/ui";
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
 * The customer's yes to WhatsApp messages. On the customer's page it is a card with the current answer; with
 * {@code onlyWhenMissing} (beside a send button) it is a short prompt that goes away once the answer is yes.
 */
export function WhatsAppConsent({ partyId, onlyWhenMissing }: { partyId: string; onlyWhenMissing?: boolean }) {
  const canManage = useCanRecordConsent();
  const current = useReminders(partyId);
  const save = useSetWhatsappConsent(partyId);
  const data = current.data;
  if (!data) return null;
  const agreed = data.whatsappOptIn ?? false;
  const error = save.isError && <p className="text-[12.5px] text-critical" role="alert">{problemMessage(save.error, "Couldn’t save the consent.")}</p>;

  if (onlyWhenMissing) {
    if (agreed || !canManage || !data.hasPhone) return null;
    return (
      <div className="flex w-full flex-col gap-2 rounded-tile border border-line bg-sunken p-3 sm:max-w-xl" data-testid="whatsapp-consent">
        <p className="text-[13px] text-ink-2">This customer hasn’t agreed to WhatsApp messages yet. Ask them, then record their yes to send the bill.</p>
        <div>
          <Button variant="outline" size="sm" loading={save.isPending} onClick={() => save.mutate(true)}>
            Customer agreed
          </Button>
        </div>
        {error}
      </div>
    );
  }

  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="whatsapp-consent">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">WhatsApp messages</h2>
        <Badge tint={agreed ? "green" : "slate"}>{agreed ? "Agreed" : "Not agreed"}</Badge>
      </div>
      <p className="text-[13px] text-ink-3">
        {!data.hasPhone
          ? "Add a mobile number to record the customer’s answer."
          : agreed
            ? "Bills, reminders and offers can be sent to this customer’s mobile."
            : "Nothing is sent on WhatsApp until the customer agrees."}
      </p>
      {canManage && data.hasPhone && (
        <div>
          <Button variant={agreed ? "ghost" : "outline"} size="sm" loading={save.isPending} onClick={() => save.mutate(!agreed)}>
            {agreed ? "Withdraw consent" : "Customer agreed"}
          </Button>
        </div>
      )}
      {error}
    </Card>
  );
}
