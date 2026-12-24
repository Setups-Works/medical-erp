import Link from "next/link";
import { Card } from "@marunthagam/ui";

const LINK = "text-ink underline underline-offset-2 hover:text-ink-2";

/** Where these rates are used, the related GST pages, and the one thing this page does not do yet (GST-07). */
export function NotBuiltBlock() {
  return (
    <Card className="flex flex-col gap-2" data-testid="gst-not-built">
      <p className="text-[13px] text-ink-2">Counter bills, sales invoices and purchases take their GST from the HSN rates here.</p>
      <p className="text-[13px] text-ink-2">
        To move several HSN codes to a new rate from one date, use{" "}
        <Link href="/gst/rate-changes/" className={LINK} data-testid="gst-rate-changes-link">
          GST rate changes
        </Link>
        . For purchases where you pay the GST yourself, use{" "}
        <Link href="/gst/rcm/" className={LINK} data-testid="gst-rcm-link">
          Reverse charge
        </Link>
        .
      </p>
      <h2 className="text-[13.5px] font-medium text-ink">Not built yet</h2>
      <p className="text-[13px] text-ink-2">Composition scheme billing. Counter bills charge GST even when the company is registered as Composition.</p>
    </Card>
  );
}
