"use client";

import Link from "next/link";
import { Callout, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSandbox } from "@/features/sandbox/queries";

/** Where to try the API without touching real data: the practice copy (PLT-38). */
export function PortalPractice() {
  const sandbox = useSandbox();
  const canMake = usePermissions().has("tenancy.sandbox.manage");
  const d = sandbox.data;
  return (
    <div className="flex max-w-[680px] flex-col gap-4 text-[13.5px] text-ink-2" data-testid="portal-practice">
      <p>The practice copy is a separate business with your medicines, tax rates and settings, but no customers, stock or bills. Nothing is emailed or texted from it. Its address is the same; only the key decides which business a call reaches.</p>
      {sandbox.isPending && <Skeleton className="h-16" />}
      {sandbox.isError && <Callout tone="critical">{problemMessage(sandbox.error, "Couldn’t check the practice copy.")}</Callout>}
      {d?.practiceCopy && <Callout tone="success" title="You are in the practice copy">Keys and webhooks you make here reach practice data only.</Callout>}
      {d && !d.practiceCopy && d.exists && <Callout tone="success" title="Your practice copy is ready">{`Sign in with ${d.ownerEmail}, then make a key there.`}</Callout>}
      {d && !d.practiceCopy && !d.exists && (canMake ? <Callout tone="info" title="No practice copy yet"><Link className="underline underline-offset-2" href="/admin/sandbox/">Make the practice copy</Link></Callout> : <Callout tone="info">Ask the business owner to make the practice copy.</Callout>)}
      <ol className="flex list-decimal flex-col gap-1.5 pl-5">
        <li>Sign in to the practice copy and make an API key there.</li>
        <li>Build and test your program with that key. Webhooks work there too.</li>
        <li>When it works, make a key in the real business and change only the key ID and secret.</li>
      </ol>
    </div>
  );
}
