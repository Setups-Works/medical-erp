import { router } from "expo-router";
import { useState } from "react";
import { BranchSheet } from "@/access/BranchSheet";
import { useBranches } from "@/access/branch";
import { EntryRow } from "@/access/EntryRow";
import type { Group } from "@/access/menu";
import { useAccess } from "@/access/queries";
import { useSession } from "@/api/session";
import { useOutbox } from "@/offline/outbox";
import { WaitingSheet, waitingWords } from "@/offline/WaitingSheet";
import { Card, Header, ListRow, Screen, Section, Text } from "@/ui";

const GROUPS: readonly Group[] = ["Sell", "Buy and stock", "Field and delivery", "Money and reports"];

/** Everything this person may open that did not fit in the bar, then the branch and their account. */
export function MoreScreen() {
  const { person, identifier } = useSession();
  const { menu, refetch } = useAccess();
  const { branch, canChoose } = useBranches();
  const { entries } = useOutbox();
  const [choosing, setChoosing] = useState(false);
  const [waiting, setWaiting] = useState(false);
  return (
    <Screen aboveBar header={<Header title="More" />} onRefresh={refetch}>
      {GROUPS.map((group) => {
        const entries = menu.more.filter((e) => e.group === group);
        return entries.length ? (
          <Section key={group} title={group}>
            <Card list>
              {entries.map((e) => (
                <EntryRow key={e.key} entry={e} />
              ))}
            </Card>
          </Section>
        ) : null;
      })}
      <Section title="This phone">
        <Card list>
          {canChoose ? <ListRow icon="building" title="Branch" right={<Text color="ink3">{branch?.name ?? "All branches"}</Text>} onPress={() => setChoosing(true)} /> : null}
          <ListRow icon="upload" iconColor={entries.some((e) => e.problem) ? "critical" : undefined} title="Waiting to be sent" sub={waitingWords(entries)} onPress={() => setWaiting(true)} />
          <ListRow icon="user" title="My account" sub={person?.fullName || identifier} onPress={() => router.navigate("/account")} />
        </Card>
      </Section>
      <WaitingSheet open={waiting} onClose={() => setWaiting(false)} />
      <BranchSheet open={choosing} onClose={() => setChoosing(false)} />
    </Screen>
  );
}
