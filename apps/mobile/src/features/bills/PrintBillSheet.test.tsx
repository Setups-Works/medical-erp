import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, screen, waitFor } from "@testing-library/react-native";
import { TurboModuleRegistry } from "react-native";
import { json } from "../../../tests/support/phone";
import { renderScreen } from "../../../tests/support/render";
import { lastPrinter } from "@/devices/printer";
import { PrintBillSheet } from "./PrintBillSheet";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());

const phone = (globalThis as unknown as { mockPhone: { bluetooth: unknown; paper: Map<string, string>; printed: { html?: string; file?: string }[]; shared: { file?: string }[]; print: unknown } }).mockPhone;
const SERVICE = "000018f0-0000-1000-8000-00805f9b34fb";
const PLACE = "00002af1-0000-1000-8000-00805f9b34fb";

/** Our own build has Bluetooth, Expo Go does not. The phone's other parts stay as they are. */
const real = TurboModuleRegistry.get;
const bluetooth = (there: boolean) => jest.spyOn(TurboModuleRegistry, "get").mockImplementation(((name: string) => (name === "BleManager" ? (there ? {} : null) : real(name))) as never);

let printed: number;
let calls: { method: string; url: string; key: string | null; body: string }[];
let sent: number[];
let client: QueryClient;
let reachable: boolean;

const view = () => ({
  invoice: { docNo: "INV/26-27/000001", docDate: "2026-12-24", lines: [{ itemName: "Sample tablets", qty: "2.0000", rate: "15.0000", lineTotal: "30.0000" }], totals: { gross: "30.0000", net: "30.0000" } },
  letterhead: { tradeName: "Sample Medicals" },
  templates: [{ code: "THERMAL_2", name: "2 inch" }, { code: "A4", name: "A4" }],
  suggestedTemplate: "THERMAL_2",
  printCount: printed,
  nextCopyNo: printed + 1,
  webAddress: "https://shop.example",
  bluetoothPrinter: { services: [SERVICE], characteristics: [PLACE], chunkBytes: 100, chunkPauseMs: 0, columns: [32, 48] },
});

beforeEach(async () => {
  printed = 0;
  calls = [];
  sent = [];
  reachable = true;
  const keys = new Map<string, number>();
  Object.assign(phone, { printed: [], shared: [], print: null });
  phone.paper.clear();
  await lastPrinter.forget();
  client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { gcTime: Infinity } } });
  globalThis.fetch = jest.fn(async (url: string, init: RequestInit) => {
    const key = new Headers(init.headers).get("Idempotency-Key");
    calls.push({ method: init.method ?? "", url, key, body: String(init.body ?? "") });
    if (url.includes("/pdf")) return new Response("%PDF-server", { headers: { "Content-Disposition": 'attachment; filename="Bill-1.pdf"' } });
    if (!url.endsWith("/prints")) return json(200, view());
    if (!keys.has(key ?? "")) keys.set(key ?? "", ++printed);
    const copyNo = keys.get(key ?? "")!;
    return json(201, { copy: { copyNo, duplicate: copyNo > 1 }, verifyToken: "t0k", printCount: printed });
  }) as never;
  bluetooth(true);
  let stop = () => {};
  let found: (p: unknown) => void = () => {};
  phone.bluetooth = {
    start: async () => undefined,
    checkState: async () => "on",
    connect: async () => (reachable ? undefined : Promise.reject(new Error("off"))),
    disconnect: async () => undefined,
    retrieveServices: async () => ({ characteristics: [{ service: SERVICE, characteristic: PLACE, properties: { Write: "Write" } }] }),
    getMaximumWriteValueLengthForWithResponse: async () => 512,
    write: async (_id: string, _s: string, _c: string, bytes: number[]) => void sent.push(...bytes),
    onDiscoverPeripheral: (f: typeof found) => ((found = f), { remove: () => undefined }),
    onStopScan: (f: typeof stop) => ((stop = f), { remove: () => undefined }),
    scan: async () => {
      found({ id: "p1", name: "RPP02N", advertising: { serviceUUIDs: ["18f0"] } });
      stop();
    },
    stopScan: async () => undefined,
  };
});
afterEach(() => {
  client.clear();
  jest.restoreAllMocks();
});

