import { router } from "expo-router";
import { useState } from "react";
import { StyleSheet, View } from "react-native";
import { Amount, Avatar, Badge, type BarItem, BottomBar, Button, Callout, Card, Checkbox, ChoiceSheet, ConfirmSheet, DateInput, DayBars, Empty, Field, Header, Input, ListRow, Progress, Qty, Screen, SearchField, Section, Segmented, Select, Sheet, Skeleton, StatStrip, StatusText, SuggestInput, Text, Tiles, Wordmark, useToast } from "@/ui";
import type { Scanned } from "@marunthagam/validation";
import { ScanSheet } from "@/devices/ScanSheet";
import { useOpen } from "@/devices/open";
import { phonePrinter } from "@/devices/phonePrinter";
import { receiptLines } from "@marunthagam/ui/receipt";
import { ThemeProvider, type Tint } from "@/theme/ThemeProvider";
import { light } from "@/theme/tokens";

const BAR: BarItem[] = [
  { key: "home", label: "Home", icon: "layout-dashboard" },
  { key: "bill", label: "New bill", icon: "receipt" },
  { key: "items", label: "Medicines", icon: "pill" },
  { key: "customers", label: "Customers", icon: "users", attention: true },
  { key: "more", label: "More", icon: "menu" },
];

const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((day, i) => ({ day, value: `${(i + 3) * 9000}.00`, said: `₹${i + 3}` }));

const SAMPLE = {
  letterhead: { tradeName: "Sample Medicals", branchAddress: "1 Sample Road, Chennai" },
  invoice: { docNo: "INV/26-27/000001", docDate: "2026-12-24", paymentMode: "Cash", lines: [{ itemName: "Sample tablets 500 mg", batchNo: "B12", qty: "2.0000", rate: "15.0000", lineTotal: "30.0000" }], totals: { gross: "30.0000", taxable: "26.7900", tax: "3.2100", net: "30.0000" } },
};
const said = ({ codes, batchNo, expiryMonth }: Scanned) => [`Code ${codes[0]}`, batchNo && `batch ${batchNo}`, expiryMonth && `expires ${expiryMonth}`].filter(Boolean).join(", ");

/** Every part of the design kit on one screen, to look at on a phone. Development builds only; all data is made up. */
export function KitScreen() {
  const [scheme, setScheme] = useState<"phone" | "light" | "dark">("phone");
  return (
    <ThemeProvider scheme={scheme === "phone" ? undefined : scheme}>
      <Kit scheme={scheme} setScheme={setScheme} />
    </ThemeProvider>
  );
}

