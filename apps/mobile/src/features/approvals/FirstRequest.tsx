import type { ApprovalSummary } from "@marunthagam/api-client";
import { approvalValue, approvalWords } from "@marunthagam/ui/approvals";
import { translate } from "@marunthagam/ui/i18n";
import { router } from "expo-router";
import { Pressable, StyleSheet, View } from "react-native";
import { useBranches } from "@/access/branch";
import { problemMessage } from "@/api/problem";
import { Callout, Card, Skeleton, StatusText, Text } from "@/ui";
import { Decide } from "./Decide";
import { useApproval, useDocument } from "./queries";
import { byWhom, whenOf } from "./words";

/** The newest waiting request, open at once: most days there is one, and the answer is one tap. */
export function FirstRequest({ request }: { request: ApprovalSummary }) {
  const one = useApproval(request.id ?? "");
  const document = useDocument(one.data);
  const { branches } = useBranches();
  const branch = document.data?.branch ?? branches.find((b) => b.id === one.data?.branchId)?.name;
  const lines = document.data?.lines.length ?? 0;
  const party = document.data?.party;
  const about = party ? [party, lines ? `${lines} ${translate(lines === 1 ? "item" : "items")}` : ""].filter(Boolean).join(" · ") : approvalWords(request);
  const value = approvalValue(request);
  return (
    <Card style={styles.card}>
      <Pressable accessibilityRole="button" accessibilityHint="Opens the request" onPress={() => router.navigate(`/approvals/${request.id}`)} style={({ pressed }) => [styles.words, pressed && styles.pressed]}>
        <View style={styles.head}>
          <View style={styles.title}>
            <Text variant="small" color="ink3">{request.typeLabel}</Text>
            {request.entityNo ? <Text variant="code">{request.entityNo}</Text> : null}
          </View>
          <StatusText tint="amber">Waiting</StatusText>
        </View>
        {value ? (
          <Text variant="total" numberOfLines={1} adjustsFontSizeToFit>
            {value}
          </Text>
        ) : null}
        <Text color="ink2">{about}</Text>
        <Text variant="small" color="ink3">{byWhom("Asked by", request.requestedBy, branch, whenOf(request.requestedAt))}</Text>
      </Pressable>
      {one.data ? <Decide request={one.data} /> : one.isError ? <Callout tone="critical">{problemMessage(one.error, "Couldn’t load this request.")}</Callout> : <Skeleton height={44} />}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: 14 },
  words: { gap: 6, minHeight: 44 },
  pressed: { opacity: 0.6 },
  head: { flexDirection: "row", alignItems: "flex-start", justifyContent: "space-between", gap: 12 },
  title: { flexShrink: 1, gap: 1 },
});
