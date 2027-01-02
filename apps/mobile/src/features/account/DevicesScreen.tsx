import { formatInstantInZone } from "@marunthagam/ui/format";
import { deviceName, isPhone } from "@marunthagam/ui/sessions";
import { router } from "expo-router";
import { problemMessage } from "@/api/problem";
import { Badge, Button, Callout, Card, Empty, Header, ListRow, Screen, Skeleton } from "@/ui";
import { useEndOtherSessions, useEndSession, useSessions } from "./sessions";

const ZONE = "Asia/Kolkata";

/** Where you are signed in (PLT-11): sign a lost or shared phone or computer out. */
export function DevicesScreen() {
  const sessions = useSessions();
  const end = useEndSession();
  const endOthers = useEndOtherSessions();
  const items = sessions.data?.items ?? [];
  // A server older than the app does not say which one is this phone; ending "the others" would then end this one too.
  const others = items.some((s) => s.current) ? items.filter((s) => !s.current).map((s) => s.id ?? "") : [];
  const busy = end.isPending || endOthers.isPending;
  return (
    <Screen aboveBar header={<Header title="Where you are signed in" onBack={() => router.navigate("/more")} />} onRefresh={sessions.refetch}>
      {endOthers.isError ? <Callout tone="critical">{problemMessage(endOthers.error, "Couldn't sign the other sessions out.")}</Callout> : null}
      {end.isError ? <Callout tone="critical">{problemMessage(end.error, "Couldn't sign that session out.")}</Callout> : null}
      {sessions.isPending ? (
        <Skeleton height={140} />
      ) : sessions.isError ? (
        <>
          <Callout tone="critical">{problemMessage(sessions.error, "Couldn't load your sessions.")}</Callout>
          <Button block variant="outline" title="Try again" loading={sessions.isFetching} onPress={() => void sessions.refetch()} />
        </>
      ) : items.length ? (
        <Card list>
          {items.map((s) => {
            const name = deviceName(s.device);
            return (
              <ListRow
                key={s.id}
                icon={isPhone(s.device) ? "smartphone" : "monitor"}
                title={name}
                badge={s.current ? <Badge tint="green">This session</Badge> : undefined}
                sub={[`Signed in ${formatInstantInZone(s.signedInAt, ZONE)}`, `last used ${formatInstantInZone(s.lastUsedAt, ZONE)}`, s.ip].filter(Boolean).join(" · ")}
                right={s.current ? undefined : <Button size="sm" variant="outline" title="Sign out" label={`Sign out ${name}`} disabled={busy} loading={end.isPending && end.variables === s.id} onPress={() => end.mutate(s.id ?? "")} />}
              />
            );
          })}
        </Card>
      ) : (
        <Empty title="Nothing to show." />
      )}
      {others.length ? <Button block variant="outline" title="Sign out all other sessions" disabled={busy} loading={endOthers.isPending} onPress={() => endOthers.mutate(others)} /> : null}
    </Screen>
  );
}
