import Link from "next/link";
import { Card } from "@meno/ui";

const NOT_BUILT = ["Reverse charge settings", "Composition scheme settings", "Using these rates when billing"];

/** What this page does not do yet, so nothing is implied. Same wording as the other details pages. */
export function NotBuiltBlock() {
  return (
    <Card className="flex flex-col gap-2" data-testid="gst-not-built">
      <p className="text-[13px] text-ink-2">
        To move several HSN codes to a new rate from one date, use{" "}
        <Link href="/gst/rate-changes/" className="text-ink underline underline-offset-2 hover:text-ink-2" data-testid="gst-rate-changes-link">
          GST rate changes
        </Link>
        .
      </p>
      <h2 className="text-[13.5px] font-medium text-ink">Not built yet</h2>
      <ul className="list-disc pl-5 text-[13px] text-ink-2">
        {NOT_BUILT.map((n) => (
          <li key={n}>{n}</li>
        ))}
      </ul>
      <p className="text-[13px] text-ink-3">These need the business analyst and your accountant to confirm the rules first.</p>
    </Card>
  );
}