const open = async () => {
  await renderScreen(
    <QueryClientProvider client={client}>
      <PrintBillSheet open onClose={jest.fn()} invoiceId="i1" />
    </QueryClientProvider>,
  );
  await waitFor(() => expect(screen.getByRole("button", { name: "Print with the phone" })).toBeTruthy());
};
const press = (name: string) => fireEvent.press(screen.getByRole("button", { name }));
const prints = () => calls.filter((c) => c.url.endsWith("/prints"));

it("finds a receipt printer, prints the server's bill on it and remembers it", async () => {
  await open();
  await press("Print on a receipt printer");
  expect(screen.getByText(/Bluetooth is used only to find your receipt printer/)).toBeTruthy();
  await press("Look for printers");
  await waitFor(() => expect(screen.getByText("RPP02N")).toBeTruthy());
  await fireEvent.press(screen.getByText("RPP02N"));
  await waitFor(() => expect(screen.getByText("Sent to RPP02N.")).toBeTruthy());
  const paper = String.fromCharCode(...sent);
  for (const part of ["Sample Medicals", "INV/26-27/000001", "TOTAL Rs", "30.00"]) expect(paper).toContain(part);
  // Without the printer's own commands (ESC, a letter, a value) the long address reads on over two lines.
  expect(paper.replace(new RegExp(`\n|${String.fromCharCode(27)}[aE].`, "gs"), "")).toContain("https://shop.example/invoice-check/?token=t0k");
  expect(paper).not.toContain("Duplicate");
  expect(await lastPrinter.read()).toEqual({ id: "p1", name: "RPP02N" });
  await waitFor(() => expect(screen.getByText(/Duplicate copy 2/)).toBeTruthy());
});

it("counts no copy for a printer that is off, and the next try is still the first copy", async () => {
  await lastPrinter.keep({ id: "p1", name: "RPP02N" });
  reachable = false;
  await open();
  await waitFor(() => expect(screen.getByRole("button", { name: "Print on RPP02N" })).toBeTruthy());
  await press("Print on RPP02N");
  await waitFor(() => expect(screen.getByText(/Couldn't connect to RPP02N/)).toBeTruthy());
  expect(prints()).toHaveLength(0);
  await press("Print with the phone");
  await waitFor(() => expect(phone.printed).toHaveLength(1));
  expect(phone.printed[0]?.html).not.toContain("Duplicate");
});

it("asks for the same copy again after the dialog was closed, and for a new one after a print", async () => {
  await open();
  phone.print = Object.assign(new Error("x"), { code: "ERR_PRINT_INCOMPLETE" });
  await press("Print with the phone");
  await waitFor(() => expect(screen.getByText("Nothing was printed.")).toBeTruthy());
  phone.print = null;
  await press("Print with the phone");
  await waitFor(() => expect(phone.printed).toHaveLength(1));
  expect(printed).toBe(1);
  await waitFor(() => expect(screen.getByText(/Duplicate copy 2/)).toBeTruthy());
  await press("Print with the phone");
  await waitFor(() => expect(phone.printed).toHaveLength(2));
  expect(phone.printed[1]?.html).toContain("Duplicate copy 2");
  const keys = prints().map((c) => c.key);
  expect(keys[0]).toBe(keys[1]);
  expect(keys[2]).not.toBe(keys[1]);
});

it("prints a sheet as the server drew it, and shares the customer's copy without counting one", async () => {
  await open();
  await press("Share as a PDF");
  await waitFor(() => expect(phone.shared).toHaveLength(1));
  expect(phone.shared[0]?.file).toBe("%PDF-server");
  expect(prints()).toHaveLength(0);
  await fireEvent.press(screen.getByRole("radio", { name: "A4" }));
  expect(screen.queryByRole("button", { name: "Print on a receipt printer" })).toBeNull();
  await press("Print with the phone");
  await waitFor(() => expect(phone.printed).toHaveLength(1));
  expect(phone.printed[0]?.file).toBe("%PDF-server");
  expect(prints()[0]?.body).toBe('{"template":"A4"}');
  expect(calls.some((c) => c.url.endsWith("/pdf?copyNo=1"))).toBe(true);
});

it("offers only the phone's dialog in Expo Go", async () => {
  bluetooth(false);
  await open();
  expect(screen.queryByRole("button", { name: "Print on a receipt printer" })).toBeNull();
});
