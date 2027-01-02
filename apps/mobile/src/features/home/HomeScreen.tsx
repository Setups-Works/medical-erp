import { type Href, router } from "expo-router";
import { useState } from "react";
import { StyleSheet, View } from "react-native";
import { problemMessage } from "@/api/problem";
import { useSession } from "@/api/session";
import { BranchSheet } from "@/access/BranchSheet";
import { useBranches } from "@/access/branch";
import { EntryRow } from "@/access/EntryRow";
import { useAccess } from "@/access/queries";
import { PushOffer } from "@/features/alerts/PushOffer";
import { useOutbox } from "@/offline/outbox";
import { SavedNote } from "@/offline/SavedNote";
import { WaitingSheet } from "@/offline/WaitingSheet";
import { useTheme } from "@/theme/ThemeProvider";
import { Button, Callout, Card, Empty, Header, ListRow, Screen, Section, type Tile, Tiles } from "@/ui";
import { CounterCards, LastBills } from "./CounterCards";
import { greeting, today } from "./greeting";
import { OwnerCards } from "./OwnerCards";
import { useHome, useUnread } from "./queries";
import { SetUpNote } from "./SetUpNote";
import { todosFor } from "./todo";
import { DeliveryCards, DeskCards, RouteCards } from "./WholesaleCards";

/** What a card does when it is pressed: nothing when this person, or this build, does not have the screen behind it. */
export type Open = (path: string) => (() => void) | undefined;

/**
 * The first screen: this person's own figures and work (MOB-08). `homeParts` decides which cards, from permissions and the business's
 * edition. Somebody without any figures gets their part of the menu instead.
 */
export function HomeScreen() {
  const { person } = useSession();
  const { menu, savedAt, refetch, offers } = useAccess();
  const { branch, canChoose, mustChoose } = useBranches();
  const { entries: unsent } = useOutbox();
  const home = useHome();
  const [later, setLater] = useState(false);
  const [choosing, setChoosing] = useState(false);
  const [waiting, setWaiting] = useState(false);
  const now = new Date();
  const { parts, figures } = home;
  const open: Open = (path) => (offers(path) ? () => router.navigate(path as Href) : undefined);

  const newBill = open("/bill/new");
  const shortcuts: Tile[] = [
    // Who has the owner's figures first finds New bill here, and everybody else above everything.
    { label: "New bill", icon: "receipt" as const, onPress: parts.owner ? newBill : undefined },
    { label: "Returns", icon: "return" as const, onPress: newBill && open("/returns/new") },
    { label: "Order stock", icon: "shopping-cart" as const, onPress: newBill && open("/distributors") },
  ].flatMap(({ onPress, ...t }) => (onPress ? [{ ...t, onPress }] : []));

  const todos = todosFor(
    { approvals: figures.approvals.data?.data, overLimit: figures.credit.data?.data.overLimit, held: figures.held.data?.data, expiry: figures.expiry.data?.data, lowStock: figures.lowStock.data?.data },
    offers("/distributors"),
  );
  const hasFigures = parts.owner || parts.counter || parts.desk || parts.route || parts.deliveries;
  const entries = [...menu.bar, ...menu.more];
  const place = branch?.name ?? (canChoose ? "All branches" : undefined);
  const sub = [today(now), place, figures.route.data?.data.route].filter(Boolean).join(" · ");

  return (
    <Screen
      aboveBar
      onRefresh={() => Promise.all([refetch(), home.refetch()])}
      header={<Header title={greeting(now, person?.fullName)} sub={sub} subAction={canChoose ? { label: "Switch branch", onPress: () => setChoosing(true) } : undefined} right={offers("/alerts") ? <Bell /> : undefined} />}
    >
      <SavedNote at={home.savedAt ?? savedAt} />
      <SetUpNote />
      <PushOffer />
      {home.error ? (
        <>
          <Callout tone="critical">{problemMessage(home.error, "Couldn’t load the figures.")}</Callout>
          <Button variant="outline" title="Try again" onPress={() => void home.refetch()} />
        </>
      ) : null}

      {parts.owner ? <OwnerCards home={home} open={open} /> : null}
      {newBill && !parts.owner ? <Button size="lg" block icon="plus" title="New bill" onPress={newBill} /> : null}
      {parts.counter ? <CounterCards home={home} open={open} everyBranch={canChoose && !!branch} /> : null}
      {shortcuts.length ? <Tiles tiles={shortcuts} /> : null}
      {parts.desk ? <DeskCards home={home} open={open} /> : null}
      {parts.route ? <RouteCards home={home} open={open} alone={!parts.owner && !parts.desk && !parts.counter} /> : null}
      {parts.deliveries ? <DeliveryCards home={home} open={open} /> : null}

      {todos.length || unsent.length ? (
        <Section title={parts.owner || parts.desk ? "Needs attention" : "To do"}>
          <Card list>
            {unsent.length ? <ListRow icon="upload" title={`${unsent.length} waiting to send`} sub={unsent.some((e) => e.problem) ? "Something needs your attention" : "Sends when there is a signal"} onPress={() => setWaiting(true)} /> : null}
            {todos.map((t) => (
              <ListRow key={t.key} icon={t.icon} iconColor={t.color} title={t.title} sub={t.sub} onPress={open(t.path)} />
            ))}
          </Card>
        </Section>
      ) : null}
      {parts.lastBills ? <LastBills home={home} open={open} /> : null}

      {hasFigures ? null : entries.length ? (
        <Card list>
          {entries.map((e) => (
            <EntryRow key={e.key} entry={e} />
          ))}
        </Card>
      ) : (
        <Empty title="There is nothing for you in the app yet. Use Marunthagam on the web, or ask the business owner for access." />
      )}
      <WaitingSheet open={waiting} onClose={() => setWaiting(false)} />
      <BranchSheet
        open={choosing || (mustChoose && !later)}
        onClose={() => {
          setChoosing(false);
          setLater(true);
        }}
      />
    </Screen>
  );
}

/** Alerts, with a dot while something is unread. */
function Bell() {
  const { colors } = useTheme();
  const unread = useUnread();
  return (
    <View>
      <Button variant="outline" icon="bell" label={unread ? `Alerts, ${unread} unread` : "Alerts"} onPress={() => router.navigate("/alerts" as Href)} />
      {unread ? <View pointerEvents="none" style={[styles.dot, { backgroundColor: colors.critical, borderColor: colors.raised }]} /> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  dot: { position: "absolute", top: 9, right: 10, width: 10, height: 10, borderRadius: 5, borderWidth: 2 },
});