function Kit({ scheme, setScheme }: { scheme: "phone" | "light" | "dark"; setScheme: (s: "phone" | "light" | "dark") => void }) {
  const toast = useToast();
  const [tab, setTab] = useState("home");
  const [pay, setPay] = useState("upi");
  const [search, setSearch] = useState("");
  const [state, setState] = useState("");
  const [date, setDate] = useState("2029-03-31");
  const [city, setCity] = useState("");
  const [agreed, setAgreed] = useState(false);
  const [qty, setQty] = useState(2);
  const [open, setOpen] = useState(false);
  const [picking, setPicking] = useState(false);
  const [picked, setPicked] = useState("ta");
  const [asking, setAsking] = useState(false);
  const [scanning, setScanning] = useState(false);
  const [scanned, setScanned] = useState("");
  const other = useOpen();

  return (
    <View style={styles.fill}>
      <Screen
        aboveBar
        header={<Header title="Design kit" sub="Every part, in one place" onBack={() => router.back()} right={<Button variant="outline" icon="bell" label="Alerts" />} />}
        footer={
          <>
            <View style={styles.between}>
              <View style={styles.shrink}>
                <Text variant="small" color="ink3">3 items · GST included</Text>
                <Amount total value="266" />
              </View>
              <Button variant="outline" title="Hold" />
            </View>
            <Button block size="lg" icon="printer" title="Save and print" onPress={() => toast({ text: "Bill saved", tone: "success" })} />
          </>
        }
      >
        <Segmented label="Colours" value={scheme} onValueChange={setScheme} options={[{ value: "phone", label: "Phone" }, { value: "light", label: "Light" }, { value: "dark", label: "Dark" }]} />
        <StatStrip stats={[{ label: "New orders", value: "6" }, { label: "To invoice", value: "4", hint: "2 since yesterday" }, { label: "To dispatch", value: undefined }, { label: "To collect", value: "₹4,12,600.00", onPress: () => toast({ text: "Opens what is behind it" }) }]} />
        <DayBars label="Sales in the last 7 days" days={DAYS} />
        <Progress percent={44} />
        <Tiles tiles={[{ label: "Returns", icon: "return", onPress: () => toast({ text: "Returns" }) }, { label: "Order stock", icon: "shopping-cart", onPress: () => toast({ text: "Order stock" }) }]} />

        <Section title="Person">
          <Card style={styles.wrap}>
            <Avatar name="Kavya" />
          </Card>
        </Section>

        <Section title="List" right="See all">
          <Card list>
            <ListRow icon="store" title="Annai Medical Hall" sub="Retailer portal · 8:41 am" right={<Amount value="11930" />} onPress={() => undefined} />
            <ListRow icon="credit-card" iconColor="warning" title="2 orders over the credit limit" sub="Ask the owner to approve" onPress={() => undefined} />
            <ListRow title="Amoxicillin 500 mg" badge={<Badge tint="blue">H</Badge>} sub="24 strips" right={<><Amount value="82" /><Text variant="small" color="ink4">MRP</Text></>} />
            <ListRow code title="INV/26-27/000871" sub="41 days" right={<><Amount value="15300" /><StatusText tint="amber">₹7,400 paid</StatusText></>} />
            <ListRow title="Paracetamol 650 mg" sub="MRP ₹30.00" right={<Qty label="Paracetamol 650 mg" value={qty} onChange={setQty} max={120} />} />
          </Card>
        </Section>

        <Section title="Choose and search">
          <SearchField label="Search medicines" placeholder="Name, salt or barcode" value={search} onChangeText={setSearch} />
          <Segmented label="Payment" value={pay} onValueChange={setPay} options={[{ value: "cash", label: "Cash" }, { value: "upi", label: "UPI" }, { value: "card", label: "Card", count: 2 }]} />
        </Section>

        <Section title="Form">
          <Field label="Mobile number" required hint="We send the bill here">
            <Input prefix="+91" keyboardType="phone-pad" />
          </Field>
          <Field label="Password" error="Enter your password">
            <Input secureTextEntry />
          </Field>
          <Field label="Delivery area" required>
            <Select value={state} onValueChange={setState} placeholder="Choose an area" options={[{ value: "n", label: "North", sub: "Monday and Thursday" }, { value: "s", label: "South" }]} />
          </Field>
          <Field label="GSTIN">
            <Input value="33AAJCN0778N1ZZ" action={{ title: "Fetch", label: "Fetch details from the GSTIN", onPress: () => undefined }} />
          </Field>
          <Field label="Valid to" hint="As printed on the licence">
            <DateInput value={date} onChange={setDate} />
          </Field>
          <Field label="City">
            <SuggestInput value={city} onChange={setCity} suggestions={["Chennai", "Chengalpattu", "Coimbatore"]} />
          </Field>
          <Checkbox checked={agreed} onChange={setAgreed}>Print the bill after saving</Checkbox>
          <Field label="Customer code" optional>
            <Input editable={false} value="C-0142" />
          </Field>
        </Section>

        <Section title="Buttons">
          <View style={styles.wrap}>
            <Button title="Primary" />
            <Button variant="outline" title="Outline" icon="scan" />
            <Button variant="ghost" title="Ghost" />
            <Button variant="destructive" title="Cancel bill" />
            <Button size="sm" variant="outline" title="Small" />
            <Button title="Saving" loading />
            <Button variant="outline" title="Disabled" disabled />
          </View>
        </Section>

        <Section title="Tags and status">
          <View style={styles.wrap}>
            {(Object.keys(light.tints) as Tint[]).map((t) => <Badge key={t} tint={t}>{t}</Badge>)}
          </View>
          <View style={styles.wrap}>
            <StatusText tint="green">Paid</StatusText>
            <StatusText tint="amber">Due soon</StatusText>
            <StatusText tint="red">Overdue</StatusText>
            <StatusText tint="slate">Draft</StatusText>
            <StatusText>Sent</StatusText>
          </View>
        </Section>

        <Section title="Messages">
          <Callout title="Balance after this">₹18,400.00 across 2 invoices</Callout>
          <Callout tone="success" title="Works without internet">Orders and bills are saved on the phone and sync later.</Callout>
          <Callout tone="warning">Batch B123 expires on 03/27.</Callout>
          <Callout tone="critical">Couldn’t save the bill. Try again.</Callout>
          <View style={styles.wrap}>
            <Button variant="outline" title="Open a sheet" onPress={() => setOpen(true)} />
            <Button variant="outline" title="Choose one" onPress={() => setPicking(true)} />
            <Button variant="outline" title="Ask before signing out" onPress={() => setAsking(true)} />
            <Button variant="outline" title="Show a message" onPress={() => toast({ text: "Row removed", action: { title: "Undo", onPress: () => undefined } })} />
          </View>
        </Section>

        <Section title="Scan, print and open">
          {scanned ? <Callout tone="success">{scanned}</Callout> : null}
          <View style={styles.wrap}>
            <Button variant="outline" icon="scan" title="Scan a pack" onPress={() => setScanning(true)} />
            <Button variant="outline" icon="printer" title="Print a receipt" onPress={() => void phonePrinter().print({ lines: receiptLines(SAMPLE, null, 32), columns: 32 }).catch((e: Error) => toast({ text: e.message, tone: "critical" }))} />
            <Button variant="outline" title="Pay by UPI" onPress={() => void other.upi("upi://pay?pa=sample@bank&pn=Sample&am=1.00&cu=INR")} />
            <Button variant="outline" title="Call" onPress={() => void other.call("044 0000 0000")} />
            <Button variant="outline" title="Map" onPress={() => void other.map({ address: "Chennai Central" })} />
            <Button variant="outline" title="WhatsApp" onPress={() => void other.whatsapp("Sample message")} />
          </View>
        </Section>

        <Section title="Empty and loading">
          <Card><Empty title="No orders today." action={<Button title="New order" icon="plus" />} /></Card>
          <Skeleton width="60%" />
          <Skeleton height={44} />
        </Section>

        <Section title="Text">
          <Wordmark />
          <Text variant="title">Title, 24</Text>
          <Text variant="heading">Heading, 18</Text>
          <Text variant="strong">Strong, 14</Text>
          <Text>Body, 14</Text>
          <Text variant="small" color="ink3">Small, 12.5</Text>
          <Text variant="code">INV/26-27/000812</Text>
        </Section>
      </Screen>
      <BottomBar items={BAR} active={tab} onSelect={setTab} />
      <Sheet open={open} onClose={() => setOpen(false)} title="Choose a batch" description="Paracetamol 650 mg" footer={<Button block size="lg" title="Use this batch" onPress={() => setOpen(false)} />}>
        <Card list>
          <ListRow code title="PC5520" sub="Expires 11/27 · 48 strips" right={<Amount value="30" />} onPress={() => undefined} />
          <ListRow code title="PC5614" sub="Expires 02/28 · 120 strips" right={<Amount value="30" />} onPress={() => undefined} />
        </Card>
      </Sheet>
      <ScanSheet open={scanning} onClose={() => setScanning(false)} onCode={(c) => setScanned(said(c))} />
      <ChoiceSheet
        open={picking}
        onClose={() => setPicking(false)}
        title="Language"
        value={picked}
        options={[{ value: "en", label: "English" }, { value: "ta", label: "தமிழ்" }]}
        onChoose={(v) => {
          setPicked(v);
          setPicking(false);
        }}
      />
      <ConfirmSheet open={asking} onClose={() => setAsking(false)} title="Sign out everywhere?" description="You are signed out on every phone, browser and computer." action="Sign out of all devices" onConfirm={() => undefined} />
    </View>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  shrink: { flexGrow: 1, flexShrink: 1 },
  between: { flexDirection: "row", flexWrap: "wrap", alignItems: "center", justifyContent: "space-between", gap: 12 },
  wrap: { flexDirection: "row", flexWrap: "wrap", alignItems: "center", gap: 10 },
});
