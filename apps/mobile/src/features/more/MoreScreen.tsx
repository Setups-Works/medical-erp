import { router } from "expo-router";
import { useState } from "react";
import { StyleSheet, View } from "react-native";
import { BranchSheet } from "@/access/BranchSheet";
import { useBranches } from "@/access/branch";
import { EntryRow } from "@/access/EntryRow";
import type { Group } from "@/access/menu";
import { useAccess } from "@/access/queries";
import { useSession } from "@/api/session";
import { SignOutSection } from "@/features/account/SignOutSection";
import { useMyLanguage } from "@/language/language";
import { LanguageSheet } from "@/language/LanguageSheet";
import { useOutbox } from "@/offline/outbox";
import { WaitingSheet, waitingWords } from "@/offline/WaitingSheet";
import { chooseTheme, THEMES, useThemeChoice } from "@/theme/choice";
import { Avatar, Card, ChoiceSheet, Header, ListRow, Screen, Section, Text } from "@/ui";
import { roleWords } from "./roleWords";

const GROUPS: readonly Group[] = ["Sell", "Buy and stock", "Field and delivery", "Money and reports"];

/** Everything this person may open that did not fit in the bar, then what they choose for themselves on this phone (MOB-09). */
export function MoreScreen() {
  const { person, identifier } = useSession();
  const { menu, roles, businessName, refetch } = useAccess();
  const { branch, canChoose } = useBranches();
  const { entries } = useOutbox();
  const language = useMyLanguage();
  const mine = language.data?.data;
  const theme = useThemeChoice();
  const [open, setOpen] = useState<"branch" | "language" | "theme" | "waiting" | null>(null);
  const close = () => setOpen(null);
  const name = person?.fullName || identifier;
  const about = [roleWords(roles), businessName].filter(Boolean).join(" · ") || person?.email;
  return (
    <Screen aboveBar header={<Header title="More" />} onRefresh={() => Promise.all([refetch(), language.refetch()])}>
      <Card>
        <View accessible style={styles.person}>
          <Avatar name={name} />
          <View style={styles.words}>
            <Text variant="heading">{name}</Text>
            {about ? <Text variant="small" color="ink3">{about}</Text> : null}
          </View>
        </View>
      </Card>
      {GROUPS.map((group) => {
        const inGroup = menu.more.filter((e) => e.group === group);
        return inGroup.length ? (
          <Section key={group} title={group}>
            <Card list>
              {inGroup.map((e) => (
                <EntryRow key={e.key} entry={e} />
              ))}
            </Card>
          </Section>
        ) : null;
      })}
      <Section title="This phone">
        <Card list>
          {canChoose ? <ListRow icon="building" title="Branch" right={<Text color="ink3">{branch?.name ?? "All branches"}</Text>} onPress={() => setOpen("branch")} /> : null}
          {(mine?.choices?.length ?? 0) > 1 ? <ListRow icon="languages" title="Language" right={<Text color="ink3">{mine?.choices?.find((c) => c.code === mine.language)?.label ?? ""}</Text>} onPress={() => setOpen("language")} /> : null}
          <ListRow icon="sun-moon" title="Light or dark" right={<Text color="ink3">{THEMES.find((t) => t.value === theme)?.label}</Text>} onPress={() => setOpen("theme")} />
          <ListRow icon="upload" iconColor={entries.some((e) => e.problem) ? "critical" : undefined} title="Waiting to be sent" sub={waitingWords(entries)} onPress={() => setOpen("waiting")} />
          <ListRow icon="smartphone" title="Where you are signed in" sub="Sign a lost phone or computer out" onPress={() => router.navigate("/devices")} />
          <ListRow icon="user" title="My account" sub="Unlocking and notifications" onPress={() => router.navigate("/account")} />
        </Card>
      </Section>
      <SignOutSection />
      <WaitingSheet open={open === "waiting"} onClose={close} />
      <BranchSheet open={open === "branch"} onClose={close} />
      <LanguageSheet open={open === "language"} onClose={close} />
      <ChoiceSheet
        open={open === "theme"}
        onClose={close}
        title="Light or dark"
        value={theme}
        options={THEMES}
        onChoose={(v) => {
          chooseTheme(v);
          close();
        }}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  person: { flexDirection: "row", alignItems: "center", gap: 12 },
  words: { flex: 1, gap: 2 },
});
