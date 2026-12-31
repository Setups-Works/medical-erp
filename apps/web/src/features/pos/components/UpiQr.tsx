"use client";

import { useEffect, useState } from "react";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { upiFromPicture } from "../upiFromPicture";

/** Only the QR from Razorpay's poster, drawn large. The poster itself is shown when its QR can't be read. */
export function UpiQr({ picture, amount, label }: { picture: string; amount: string; label: string }) {
  const [read, setRead] = useState<{ picture: string; upi: string | null } | null>(null);
  useEffect(() => {
    let current = true;
    void upiFromPicture(picture, amount).then((upi) => { if (current) setRead({ picture, upi }); });
    return () => { current = false; };
  }, [picture, amount]);

  if (read?.picture !== picture) return <span className="block size-[280px]" aria-hidden />;
  if (read.upi) return <InvoiceQr value={read.upi} size={280} label={label} />;
  // A data URI from our API, so next/image has nothing to do.
  // eslint-disable-next-line @next/next/no-img-element
  return <img src={picture} alt={label} className="max-h-[55dvh] w-auto max-w-full rounded-ctl" data-testid="pos-razorpay-poster" />;
}
