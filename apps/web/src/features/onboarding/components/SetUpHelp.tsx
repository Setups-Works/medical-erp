"use client";

import Link from "next/link";
import { Button, Callout, Card, Icon, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { NOT_BUILT_ITEMS } from "../help";
import { useHelp } from "../queries";
import { useServerClock } from "../useServerClock";
import { HelpAccessCard } from "./HelpAccessCard";
import { HelpActivityCard } from "./HelpActivityCard";
import { HelpCallCard } from "./HelpCallCard";

const VIEW = "tenancy.help.view";
const MANAGE = "tenancy.help.manage";

/**
 * /onboarding/help (AUT-14): the owner's side of assisted set-up. A call request, and consent for Marunthagam support (or the
 * partner named at sign-up) to view or assist for a limited time. Consent is only recorded: no support tool uses it yet,
 * and the page says so. Chat is a configured link. Not a set-up step: no Skip, no Continue.
 */
export function SetUpHelp() {
  const permissions = usePermissions();
  const mayView = permissions.has(VIEW);
  const canManage = permissions.has(MANAGE);
  const help = useHelp(mayView);
  const now = useServerClock(help.data?.serverTime, help.dataUpdatedAt);
  const noAccess = !permissions.isPending && !mayView;
  const loading = permissions.isPending || (mayView && help.isPending);
  const data = help.data;

  return (
    <div className="flex flex-col">
      <PageHeader
        eyebrow="Set-up help"
        title="Set-up help"
        description="Book a call, or let Marunthagam support help you for a limited time. You decide what they may do, and you can stop it whenever you like."
        actions={
          <Link href="/onboarding/" className="inline-flex h-8 items-center gap-1.5 rounded-ctl px-3 text-[13px] text-ink-2 hover:bg-hover hover:text-ink pointer-coarse:h-10">
            <Icon name="arrow-left" />
            Back to checklist
          </Link>
        }
      />
      {noAccess ? (
        <Callout tone="warning">Only the business owner can use set-up help. Ask the owner if you need a hand.</Callout>
      ) : help.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void help.refetch()}>Try again</Button>}>
          {problemMessage(help.error, "Couldn't load set-up help.")}
        </Callout>
      ) : loading || !data ? (
        <Card className="flex flex-col gap-4" aria-busy="true">
          <Skeleton className="h-9" />
          <Skeleton className="h-9" />
          <Skeleton className="h-9 w-2/3" />
        </Card>
      ) : (
        <div className="flex flex-col gap-6">
          <HelpCallCard help={data} canManage={canManage} />
          <HelpAccessCard help={data} canManage={canManage} now={now} />
          <HelpActivityCard help={data} />
          <Card className="flex flex-col gap-2" data-testid="help-chat">
            <h2 className="text-[15px] font-medium text-ink">Chat</h2>
            {data.chat?.available && data.chat.url ? (
              <a href={data.chat.url} target="_blank" rel="noopener noreferrer" className="self-start text-[13.5px] underline underline-offset-4" data-testid="help-chat-link">
                Open support chat
              </a>
            ) : (
              <p className="text-[13.5px] text-ink-2">Chat is not available yet. Ask for a set-up call above instead.</p>
            )}
          </Card>
          <Callout tone="info" title="Not built yet">
            <ul className="flex list-disc flex-col gap-1 pl-4" data-testid="help-not-built">
              {NOT_BUILT_ITEMS.map((t) => (
                <li key={t}>{t}</li>
              ))}
            </ul>
          </Callout>
        </div>
      )}
    </div>
  );
}
