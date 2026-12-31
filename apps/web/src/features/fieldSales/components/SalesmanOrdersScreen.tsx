"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Button, Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, Wordmark } from "@marunthagam/ui";
import { useOnline } from "@/hooks/useOnline";
import { usePermissions } from "@/hooks/usePermissions";
import { keepPageForOffline } from "@/lib/offlinePage";
import { problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { useFieldMe, useSendWhenOnline, useWaitingVisits } from "../queries";
import { CustomerVisit } from "./CustomerVisit";
import { MyDayTab } from "./MyDayTab";
import { TeamTab } from "./TeamTab";
import { VisitsTab } from "./VisitsTab";
import { WaitingTab } from "./WaitingTab";

/**
 * /wholesale/salesman-orders (MOB-02). A salesman's own customers by route, their credit and prices, visits and orders, also
 * without a connection from the day saved on the phone. Managers see every salesman. Needs fieldsales.visit.manage and a login
 * linked to a salesman; the team needs fieldsales.team.view. Without a connection and a sign-in it opens in its own frame.
 */
export function SalesmanOrdersScreen() {
  const user = useSessionUser();
  const permissions = usePermissions();
  const connected = useOnline();
  useEffect(() => keepPageForOffline(), []);
  if (!user)
    return (
      <div className="mx-auto min-h-dvh w-full max-w-[1240px] bg-paper px-4 pt-4 pb-12 md:px-8">
        <Wordmark size={26} />
        <Callout className="my-4">
          {connected ? "Marunthagam can't be reached, or you are signed out." : "No connection."} You can see the day saved on this phone and take orders. They are sent when you are back online and signed in.
        </Callout>
        <Work />
      </div>
    );
  if (!permissions.isPending && !permissions.isError && !permissions.has("fieldsales.visit.manage"))
    return (
      <div className="flex flex-col gap-4" data-testid="field-denied">
        <PageHeader eyebrow="Wholesale" title="Salesman orders" />
        <Callout tone="warning">You don&rsquo;t have permission to take field orders. Ask the business owner if you need it.</Callout>
      </div>
    );
  return <Work />;
}

function Work() {
  const signedIn = useSessionUser() !== null;
  const me = useFieldMe();
  const waiting = useWaitingVisits();
  const [tab, setTab] = useState<string | null>(null);
  const [visiting, setVisiting] = useState<{ id: string; name: string } | null>(null);
  useSendWhenOnline((r) => {
    if (r.sent) toast.success(r.sent === 1 ? "1 waiting visit sent." : `${r.sent} waiting visits sent.`);
    if (r.refused) toast.error("A waiting visit needs you. Look under Waiting.");
  });
  const who = me.data?.data;
  const count = waiting.data?.length ?? 0;

  if (visiting && who)
    return <CustomerVisit customer={visiting} me={who} onClose={() => setVisiting(null)} />;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Wholesale" title="Salesman orders" description={who?.salesmanName ? `Working as ${who.salesmanName}.` : "Visits and orders taken at the customer's shop."} />
      {me.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void me.refetch()}>
              Try again
            </Button>
          }
        >
          {signedIn ? problemMessage(me.error, "Couldn't load your day.") : "No day is saved on this phone. Connect and sign in to load it."}
        </Callout>
      ) : !who ? (
        <Skeleton className="h-48" />
      ) : (
        <>
          {!who.salesmanId && (
            <Callout tone={who.canLinkLogins ? "info" : "warning"} data-testid="field-not-linked">
              {who.canLinkLogins ? "Your login isn't linked to a salesman, so you have no customers of your own here. Link logins under Team." : "Your login isn't linked to a salesman yet. Ask the owner to link it."}
            </Callout>
          )}
          <Tabs value={tab ?? (who.salesmanId || !who.canSeeTeam ? "day" : "team")} onValueChange={setTab}>
            <TabsList aria-label="Salesman orders">
              {who.salesmanId && <TabsTrigger value="day">My day</TabsTrigger>}
              {who.salesmanId && signedIn && <TabsTrigger value="visits">My visits</TabsTrigger>}
              {(who.salesmanId || count > 0) && <TabsTrigger value="waiting">{count ? `Waiting (${count})` : "Waiting"}</TabsTrigger>}
              {who.canSeeTeam && signedIn && <TabsTrigger value="team">Team</TabsTrigger>}
            </TabsList>
            {who.salesmanId && (
              <TabsContent value="day">
                <MyDayTab me={who} onVisit={setVisiting} />
              </TabsContent>
            )}
            <TabsContent value="visits">
              <VisitsTab filter={{ team: false }} />
            </TabsContent>
            <TabsContent value="waiting">
              <WaitingTab />
            </TabsContent>
            <TabsContent value="team">
              <TeamTab canLink={who.canLinkLogins ?? false} today={who.today ?? ""} />
            </TabsContent>
          </Tabs>
        </>
      )}
    </div>
  );
}
