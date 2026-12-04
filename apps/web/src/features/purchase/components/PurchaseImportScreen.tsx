"use client";

import Link from "next/link";
import { Callout, Card, PageHeader } from "@meno/ui";

/**
 * Purchase import (/purchase/import, PUR-04): an information page. Importing a distributor's bill needs purchase invoice
 * entry, batches, GST and the stock ledger, none of which exist yet, so there is nothing honest to upload into: no upload
 * control, no mapping table and no sample data. There is no purchase-import permission either, so the page is open to
 * anyone who reaches it from the menu; it shows no data. Masters imports (medicines, suppliers, customers) run in the Import centre.
 */
export function PurchaseImportScreen() {
  return (
    <div className="flex flex-col gap-5" data-testid="purchase-import">
      <PageHeader eyebrow="Purchase" title="Purchase import" description="Bring a distributor's bill into MENO from a CSV or Excel file instead of typing every line." className="mb-0" />

      <Card className="flex flex-col gap-3" data-testid="purchase-import-intro">
        <h2 className="text-[13.5px] font-medium text-ink">What it will do</h2>
        <p className="text-[13.5px] text-ink-2">
          You will upload the CSV or Excel file your distributor sends with each bill. MENO will read the lines, match each supplier item code to one of your medicines, and fill a purchase invoice with the batch, expiry, quantity and rate of every line.
        </p>
        <p className="text-[13.5px] text-ink-2">
          The first time a supplier&rsquo;s item code is matched to your medicine, MENO will remember it for that supplier, so the next bill from them matches on its own.
        </p>
      </Card>

      <div data-testid="purchase-import-not-built">
        <Callout tone="warning" title="Not built yet">
          <p>Importing a bill needs two things that don&rsquo;t exist yet:</p>
          <ul className="mt-2 list-disc pl-5">
            <li>Purchase invoice entry, with GST and the supplier&rsquo;s bill details.</li>
            <li>Batch handling, so each line becomes a batch in stock.</li>
          </ul>
          <p className="mt-2">Until they are built there is nothing to upload into, so this page has no upload and no mapping.</p>
        </Callout>
      </div>

      <Card className="flex flex-col gap-2" data-testid="purchase-import-centre">
        <h2 className="text-[13.5px] font-medium text-ink">Importing masters instead?</h2>
        <p className="text-[13.5px] text-ink-2">Medicines, suppliers and customers are imported, checked and followed in the Import centre, which also shows every import that is running.</p>
        <p>
          <Link href="/admin/imports/" className="text-[13.5px] font-medium text-ink underline" data-testid="purchase-import-centre-link">
            Open the Import centre
          </Link>
        </p>
      </Card>
    </div>
  );
}
