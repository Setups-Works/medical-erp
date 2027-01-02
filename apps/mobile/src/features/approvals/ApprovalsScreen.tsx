import type { ApprovalSummary } from "@marunthagam/api-client";
import { approvalStatus, approvalValue, approvalWords } from "@marunthagam/ui/approvals";
import { translate } from "@marunthagam/ui/i18n";
import { router } from "expo-router";
import { useState } from "react";
import { useWindowDimensions } from "react-native";
import { problemMessage } from "@/api/problem";
import { Badge, Button, Callout, Card, Empty, Header, ListRow, Screen, Section, Segmented, Skeleton, StatusText, Text } from "@/ui";
import { LARGE_TEXT } from "@/ui/touch";
import { FirstRequest } from "./FirstRequest";
import { type Status, useApprovals, useDecidedToday } from "./queries";
import { iconOf, whenOf } from "./words";

const TABS: readonly { value: Status; label: string }[] = [
  { value: "PENDING", label: "Pending" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
];

function RequestRow({ request: r, decided }: { request: ApprovalSummary; /** Its answer on the right, for a list with both. */ decided?: boolean }) {
  const { label, tint } = approvalStatus(r.status);
  const value = approvalValue(r);
  const who = r.status === "PENDING" ? [r.requestedBy, whenOf(r.requestedAt)] : [r.decidedBy ?? r.requestedBy, whenOf(r.decidedAt ?? r.requestedAt)];
  return (
    <ListRow
      icon={iconOf(r.type)}
      title={approvalWords(r)}
      sub={who.filter(Boolean).join(" · ")}
      right={decided ? <StatusText tint={tint}>{label}</StatusText> : value ? <Text variant="code">{value}</Text> : undefined}
      onPress={() => router.navigate(`/approvals/${r.id}`)}
    />
  );
}

/** Requests that wait for a decision (MOB-10): the same inbox and rules as /admin/approvals on the web. Needs a connection. */
export function ApprovalsScreen() {
  const [status, setStatus] = useState<Status>("PENDING");
  const list = useApprovals(status);
  const today = useDecidedToday();
  const pages = list.data?.pages ?? [];
  // A request made meanwhile moves the others to the next page, so one can come twice.
  const items = [...new Map(pages.flatMap((p) => p.items ?? []).map((a) => [a.id, a])).values()];
  const waiting = pages[0]?.counts?.PENDING ?? 0;
  const pending = waiting ? `${waiting} ${translate("pending")}` : undefined;
  // Below the title, which would break in the middle of the word beside it.
  const below = useWindowDimensions().fontScale >= LARGE_TEXT;
  const [first, ...others] = items;
  const rest = status === "PENDING" ? others : items;
  const decided = status === "PENDING" ? (today.data ?? []) : [];
  return (
    <Screen
      aboveBar
      header={<Header title="Approvals" sub={below ? pending : undefined} right={pending && !below ? <Badge tint="amber">{pending}</Badge> : undefined} />}
      onRefresh={() => Promise.all([list.refetch(), today.refetch()])}
    >
      <Segmented label="Show requests" value={status} onValueChange={setStatus} options={TABS} />
      {list.isError ? (
        <>
          <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the approvals.")}</Callout>
          <Button block variant="outline" title="Try again" loading={list.isFetching} onPress={() => void list.refetch()} />
        </>
      ) : null}
      {list.isPending ? (
        <>
          <Skeleton height={200} />
          <Skeleton height={120} />
        </>
      ) : null}
      {list.data && !items.length ? <Empty title={status === "PENDING" ? "Nothing is waiting for approval." : "No request matches."} /> : null}
      {status === "PENDING" && first ? <FirstRequest key={first.id} request={first} /> : null}
      {rest.length ? (
        <Card list>
          {rest.map((r) => (
            <RequestRow key={r.id} request={r} />
          ))}
        </Card>
      ) : null}
      {list.hasNextPage ? <Button block variant="outline" title="Show more" loading={list.isFetchingNextPage} onPress={() => void list.fetchNextPage()} /> : null}
      {decided.length ? (
        <Section title="Decided today">
          <Card list>
            {decided.map((r) => (
              <RequestRow key={r.id} request={r} decided />
            ))}
          </Card>
        </Section>
      ) : null}
    </Screen>
  );
}
