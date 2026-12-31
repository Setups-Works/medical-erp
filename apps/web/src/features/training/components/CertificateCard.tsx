"use client";

import { useState } from "react";
import type { MyTraining } from "@marunthagam/api-client";
import { Button, Card, formatDate } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useGetCertificate } from "../queries";
import { CertificatePrint } from "./CertificatePrint";

/** Appears once there is something to give: every lesson passed, or a certificate already issued. */
export function CertificateCard({ training }: { training: MyTraining }) {
  const [printing, setPrinting] = useState(false);
  const get = useGetCertificate();
  const c = training.certificate;
  if (!c && !training.canGetCertificate) return null;
  return (
    <Card className="flex flex-wrap items-center justify-between gap-3 p-4" data-testid="training-certificate">
      <div className="min-w-0">
        <h2 className="text-[14px] font-medium text-ink">{c ? `Certificate ${c.number}` : "You passed every lesson"}</h2>
        <p className="text-[13px] text-ink-3">
          {training.canGetCertificate ? (c ? "Your lessons have changed since this certificate, and you passed them. Get a new one." : "Your certificate is ready.") : c?.current ? `Given on ${formatDate(c.issuedAt ?? "")}.` : `Given on ${formatDate(c?.issuedAt ?? "")}. You have new lessons since then.`}
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        {c && <Button variant="outline" onClick={() => setPrinting(true)}>Print certificate</Button>}
        {training.canGetCertificate && (
          <Button disabled={get.isPending} onClick={() => get.mutate(undefined, { onSuccess: () => toast.success("Certificate ready."), onError: (e) => toast.error(problemMessage(e, "Couldn’t get the certificate.")) })}>
            Get my certificate
          </Button>
        )}
      </div>
      {printing && c && <CertificatePrint certificate={c} onDone={() => setPrinting(false)} />}
    </Card>
  );
}
