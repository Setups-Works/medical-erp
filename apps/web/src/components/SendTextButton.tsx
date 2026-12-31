"use client";

import { Button } from "@marunthagam/ui";

/**
 * Opens WhatsApp with the message typed in, sent from the shop's own WhatsApp: the person picks the contact and
 * presses send. Marunthagam sends nothing itself, so no provider, template or phone number is needed.
 */
export function SendTextButton({ message, "data-testid": testId }: { message: string; "data-testid"?: string }) {
  return (
    <Button size="sm" variant="outline" data-testid={testId} onClick={() => window.open(`https://wa.me/?text=${encodeURIComponent(message)}`, "_blank", "noopener,noreferrer")}>
      Send on WhatsApp
    </Button>
  );
}
