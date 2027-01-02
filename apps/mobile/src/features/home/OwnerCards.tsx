import { Pressable, StyleSheet, View } from "react-native";
import { changeText } from "@marunthagam/ui/figures";
import { formatCount, formatMoney, formatWeekday } from "@marunthagam/ui/format";
import type { Tint } from "@/theme/ThemeProvider";
import { Amount, Card, DayBars, Skeleton, type Stat, StatStrip, StatusText, Text } from "@/ui";
import type { Open } from "./HomeScreen";
import type { Home } from "./queries";

const TINT: Record<"ok" | "crit" | "muted", Tint> = { ok: "green", crit: "red", muted: "slate" };

/** The owner's day: today's sales against yesterday, the last 7 days, then the money. The server leaves out what this person may not see. */
export function OwnerCards({ home, open }: { home: Home; open: Open }) {
  const { overview, bills } = home.figures;
  if (overview.isError && !overview.data) return null;
  const data = overview.data?.data;
  const kpi = (key: string) => data?.kpis.find((k) => k.key === key);
  const sales = kpi("SALES");
  const change = changeText(sales?.change, "vs yesterday");
  const days = (data?.days ?? []).flatMap((d) => (d.date && d.sales ? [{ day: formatWeekday(d.date), value: d.sales, said: formatMoney(d.sales) }] : []));
  const money = (key: string, label: string, path: string): Stat[] => (!data ? [{ label, value: undefined }] : kpi(key) ? [{ label, value: formatMoney(kpi(key)?.value), onPress: open(path) }] : []);
  const stats = [
    ...money("COLLECTED", "Collected", "/money"),
    ...(home.parts.bills && !(bills.isError && !bills.data) ? [{ label: "Bills", value: bills.data && formatCount(bills.data.data.count), onPress: open("/bills") }] : []),
    ...money("RECEIVABLES", "To collect", "/customers"),
    ...money("PAYABLES", "To pay", "/suppliers"),
  ];
  const onPress = open("/reports");
  return (
    <>
      {!data ? (
        <Card style={styles.card}>
          <Skeleton width="40%" />
          <Skeleton width="60%" height={30} />
          <Skeleton height={92} />
        </Card>
      ) : sales ? (
        <Card style={styles.card}>
          <Pressable
            accessible
            accessibilityRole={onPress ? "button" : undefined}
            accessibilityLabel={["Sales today", formatMoney(sales.value), change?.text].filter(Boolean).join(", ")}
            disabled={!onPress}
            onPress={onPress}
            style={styles.words}
          >
            <View style={styles.line}>
              <Text variant="small" color="ink3">
                Sales today
              </Text>
              {change ? <StatusText tint={TINT[change.tone]}>{change.text}</StatusText> : null}
            </View>
            <Amount total value={sales.value} />
          </Pressable>
          {days.length ? <DayBars label="Sales in the last 7 days" days={days} /> : null}
        </Card>
      ) : null}
      {stats.length ? <StatStrip stats={stats} /> : null}
    </>
  );
}

const styles = StyleSheet.create({
  card: { gap: 14 },
  words: { gap: 4 },
  line: { flexDirection: "row", flexWrap: "wrap", justifyContent: "space-between", columnGap: 12, rowGap: 2 },
});
