"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Input, Label } from "@/components/ui";
import { TestAccount } from "./test-account";
import { DEFAULT_SITE, STATE, loadSite, saveSite, type CheckState } from "./shared";

const STEPS: { title: string; lines: string[] }[] = [
  {
    title: "Get ready (once)",
    lines: [
      "Test only on staging or on your own computer. Never on a real customer’s business.",
      "Enter the web address you test on below, so the Open buttons work.",
      "Press “Make the test business”. It makes business A, which everyone tests in, and business B, which must never see A.",
      "Sign in to the web app with business A’s email and password, shown on the right. What one check makes is there for the next.",
      "In business A, invite one person for each role you test, for example Billing Operator and Accountant.",
      "Use made-up data only: mobile 9000000001, emails ending in .example, GSTIN 33ABCDE1234F1Z7. Never real patients.",
    ],
  },
  {
    title: "Choose what to test",
    lines: [
      "Start with Whole software: these checks follow a real day in the shop and find the biggest problems.",
      "Then take a section in Pages. Endpoints come last, for people who know how to send API requests.",
      "Choose the tester on the row. To give a whole section to one person, filter the list and use “Choose tester for all”.",
    ],
  },
  {
    title: "Test it",
    lines: [
      "Open the row. Read the steps of the first check and do exactly that on the site.",
      "Compare what you see with “What should happen”. Every line must be true.",
      "Press one of the four buttons. The next check opens by itself.",
    ],
  },
  {
    title: "Report a bug",
    lines: [
      "Press Bug and write what you saw, in one or two sentences. Paste the exact error text and the amounts.",
      "Critical: wrong money, wrong stock, lost data, or one business sees another. Major: a feature does not work. Minor: wording or looks.",
      "Choose who should fix it. A card is made on the QA bugs board with the steps already in it.",
      "When the card moves to Done, the check shows “Fixed, test again”. Press OK if it works now, or Bug if it does not.",
    ],
  },
  {
    title: "Finish a page",
    lines: ["When every check of a page is OK or skipped, the page gets its “QA passed” tick by itself. A new bug takes the tick away."],
  },
];
const MEANING: [CheckState, string][] = [
  ["ok", "You did the steps and everything that should happen did happen."],
  ["bug", "Something else happened. This makes a card."],
  ["blocked", "You could not test it, for example because another page is broken. Say what stopped you."],
  ["skipped", "It does not apply here. Say why."],
];

export function HowTo() {
  const [site, setSite] = useState(loadSite);
  return (
    <div className="grid gap-4 lg:grid-cols-[1fr_340px]">
      <ol className="card divide-y divide-line">
        {STEPS.map((s, i) => (
          <li key={s.title} className="p-4">
            <h2 className="text-[14.5px] font-semibold">
              {i + 1}. {s.title}
            </h2>
            <ul className="mt-2 list-disc space-y-1.5 pl-5 text-[13.5px] leading-relaxed text-ink-2 marker:text-ink-4">
              {s.lines.map((l) => (
                <li key={l}>{l}</li>
              ))}
            </ul>
          </li>
        ))}
      </ol>
      <div className="space-y-4">
        <TestAccount />
        <form
          className="card space-y-3 p-4"
          onSubmit={(e) => {
            e.preventDefault();
            const clean = { web: site.web.trim().replace(/\/+$/, ""), api: site.api.trim().replace(/\/+$/, "") };
            if ([clean.web, clean.api].some((u) => u && !/^https?:\/\/[^\s/]+/.test(u))) {
              toast.error("Start each address with https:// or http://");
              return;
            }
            setSite(clean);
            saveSite(clean);
            toast.success("Saved in this browser.");
          }}
        >
          <h2 className="text-[14.5px] font-semibold">Where you test</h2>
          <label className="block">
            <Label>Web address</Label>
            <Input value={site.web} onChange={(e) => setSite({ ...site, web: e.target.value })} placeholder="http://localhost:3000" />
          </label>
          <label className="block">
            <Label>API address</Label>
            <Input value={site.api} onChange={(e) => setSite({ ...site, api: e.target.value })} placeholder={DEFAULT_SITE.api} />
          </label>
          <Button type="submit" variant="primary">
            Save
          </Button>
        </form>
        <div className="card p-4">
          <h2 className="text-[14.5px] font-semibold">What each result means</h2>
          <dl className="mt-2 space-y-2.5 text-[13px] text-ink-2">
            {MEANING.map(([k, text]) => (
              <div key={k}>
                <dt>
                  <Badge tint={STATE[k].tint}>{STATE[k].label}</Badge>
                </dt>
                <dd className="mt-0.5">{text}</dd>
              </div>
            ))}
          </dl>
        </div>
        <div className="card p-4">
          <h2 className="text-[14.5px] font-semibold">Testing an endpoint</h2>
          <ol className="mt-2 list-decimal space-y-1.5 pl-5 text-[13px] leading-relaxed text-ink-2">
            <li>Open an endpoint. Its address, headers and body are already filled in with real records of business A.</li>
            <li>Press “Run all checks”, or “Send” on one check. The answer appears under it, with what was expected.</li>
            <li>Read the answer, then press OK or Bug. The bug text is written for you; add to it if needed.</li>
            <li>If a value is marked as missing, make that record first, or type the value yourself.</li>
          </ol>
        </div>
      </div>
    </div>
  );
}
