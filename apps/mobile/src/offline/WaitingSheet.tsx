import { useState } from "react";
import { StyleSheet, View } from "react-native";
import { Button, Callout, Card, Empty, ListRow, Sheet, StatusText, useToast } from "@/ui";
import { ago } from "./SavedNote";
import { KINDS } from "./kinds";
import { type Entry, outbox, useOutbox } from "./outbox";

/** For the More screen: "2 waiting · 1 needs attention". */
export function waitingWords(entries: readonly Entry[]): string {
  const stuck = entries.filter((e) => e.problem).length;
  const waiting = entries.length - stuck;
  return [waiting ? `${waiting} waiting` : "", stuck ? `${stuck} ${stuck === 1 ? "needs" : "need"} attention` : ""].filter(Boolean).join(" · ") || "Nothing is waiting";
}

/** For the question before signing out; empty when everything was sent. */
export const unsentWarning = ({ length }: readonly Entry[], lasting: boolean) =>
  !length
    ? ""
    : `Not sent yet: ${length}. ${lasting ? "What is not sent stays on this phone, and goes when you sign in here again." : "In Expo Go it is lost when the app closes."}`;

/** What this person made on the phone that the server does not have yet, and what it refused. */
export function WaitingSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { entries, sending, lasting, lost } = useOutbox();
  const [removing, setRemoving] = useState<Entry | null>(null);
  const toast = useToast();
  const attempt = (job: Promise<unknown>) => void job.catch(() => toast({ text: "Couldn't open what is saved on this phone. Try again.", tone: "critical" }));
  const close = () => {
    setRemoving(null);
    onClose();
  };

  // In the same sheet: a phone can't always open a second one while the first is closing.
  if (removing) {
    const maybeThere = removing.attempts > 0 && !removing.problem;
    const remove = () => {
      setRemoving(null);
      attempt(outbox.remove(removing.id));
    };
    return (
      <Sheet
        open={open}
        onClose={close}
        title={`Remove ${removing.label}?`}
        description={maybeThere ? "It was tried, and the answer was lost. The server may already have it, so check before you enter it again." : "It is deleted from this phone and never sent."}
      >
        <Button block variant="destructive" title="Remove" onPress={remove} />
        <Button block variant="outline" title="Keep it" onPress={() => setRemoving(null)} />
      </Sheet>
    );
  }

  return (
    <Sheet
      open={open}
      onClose={close}
      title="Waiting to be sent"
      description="Made on this phone. Each one is saved once, however often it is sent."
      footer={entries.some((e) => !e.problem) ? <Button block icon="upload" title="Send now" loading={!!sending} onPress={() => attempt(outbox.now())} /> : undefined}
    >
      {lasting ? null : <Callout tone="warning">Not saved in Expo Go: this is lost when the app closes.</Callout>}
      {lost ? <Callout tone="critical">Work saved on this phone before could not be read. Check your latest entries on the web.</Callout> : null}
      {entries.map((e) => (
        <Card key={e.id} list>
          <ListRow
            title={e.label}
            sub={`${KINDS[e.kind].name} · ${ago(e.madeAt)}`}
            right={sending === e.id ? <StatusText tint="blue">Sending</StatusText> : e.problem ? <StatusText tint="red">Needs attention</StatusText> : <StatusText tint="amber">Waiting</StatusText>}
          />
          <View style={styles.below}>
            {e.problem ? <Callout tone="critical">{e.problem.message}</Callout> : null}
            <View style={styles.actions}>
              {e.problem ? <Button size="sm" variant="outline" title="Try again" label={`Try again: ${e.label}`} onPress={() => attempt(outbox.retry(e.id))} /> : null}
              <Button size="sm" variant="ghost" title="Remove" label={`Remove: ${e.label}`} disabled={sending === e.id} onPress={() => setRemoving(e)} />
            </View>
          </View>
        </Card>
      ))}
      {entries.length ? null : <Empty title="Everything was sent." />}
    </Sheet>
  );
}

const styles = StyleSheet.create({
  below: { gap: 8, paddingHorizontal: 14, paddingVertical: 8 },
  actions: { flexDirection: "row", flexWrap: "wrap", justifyContent: "flex-end", gap: 8 },
});
