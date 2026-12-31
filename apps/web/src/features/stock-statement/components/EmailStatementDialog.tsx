"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Button, Callout, Dialog, DialogContent } from "@marunthagam/ui";
import { SetupNotice } from "@/components/SetupFix";
import { problemMessage } from "@/lib/problem";
import { useEmailStatement } from "../queries";
import { monthLabel } from "../utils";

export type StatementCompany = { id: string; name: string; email?: string };

/** Confirms, then emails the company its own statement. The address is the one on the company's record: it can't be typed here. */
export function EmailStatementDialog({ company, month, onClose }: { company: StatementCompany | null; month: string; onClose: () => void }) {
  const send = useEmailStatement();
  const [error, setError] = useState<string | null>(null);
  const close = () => {
    setError(null);
    send.reset();
    onClose();
  };
  const submit = async () => {
    if (!company) return;
    setError(null);
    try {
      const sent = await send.mutateAsync({ month, manufacturerId: company.id });
      toast.success(`Statement for ${monthLabel(sent.month ?? month)} sent to ${sent.companyName ?? company.name}.`);
      close();
    } catch (e) {
      setError(problemMessage(e, "Couldn't send the statement. Try again."));
    }
  };
  return (
    <Dialog open={company !== null} onOpenChange={(o) => !o && close()}>
      {company && (
        <DialogContent
          title={`Email the statement to ${company.name}?`}
          description={`The ${monthLabel(month)} stock and sales statement of ${company.name}'s medicines goes as a CSV file to ${company.email ? company.email : "the email address on the company's page"}. This is kept in the audit trail.`}
          footer={
            <>
              <Button type="button" variant="outline" onClick={close} disabled={send.isPending}>Not now</Button>
              <Button type="button" onClick={() => void submit()} loading={send.isPending} data-testid="stmt-send-confirm">Send statement</Button>
            </>
          }
        >
          {!company.email && <SetupNotice need="company">This company has no email address yet, so it can't be sent.</SetupNotice>}
          {error && <div data-testid="stmt-send-error"><Callout tone="critical">{error}</Callout></div>}
        </DialogContent>
      )}
    </Dialog>
  );
}
