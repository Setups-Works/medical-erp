"use client";

import Link from "next/link";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Skeleton, formatCount } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useItemProposalHome, useSetItemProposals } from "../onboardQueries";

/** Says whether a bill can be read with AI here and, when not, exactly what is missing and who can put it right (MKT-09). */
export function AiReadiness() {
  const home = useItemProposalHome(true);
  const set = useSetItemProposals();
  if (home.isPending) return <Skeleton className="h-16" />;
  if (home.isError) {
    // An older server doesn't have this yet; medicines can still be added by hand.
    return isApiError(home.error) && home.error.status === 404
      ? <Callout tone="warning" data-testid="ai-onboard-old-server">The server you are connected to can&rsquo;t read bills with AI yet. You can still add the medicines on a bill by hand below.</Callout>
      : <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void home.refetch()}>Try again</Button>}>{problemMessage(home.error, "Couldn't check whether AI reading is on.")}</Callout>;
  }
  const h = home.data;
  if (!h.providerReady) {
    return (
      <Callout tone="warning" data-testid="ai-onboard-no-provider">
        AI reading isn&rsquo;t set up on this server: it needs a key and a model from an AI provider (MENO_AI_GROQ_API_KEY and MENO_AI_MODEL in the server&rsquo;s settings). Ask whoever runs the server to add them. Until then, add the medicines by hand below.
      </Callout>
    );
  }
  if (!h.assistantOn) {
    return (
      <Callout tone="info" data-testid="ai-onboard-assistant-off">
        {h.mayEnable ? <>Switch the AI assistant on first, under <Link className="underline" href="/admin/assistant/">Assistant settings</Link>. Until then, add the medicines by hand below.</> : "The AI assistant is off. The business owner can switch it on under Assistant settings. Until then, add the medicines by hand below."}
      </Callout>
    );
  }
  const change = (enabled: boolean, label: string) => <Button variant="outline" size="sm" loading={set.isPending} onClick={() => set.mutate(enabled)} data-testid="ai-onboard-switch">{label}</Button>;
  return (
    <div className="flex flex-col gap-2">
      {h.enabled ? (
        <Callout tone="info" data-testid="ai-onboard-ready" action={h.mayEnable ? change(false, "Switch off") : undefined}>
          {`AI reading is on. ${formatCount(h.questionsLeft ?? 0)} AI questions left today; one reads up to ${formatCount(h.linesPerQuestion ?? 0)} medicines. It only proposes: you check and add each medicine.`}
        </Callout>
      ) : (
        <Callout tone="info" data-testid="ai-onboard-off" action={h.mayEnable ? change(true, "Switch on") : undefined}>
          {h.explanation} {!h.mayEnable && "Only the business owner can switch it on."}
        </Callout>
      )}
      {set.isError && <Callout tone="critical">{problemMessage(set.error, "Couldn't change this. Try again.")}</Callout>}
    </div>
  );
}
