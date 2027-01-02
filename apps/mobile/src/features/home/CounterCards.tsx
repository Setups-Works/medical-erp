import { formatInstantInZone, formatMoney } from "@marunthagam/ui/format";
import { Amount, Button, Card, Empty, ListRow, Section, Skeleton, StatStrip } from "@/ui";
import type { Open } from "./HomeScreen";
import type { Home } from "./queries";

/** The counter: today's bills. `everyBranch`: the server counts all the person's branches, also when one is chosen. */
export function CounterCards({ home, open, everyBranch }: { home: Home; open: Open; everyBranch: boolean }) {
  const { counter } = home.figures;
  if (counter.isError && !counter.data) return null;
  const tile = (key: string) => counter.data && (counter.data.data.tiles.find((t) => t.key === key)?.value ?? "0");
  const hint = everyBranch ? "All your branches" : undefined;
  const sales = tile("COUNTER_SALES");
  return (
    <StatStrip
      stats={[
        { label: "Bills today", value: tile("BILLS_TODAY"), hint, onPress: open("/bills") },
        { label: "Sales today", value: sales && formatMoney(sales), hint, onPress: open("/bills") },
      ]}
    />
  );
}

/** Not there without a connection: a bill can name a patient, so the phone keeps none. */
export function LastBills({ home, open }: { home: Home; open: Open }) {
  const { data, isPending, isError } = home.lastBills;
  if (isError && !data) return null;
  const bills = data?.items ?? [];
  const all = open("/bills");
  return (
    <Section title="Last bills" right={all && bills.length ? <Button size="sm" variant="ghost" title="See all" label="See all bills" onPress={all} /> : undefined}>
      {isPending ? (
        <Skeleton height={120} />
      ) : bills.length ? (
        <Card list>
          {bills.map((b) => (
            <ListRow key={b.id} code title={b.docNo ?? ""} sub={[b.customerName || "Walk-in", formatInstantInZone(b.postedAt, "Asia/Kolkata")].filter(Boolean).join(" · ")} right={<Amount value={b.net} />} onPress={all} />
          ))}
        </Card>
      ) : (
        <Empty title="No bills yet." />
      )}
    </Section>
  );
}
