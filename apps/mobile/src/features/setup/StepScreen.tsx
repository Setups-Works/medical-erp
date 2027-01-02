import type { Checklist } from "@marunthagam/api-client";
import { useFocusEffect } from "expo-router";
import { createContext, useCallback, useContext } from "react";
import { BackHandler, View, StyleSheet } from "react-native";
import { problemMessage } from "@/api/problem";
import { Button, Callout, Card, Header, ListRow, Screen, Section, Skeleton, Text } from "@/ui";
import { type Page, STEPS, stepDone, stepOf } from "./steps";

export type Way = { page: Page; checklist: Checklist; go: (page: Page) => void; /** After saving: to the next page that is not done. */ next: () => Promise<void>; back: () => void };
const WayContext = createContext<Way | null>(null);
export const WayProvider = WayContext.Provider;
export function useWay(): Way {
  const way = useContext(WayContext);
  if (!way) throw new Error("outside Set up my shop");
  return way;
}

type Props = {
  title: string;
  sub: string;
  children?: React.ReactNode;
  /** What went wrong when saving, above the form. */
  problem?: string | null;
  /** What this page needs from the server first. */
  wait?: readonly { isPending: boolean; error: unknown; data: unknown; refetch: () => Promise<unknown> }[];
  button?: string;
  busy?: boolean;
  onContinue: () => void;
};

/** One page of the set-up: what it asks, then what is done and what comes next, and one button. */
export function StepScreen({ title, sub, children, problem, wait = [], button = "Continue", busy, onContinue }: Props) {
  const { page, checklist, go, back } = useWay();
  useFocusEffect(
    useCallback(() => {
      // Android's back button goes one page back, only while this screen is in front.
      const pressed = BackHandler.addEventListener("hardwareBackPress", () => {
        back();
        return true;
      });
      return () => pressed.remove();
    }, [back]),
  );
  const at = stepOf(page);
  const failed = wait.find((q) => q.error && q.data === undefined);
  const loading = !failed && wait.some((q) => q.isPending);
  const done = STEPS.map((s, i) => ({ ...s, i })).filter(({ i }) => i !== at && stepDone(i, checklist));
  const coming = STEPS.map((s, i) => ({ ...s, i })).filter(({ i }) => i > at && !stepDone(i, checklist));
  return (
    <Screen aboveBar header={<Header title="Set up my shop" sub={`Step ${at + 1} of ${STEPS.length}`} onBack={back} />} footer={loading || failed ? null : <Button size="lg" block title={button} loading={busy} onPress={onContinue} />}>
      <View style={styles.words}>
        <Text variant="heading" accessibilityRole="header">
          {title}
        </Text>
        <Text color="ink3">{sub}</Text>
      </View>
      {problem ? <Callout tone="critical">{problem}</Callout> : null}
      {failed ? (
        <>
          <Callout tone="critical">{problemMessage(failed.error, "Couldn't load this step.")}</Callout>
          <Button variant="outline" title="Try again" onPress={() => void Promise.all(wait.map((q) => q.refetch()))} />
        </>
      ) : loading ? (
        [0, 1, 2].map((i) => <Skeleton key={i} height={64} />)
      ) : (
        children
      )}
      {done.length ? (
        <Section title="Done">
          <Card list>
            {done.map((s) => (
              <ListRow key={s.title} icon="check" iconColor="success" title={s.title} onPress={() => go(s.pages[0]!)} />
            ))}
          </Card>
        </Section>
      ) : null}
      {coming.length ? (
        <Section title="Next">
          <Card list>
            {coming.map((s) => (
              <ListRow key={s.title} icon={s.icon} title={s.title} />
            ))}
          </Card>
        </Section>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({ words: { gap: 2 } });
