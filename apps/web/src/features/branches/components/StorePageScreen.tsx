"use client";

import { useState } from "react";
import { useSearchParams } from "next/navigation";
import { Badge, Button, Callout, Card, Field, Skeleton, Textarea, cn } from "@marunthagam/ui";
import { hoursText } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useStorePage } from "../queries";
import { WEEKDAYS, orderLink } from "../storePage";

/** /store/?s=… (OMN-01): a branch's public page. It takes no payment and stores no order: WhatsApp carries the message. */
export function StorePageScreen() {
  const slug = useSearchParams().get("s") ?? "";
  const page = useStorePage(slug);
  const [order, setOrder] = useState("");
  const [error, setError] = useState<string>();
  const d = page.data;
  const send = () => {
    const empty = order.trim() === "";
    setError(empty ? "Write what you need." : undefined);
    if (!empty) window.open(orderLink(d?.whatsapp ?? "", order), "_blank", "noopener,noreferrer");
  };
  return (
    <main className="mx-auto flex min-h-dvh max-w-lg flex-col gap-4 p-4 sm:py-10">
      {slug === "" ? <Callout tone="warning">This link isn&rsquo;t complete.</Callout>
        : page.isError ? <Callout tone="warning">{problemMessage(page.error, "We couldn’t find this shop’s page.")}</Callout>
        : !d ? <Skeleton className="h-80" /> : (
          <>
            <Card className="flex flex-col gap-3 p-5" data-testid="store-page">
              {/* eslint-disable-next-line @next/next/no-img-element -- a small data URL from the business's branding */}
              {d.logo && <img src={d.logo} alt="" className="max-h-16 max-w-48 self-start object-contain" />}
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="text-[20px] font-medium text-ink">{d.businessName}</h1>
                {(d.hours ?? []).length > 0 && <Badge tint={d.openNow ? "green" : "slate"}>{d.openNow ? "Open now" : "Closed now"}</Badge>}
              </div>
              <p className="text-[13.5px] text-ink-2">{d.branchName}</p>
              {d.about && <p className="whitespace-pre-line text-[13.5px] text-ink-2">{d.about}</p>}
              <p className="text-[13.5px] text-ink">{d.address}</p>
              <p className="flex flex-wrap gap-x-4 gap-y-1 text-[13.5px]">
                {d.phone && <a className="underline underline-offset-2" href={`tel:${d.phone}`}>{d.phone}</a>}
                {d.email && <a className="underline underline-offset-2" href={`mailto:${d.email}`}>{d.email}</a>}
              </p>
            </Card>
            {d.whatsapp && (
              <Card className="flex flex-col gap-3 p-5" data-testid="store-order">
                <h2 className="text-[15px] font-medium text-ink">Order on WhatsApp</h2>
                <Field label="What do you need?" hint="For prescription medicines, send a photo of the prescription in the chat. The pharmacist checks it first." error={error}><Textarea rows={4} maxLength={1000} value={order} onChange={(e) => setOrder(e.target.value)} /></Field>
                <div><Button onClick={send}>Open WhatsApp</Button></div>
              </Card>
            )}
            {(d.hours ?? []).length > 0 && (
              <Card className="p-5">
                <h2 className="mb-2 text-[15px] font-medium text-ink">Opening hours</h2>
                <dl className="flex flex-col gap-1 text-[13.5px]">
                  {WEEKDAYS.map((day, i) => (
                    <div key={day} className={cn("flex justify-between gap-4 text-ink-2", d.today === i + 1 && "font-medium text-ink")}><dt>{day}</dt><dd>{hoursText((d.hours ?? []).filter((h) => h.day === i + 1)) || "Closed"}</dd></div>
                  ))}
                </dl>
              </Card>
            )}
          </>
        )}
    </main>
  );
}
