"use client";

import { useState } from "react";
import { Tag } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";

const ROLES = [{ value: "owner", label: "Owner" }, { value: "pharmacist", label: "Pharmacist" }, { value: "counter", label: "Billing operator" }, { value: "accounts", label: "Accountant" }] as const;
type Id = (typeof ROLES)[number]["value"];
type Level = "yes" | "ask" | "no";
/* A sample set-up; every business decides its own. Order: owner, pharmacist, counter, accountant. */
const ACTIONS: { t: string; l: Record<Id, Level> }[] = [
  { t: "Make a bill", l: { owner: "yes", pharmacist: "yes", counter: "yes", accounts: "no" } },
  { t: "Discount above 10%", l: { owner: "yes", pharmacist: "ask", counter: "ask", accounts: "no" } },
  { t: "Change stock", l: { owner: "yes", pharmacist: "ask", counter: "no", accounts: "no" } },
  { t: "See purchase cost", l: { owner: "yes", pharmacist: "no", counter: "no", accounts: "yes" } },
  { t: "Open prescriptions", l: { owner: "no", pharmacist: "yes", counter: "no", accounts: "no" } },
  { t: "Post a journal", l: { owner: "yes", pharmacist: "no", counter: "no", accounts: "yes" } },
  { t: "Export GST files", l: { owner: "yes", pharmacist: "no", counter: "no", accounts: "yes" } },
  { t: "Invite staff", l: { owner: "yes", pharmacist: "no", counter: "no", accounts: "no" } },
];
const TEXT: Record<Level, string> = { yes: "Allowed", ask: "Asks for approval", no: "Hidden" };

export function RolesDemo() {
  const [role, setRole] = useState<Id>("counter");
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <Segmented label="Role" options={ROLES} value={role} onChange={setRole} />
      <ul className="mt-6 grid gap-2 md:grid-cols-2" aria-live="polite">
        {ACTIONS.map((a, i) => {
          const l = a.l[role];
          return (
            <li key={a.t} style={{ transitionDelay: `${i * 25}ms` }} className={cn("flex min-h-[62px] items-center justify-between gap-3 rounded-row px-4 text-[16px] transition-[background-color,color] duration-300", l === "no" ? "text-ink-3" : "bg-paper font-medium")}>
              {a.t}<Tag tone={l === "yes" ? "green" : l === "ask" ? "amber" : "plain"}>{TEXT[l]}</Tag>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
