import type { ApprovalDetail } from "@marunthagam/api-client";
import { approvalStatus, approvalValue, approvalWords } from "@marunthagam/ui/approvals";
import { formatInstantInZone } from "@marunthagam/ui/format";
import { router } from "expo-router";
import { StyleSheet, View } from "react-native";
import { useBranches } from "@/access/branch";
import { problemMessage } from "@/api/problem";
import { Button, Callout, Card, Header, ListRow, Screen, Section, Skeleton, StatusText, Text } from "@/ui";
import { Decide } from "./Decide";
import { useApproval, useDocument } from "./queries";
import { ZONE } from "./words";

const back = () => router.navigate("/approvals");

function Facts({ facts }: { facts: readonly (readonly [string, string | undefined])[] }) {
  return (
    <View style={styles.facts}>
      {facts.map(([label, value]) =>
        value ? (
          <View key={label} accessible style={styles.fact}>
            <Text variant="small" color="ink3" style={styles.label}>{label}</Text>
            <Text style={styles.value}>{value}</Text>
          </View>
        ) : null,
      )}
    </View>
  );
}

function DocumentSection({ request, document }: { request: ApprovalDetail; document: ReturnType<typeof useDocument> }) {
  if (document.state === "none") return request.type === "DISCOUNT" && request.status === "PENDING" ? <Callout>The bill is still open at the counter. It is saved once it is finished.</Callout> : null;
  if (document.state === "denied") return <Callout>{"You don't have permission to open the document itself."}</Callout>;
  const doc = document.data;
  return (
    <Section title={request.type === "CREDIT_OVERRIDE" ? "The customer's credit" : "The document"}>
      {document.isPending ? <Skeleton height={140} /> : null}
      {document.isError ? <Callout tone="critical">{problemMessage(document.error, "Couldn’t load the document.")}</Callout> : null}
      {doc?.facts.length ? (
        <Card>
          <Facts facts={doc.facts} />
        </Card>
      ) : null}
      {doc?.lines.length ? (
        <Card list>
          {doc.lines.map((l, i) => (
            <ListRow key={i} title={l.title} sub={l.sub} right={<Text variant="code">{l.value}</Text>} />
          ))}
        </Card>
      ) : null}
    </Section>
  );
}

/** One request: who asked for what, the document behind it, and the answer (MOB-10). */
export function RequestScreen({ id }: { id: string }) {
  const one = useApproval(id);
  const request = one.data;
  const document = useDocument(request);
  const { branches } = useBranches();
  const value = request && approvalValue(request);
  return (
    <Screen
      aboveBar
      header={<Header title="Approval request" onBack={back} />}
      footer={request?.status === "PENDING" ? <Decide request={request} withdraw /> : undefined}
      onRefresh={() => Promise.all([one.refetch(), document.state === "asked" ? document.refetch() : undefined])}
    >
      {one.isError ? (
        <>
          <Callout tone="critical">{problemMessage(one.error, "Couldn’t load this request.")}</Callout>
          <Button block variant="outline" title="Try again" loading={one.isFetching} onPress={() => void one.refetch()} />
        </>
      ) : null}
      {one.isPending ? <Skeleton height={220} /> : null}
      {request ? (
        <>
          <Card style={styles.card}>
            <View style={styles.head}>
              <Text variant="small" color="ink3" style={styles.label}>{request.typeLabel}</Text>
              <StatusText tint={approvalStatus(request.status).tint}>{approvalStatus(request.status).label}</StatusText>
            </View>
            {value ? (
              <Text variant="total" numberOfLines={1} adjustsFontSizeToFit>
                {value}
              </Text>
            ) : null}
            <Text>{approvalWords(request)}</Text>
            <Facts
              facts={[
                ["Asked by", request.requestedBy],
                ["Asked on", formatInstantInZone(request.requestedAt, ZONE)],
                ["Branch", document.data?.branch ?? branches.find((b) => b.id === request.branchId)?.name],
                ["Decided by", request.decidedBy],
                ["Decided on", formatInstantInZone(request.decidedAt, ZONE)],
                ["Note", request.decisionNote],
              ]}
            />
          </Card>
          <DocumentSection request={request} document={document} />
        </>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { gap: 10 },
  head: { flexDirection: "row", flexWrap: "wrap", justifyContent: "space-between", columnGap: 12, rowGap: 2 },
  facts: { gap: 6 },
  fact: { flexDirection: "row", flexWrap: "wrap", justifyContent: "space-between", columnGap: 12 },
  label: { flexShrink: 1 },
  value: { flexShrink: 1 },
});
