"use client";

import Link from "next/link";
import type { ApiKeyList, WebhookList } from "@marunthagam/api-client";
import { formatCount } from "@marunthagam/ui";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { tokenExample } from "../utils";

const sum = (values: (number | undefined)[]) => formatCount(values.reduce<number>((a, b) => a + (b ?? 0), 0));

/** First steps, how the API behaves, and today's state of keys and webhooks. */
export function PortalStart({ origin, keys, webhooks }: { origin: string; keys?: ApiKeyList; webhooks?: WebhookList }) {
  const minutes = Math.round((keys?.tokenSeconds ?? 0) / 60);
  const rules: [string, string][] = [
    ["Token", `Lasts ${minutes} minutes. Ask for a new one when a call answers 401.`],
    ["Speed", `Each key has its own number of calls a minute, up to ${keys?.maxRequestsPerMinute ?? ""}. Over it, a call answers 429 with Retry-After in seconds.`],
    ["Repeating a write", "Send a new Idempotency-Key, such as a UUID, with each write. If the connection drops, send the same call with the same key: you get the first answer and nothing is made twice. Keys are remembered for 24 hours."],
    ["Changing a record", "Read it first and send its version back in If-Match. If someone changed it meanwhile, the call answers 409."],
    ["Lists", "Come in pages: page starts at 0 and size is at most 200. The answer has totalItems and totalPages."],
    ["Money and quantities", "Are text, such as \"123.4500\", so nothing is lost in rounding. Times are UTC."],
    ["Errors", "Have a code that never changes, such as API_SCOPE_MISSING. Decide by the code, not by the text."],
    ["Versions", "Within v1 only new fields and calls are added, so ignore fields you don’t know."],
  ];
  return (
    <div className="flex flex-col gap-6">
      <KpiGrid>
        <KpiTile id="keys" title="Working keys" href="/admin/api-keys/" value={keys ? formatCount(keys.items?.filter((k) => k.status === "ACTIVE").length ?? 0) : null} reason="Loading…" />
        <KpiTile id="calls" title={`Calls, ${keys?.usageDays ?? 30} days`} value={keys ? sum((keys.items ?? []).map((k) => k.calls)) : null} reason="Loading…" note={keys && `${sum((keys.items ?? []).map((k) => k.refused))} refused, ${sum((keys.items ?? []).map((k) => k.failed))} failed`} />
        {webhooks && <KpiTile id="webhooks" title="Webhooks on" href="/admin/webhooks/" value={formatCount(webhooks.items?.filter((w) => w.enabled).length ?? 0)} note={`${sum((webhooks.items ?? []).map((w) => w.waiting))} messages waiting, ${sum((webhooks.items ?? []).map((w) => w.failed))} failed`} />}
      </KpiGrid>
      <section className="flex flex-col gap-3">
        <h2 className="text-[16px] font-semibold text-ink">First call</h2>
        <ol className="flex list-decimal flex-col gap-1.5 pl-5 text-[13.5px] text-ink-2">
          <li><Link className="underline underline-offset-2" href="/admin/api-keys/">Make an API key</Link> and tick only what the program needs.</li>
          <li>Exchange the key for a token, then send the token with each call.</li>
          <li>Try it in the practice copy first, so your real bills stay as they are.</li>
        </ol>
        <pre className="overflow-x-auto rounded-tile bg-sunken p-3 font-mono text-[12px] text-ink" tabIndex={0} aria-label="Example calls" translate="no">{tokenExample(origin, "YOUR_KEY_ID", "/api/v1/items")}</pre>
      </section>
      <section className="flex flex-col gap-3">
        <h2 className="text-[16px] font-semibold text-ink">How it behaves</h2>
        <dl className="grid gap-x-6 gap-y-3 text-[13.5px] sm:grid-cols-[170px_1fr]">
          {rules.map(([term, text]) => (
            <div key={term} className="contents">
              <dt className="font-medium text-ink">{term}</dt>
              <dd className="-mt-2 text-ink-2 sm:mt-0">{text}</dd>
            </div>
          ))}
        </dl>
      </section>
    </div>
  );
}
