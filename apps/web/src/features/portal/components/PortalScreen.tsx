"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { Button, Callout, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { isSignedOut, usePortalMe, usePortalSignOut } from "../queries";
import { PortalLinkForm } from "./PortalLinkForm";
import { PortalNewOrder } from "./PortalNewOrder";
import { PortalOrders } from "./PortalOrders";
import { PortalOutstandingTab } from "./PortalOutstandingTab";
import { PortalShell } from "./PortalShell";
import { PortalSignInForm } from "./PortalSignInForm";

/**
 * /portal (WHS-10): a distributor's customer, who is not a Marunthagam user, orders at its own rates and sees stock, schemes, its
 * orders and what it owes. `?link=` is the one-time link that sets the password; after that the shop code signs in.
 */
export function PortalScreen() {
  const router = useRouter();
  const link = useSearchParams().get("link") ?? "";
  const me = usePortalMe(!link);
  const signOut = usePortalSignOut();
  const [tab, setTab] = useState("order");
  const [openId, setOpenId] = useState<string | null>(null);

  if (link)
    return (
      <PortalShell narrow>
        <PortalLinkForm token={link} onDone={() => router.replace("/portal/")} />
      </PortalShell>
    );
  if (isSignedOut(me.error))
    return (
      <PortalShell narrow>
        <PortalSignInForm />
      </PortalShell>
    );
  if (me.isError)
    return (
      <PortalShell narrow>
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void me.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(me.error, "Couldn't open the portal.")}
        </Callout>
        <Button variant="ghost" className="mt-3" onClick={() => signOut.mutate()}>
          Sign out
        </Button>
      </PortalShell>
    );
  if (!me.data)
    return (
      <PortalShell>
        <Skeleton className="h-48" />
      </PortalShell>
    );
  return (
    <PortalShell me={me.data} onSignOut={() => signOut.mutate()} signingOut={signOut.isPending}>
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Retailer portal">
          <TabsTrigger value="order">New order</TabsTrigger>
          <TabsTrigger value="orders">Your orders</TabsTrigger>
          <TabsTrigger value="outstanding">Outstanding</TabsTrigger>
        </TabsList>
        {/* Kept mounted, so looking at an earlier order doesn't lose the one being typed. */}
        <TabsContent value="order" forceMount className="data-[state=inactive]:hidden">
          <PortalNewOrder
            distributor={me.data.distributorName ?? ""}
            maxLines={me.data.maxLines ?? 0}
            onPlaced={(id) => {
              setTab("orders");
              setOpenId(id);
            }}
          />
        </TabsContent>
        <TabsContent value="orders">
          <PortalOrders distributor={me.data.distributorName ?? ""} openId={openId} onOpen={setOpenId} />
        </TabsContent>
        <TabsContent value="outstanding">
          <PortalOutstandingTab />
        </TabsContent>
      </Tabs>
    </PortalShell>
  );
}
