import { StyleSheet, View } from "react-native";
import { formatCount, formatMoney, formatQty } from "@marunthagam/ui/format";
import type { Count } from "@/offline/copies";
import { Amount, Button, Callout, Card, Empty, ListRow, Progress, Section, Skeleton, type Stat, StatStrip, StatusText, Text } from "@/ui";
import type { Open } from "./HomeScreen";
import type { Home } from "./queries";

type Figure<T> = { data?: { data: T }; isError: boolean };
/** Nothing when it could not be loaded: the message above says so. */
const counted = (label: string, q: Figure<Count>, onPress: Stat["onPress"]): Stat[] => (q.isError && !q.data ? [] : [{ label, value: q.data && formatCount(q.data.data.count), onPress }]);

/** The distributor's desk: what came in, what to invoice and send, and the newest orders. */
export function DeskCards({ home, open }: { home: Home; open: Open }) {
  const { orders, toInvoice, toDispatch, credit } = home.figures;
  const due = credit.data?.data.due;
  const all = open("/orders");
  const newest = orders.data?.data.items ?? [];
  const stats = [
    ...counted("New orders", orders, all),
    ...counted("To invoice", toInvoice, all),
    ...(home.parts.toDispatch ? counted("To dispatch", toDispatch, open("/dispatch")) : []),
    // The owner's figures above already say it.
    ...(due && !home.parts.owner ? [{ label: "To collect", value: formatMoney(due), onPress: open("/customers") }] : []),
  ];
  return (
    <>
      {stats.length ? <StatStrip stats={stats} /> : null}
      {newest.length ? (
        <Section title="New orders" right={all ? <Button size="sm" variant="ghost" title="See all" label="See all orders" onPress={all} /> : undefined}>
          <Card list>
            {newest.map((o) => (
              <ListRow key={o.id} icon="store" title={o.customerName} sub={o.about} right={<Amount value={o.subtotal} />} onPress={all} />
            ))}
          </Card>
        </Section>
      ) : null}
    </>
  );
}

/** A salesman's day: the shops to visit, what they ordered and paid, and the target. `alone`: this person has no other work in the app. */
export function RouteCards({ home, open, alone }: { home: Home; open: Open; alone: boolean }) {
  const { route } = home.figures;
  if (route.isError && !route.data) return null;
  if (!route.data) return alone ? <Skeleton height={140} /> : null;
  const r = route.data.data;
  // An owner may visit shops too, but without being a salesman there is no route, and nothing is missing.
  if (!r.linked) return alone ? <Callout tone="warning">{"Your login isn't linked to a salesman yet. Ask the owner to link it."}</Callout> : null;
  const go = open("/route");
  const amount = r.target?.measure === "QTY" ? formatQty : formatMoney;
  return (
    <>
      <Card style={styles.card}>
        {r.planned ? (
          <>
            <View accessible style={styles.line}>
              <Text variant="strong">{`${r.visited} of ${r.planned} shops visited`}</Text>
              <Text variant="small" color="ink3">
                {r.next ? `Next: ${r.next}` : "All done for today"}
              </Text>
            </View>
            <Progress percent={(r.visited / r.planned) * 100} />
          </>
        ) : (
          <Text color="ink3">No shops are planned for today.</Text>
        )}
        {go ? <Button size="lg" block title={!r.planned ? "See all shops" : r.visited ? "Continue route" : "Start route"} onPress={go} /> : null}
      </Card>
      <StatStrip
        stats={[
          { label: "Orders today", value: formatMoney(r.orderValue), hint: `${r.orders} ${r.orders === 1 ? "order" : "orders"}, before GST`, onPress: open("/my-day") },
          ...(r.collected ? [{ label: "Collected", value: formatMoney(r.collected), onPress: open("/collect") }] : []),
        ]}
      />
      {r.target ? (
        <Section title="Target">
          <Card style={styles.card}>
            <View accessible style={styles.line}>
              <Text variant="code">{`${amount(r.target.achieved)} of ${amount(r.target.target)}`}</Text>
              <Text variant="small" color="ink3">{`${formatQty(r.target.percent)}%`}</Text>
            </View>
            <Progress percent={Number(r.target.percent)} />
          </Card>
        </Section>
      ) : null}
    </>
  );
}

/** For who takes the boxes out: what is on the way, the one waiting longest first. */
export function DeliveryCards({ home, open }: { home: Home; open: Open }) {
  const { deliveries } = home.figures;
  if (deliveries.isError && !deliveries.data) return null;
  if (!deliveries.data) return <Skeleton height={140} />;
  const { out, delivered, boxes, stops } = deliveries.data.data;
  const go = open("/deliveries");
  const all = out + delivered;
  if (!all) return <Empty title="Nothing to deliver now." />;
  return (
    <>
      <Card style={styles.card}>
        <View accessible style={styles.line}>
          <Text variant="strong">{`${delivered} of ${all} delivered`}</Text>
          <Text variant="small" color="ink3">
            {out ? `${out} left` : "All done for today"}
          </Text>
        </View>
        <Progress percent={(delivered / all) * 100} />
        {go && stops[0] ? <Button size="lg" block title={`Next: ${stops[0].customerName}`} onPress={go} /> : null}
      </Card>
      {out ? <StatStrip stats={[{ label: "Deliveries left", value: formatCount(out), onPress: go }, ...(boxes === undefined ? [] : [{ label: "Boxes left", value: formatCount(boxes), onPress: go }])]} /> : null}
      {stops.length ? (
        <Section title="Stops" right={go && out > stops.length ? <Button size="sm" variant="ghost" title="See all" label="See all deliveries" onPress={go} /> : undefined}>
          <Card list>
            {stops.map((s) => (
              <ListRow key={s.id} icon="package" title={s.customerName} sub={s.about} right={<StatusText tint="amber">On the way</StatusText>} onPress={go} />
            ))}
          </Card>
        </Section>
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  card: { gap: 12 },
  line: { flexDirection: "row", flexWrap: "wrap", alignItems: "center", justifyContent: "space-between", columnGap: 12, rowGap: 2 },
});
