import { PermissionsAndroid, Platform, TurboModuleRegistry } from "react-native";
import { bluetoothPrinter, findPrinters, hasBluetooth } from "./bluetooth";
import { internationalNumber, mapAddresses } from "./open";
import { clearPapers, printPdf, sharePdf } from "./papers";
import { phonePrinter, receiptPage } from "./phonePrinter";
import { lastPrinter } from "./printer";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

const phone = (globalThis as unknown as { mockPhone: { bluetooth: unknown; paper: Map<string, string>; printed: { html?: string; file?: string }[]; shared: { uri: string; file?: string }[]; print: unknown } }).mockPhone;
const SERVICE = "000018f0-0000-1000-8000-00805f9b34fb";
const PLACE = "00002af1-0000-1000-8000-00805f9b34fb";
const config = { services: ["e7810a71-73ae-499d-8c15-faa9aef0c3f2", SERVICE], characteristics: [PLACE], chunkBytes: 100, chunkPauseMs: 0, columns: [32, 48] };
const known = { id: "p1", name: "RPP02N" };
const bill = { lines: [{ text: "Sample Medicals", center: true, bold: true }, { text: "x".repeat(150) }], columns: 32 };

/** A printer as the library shows it. */
function printer(over: Record<string, unknown> = {}) {
  const on = new Map<string, (x: unknown) => void>();
  const listen = (name: string) => (f: (x: unknown) => void) => {
    on.set(name, f);
    return { remove: () => on.delete(name) };
  };
  const ble = {
    start: jest.fn(async () => undefined),
    checkState: jest.fn(async () => "on"),
    connect: jest.fn(async () => undefined),
    disconnect: jest.fn(async () => undefined),
    retrieveServices: jest.fn(async () => ({ characteristics: [{ service: "1800", characteristic: "2a00", properties: { Read: "Read" } }, { service: "18F0", characteristic: "2AF1", properties: { WriteWithoutResponse: "WriteWithoutResponse" } }] })),
    getMaximumWriteValueLengthForWithoutResponse: jest.fn(async () => 60),
    getMaximumWriteValueLengthForWithResponse: jest.fn(async () => 512),
    requestMTU: jest.fn(async () => 53),
    write: jest.fn(async () => undefined),
    writeWithoutResponse: jest.fn(async (..._: unknown[]) => undefined),
    getBondedPeripherals: jest.fn(async () => []),
    stopScan: jest.fn(async () => undefined),
    onDiscoverPeripheral: listen("found"),
    onStopScan: listen("stop"),
    scan: jest.fn(async () => {
      on.get("found")?.({ id: "x", advertising: {} });
      on.get("found")?.({ id: "tv", name: "Television", advertising: {} });
      on.get("found")?.({ id: "p1", advertising: { localName: "RPP02N", serviceUUIDs: ["18f0"] } });
      on.get("stop")?.({});
    }),
    ...over,
  };
  phone.bluetooth = ble;
  return ble;
}

const system = (os: "ios" | "android", version: number | string = 34) => {
  jest.replaceProperty(Platform, "OS", os as "ios");
  Object.defineProperty(Platform, "Version", { value: version, configurable: true });
};
let built: jest.SpyInstance;

beforeEach(() => {
  system("ios", "18.0");
  built = jest.spyOn(TurboModuleRegistry, "get").mockReturnValue({} as never);
  Object.assign(phone, { printed: [], shared: [], print: null });
  phone.paper.clear();
});
afterEach(() => jest.restoreAllMocks());

describe("the Bluetooth printer", () => {
  it("is not there in Expo Go, and says what to do instead", async () => {
    built.mockReturnValue(null);
    expect(hasBluetooth()).toBe(false);
    await expect(bluetoothPrinter(config, known).open()).rejects.toThrow("Print with the phone instead.");
  });

  it("prints on the place the settings name, in pieces the printer takes, and lets it go", async () => {
    const ble = printer();
    const p = bluetoothPrinter(config, known);
    await p.open();
    expect(await p.print(bill)).toBe(true);
    await p.close();
    const sent = ble.writeWithoutResponse.mock.calls;
    expect(sent.every(([id, service, place]) => id === "p1" && service === "18F0" && place === "2AF1")).toBe(true);
    expect(sent.every(([, , , bytes]) => (bytes as number[]).length <= 60)).toBe(true);
    const bytes = sent.flatMap(([, , , b]) => b as number[]);
    expect(bytes.slice(0, 2)).toEqual([0x1b, 0x40]);
    expect(String.fromCharCode(...bytes)).toContain("Sample Medicals\n");
    expect(ble.disconnect).toHaveBeenCalledWith("p1");
  });

  it("uses small pieces when the phone and the printer agree on nothing larger", async () => {
    system("android");
    jest.spyOn(PermissionsAndroid, "requestMultiple").mockResolvedValue({} as never);
    const ble = printer({ requestMTU: async () => Promise.reject(new Error("no")) });
    const p = bluetoothPrinter(config, known);
    await p.open();
    await p.print(bill);
    expect(Math.max(...ble.writeWithoutResponse.mock.calls.map(([, , , b]) => (b as number[]).length))).toBe(20);
  });

  it("explains what is wrong, and leaves no connection open", async () => {
    printer({ checkState: async () => "off" });
    await expect(bluetoothPrinter(config, known).open()).rejects.toThrow("Bluetooth is off");
    printer({ checkState: async () => "unauthorized" });
    await expect(bluetoothPrinter(config, known).open()).rejects.toMatchObject({ settings: true });
    const far = printer({ connect: async () => Promise.reject(new Error("gone")) });
    await expect(bluetoothPrinter(config, known).open()).rejects.toThrow("Couldn't connect to RPP02N");
    expect(far.disconnect).toHaveBeenCalled();
    const other = printer({ retrieveServices: async () => ({ characteristics: [] }) });
    await expect(bluetoothPrinter(config, known).open()).rejects.toThrow("isn't a printer Marunthagam knows");
    expect(other.disconnect).toHaveBeenCalled();
    printer({ writeWithoutResponse: async () => Promise.reject(new Error("paper")) });
    const empty = bluetoothPrinter(config, known);
    await empty.open();
    await expect(empty.print(bill)).rejects.toThrow("The printer stopped");
  });

  it("gives up on a printer that never answers", async () => {
    jest.useFakeTimers();
    printer({ connect: () => new Promise(() => undefined) });
    const opened = expect(bluetoothPrinter(config, known).open()).rejects.toThrow("Couldn't connect");
    await jest.advanceTimersByTimeAsync(13_000);
    await opened;
    jest.useRealTimers();
  });

  it("finds devices with a name and marks the ones that say they print", async () => {
    printer();
    const found: unknown[] = [];
    await findPrinters(config, (p) => found.push(p), new AbortController().signal);
    expect(found).toEqual([{ id: "tv", name: "Television", sure: false }, { id: "p1", name: "RPP02N", sure: true }]);
  });

  it("asks Android for what this version needs, and tells a refusal from a final one", async () => {
    system("android", 34);
    const ask = jest.spyOn(PermissionsAndroid, "requestMultiple").mockResolvedValue({ a: "denied" } as never);
    printer();
    const look = () => findPrinters(config, () => undefined, new AbortController().signal);
    await expect(look()).rejects.toMatchObject({ settings: false });
    expect(ask).toHaveBeenLastCalledWith([PermissionsAndroid.PERMISSIONS.BLUETOOTH_SCAN, PermissionsAndroid.PERMISSIONS.BLUETOOTH_CONNECT]);
    system("android", 29);
    ask.mockResolvedValue({ a: "never_ask_again" } as never);
    await expect(look()).rejects.toMatchObject({ settings: true });
    expect(ask).toHaveBeenLastCalledWith([PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION]);
  });

  it("is remembered on this phone", async () => {
    expect(await lastPrinter.read()).toBeNull();
    await lastPrinter.keep(known);
    expect(await lastPrinter.read()).toEqual(known);
    await lastPrinter.forget();
    expect(await lastPrinter.read()).toBeNull();
  });
});

describe("the phone's print dialog", () => {
  it("prints the same lines as wide as the roll, and nothing in them is read as HTML", async () => {
    expect(receiptPage({ lines: [{ text: "A & <b>" }], columns: 32 }).html).toContain("<p>A &amp; &lt;b&gt;</p>");
    expect(receiptPage({ ...bill, columns: 32 }).width).toBe(164);
    expect(receiptPage({ ...bill, columns: 48 }).width).toBe(227);
    expect(await phonePrinter().print(bill)).toBe(true);
    expect(phone.printed[0]?.html).toContain("Sample Medicals");
  });

  it("knows a closed dialog from a failure", async () => {
    phone.print = Object.assign(new Error("x"), { code: "ERR_PRINT_INCOMPLETE" });
    expect(await phonePrinter().print(bill)).toBe(false);
    phone.print = new Error("x");
    await expect(phonePrinter().print(bill)).rejects.toThrow("Share the PDF instead");
  });
});

describe("the server's PDF", () => {
  const pdf = (contentDisposition: string | null) => Promise.resolve({ blob: new Blob(["%PDF-1"]), contentDisposition });

  it("is shared as it came, under its own name, and does not stay on an iPhone", async () => {
    await sharePdf(pdf('attachment; filename="Bill-INV-1.pdf"'), "bill.pdf");
    expect(phone.shared).toMatchObject([{ uri: "file:///cache/papers/Bill-INV-1.pdf", file: "%PDF-1", options: { mimeType: "application/pdf" } }]);
    expect(phone.paper.size).toBe(0);
    expect(await printPdf(pdf(null), "bill.pdf")).toBe(true);
    expect(phone.printed).toMatchObject([{ uri: "file:///cache/papers/bill.pdf", file: "%PDF-1" }]);
  });

  it("stays on Android until the other app has read it, never next to a second one", async () => {
    system("android");
    await sharePdf(pdf('attachment; filename="../../one.pdf"'), "bill.pdf");
    await sharePdf(pdf('attachment; filename="two.pdf"'), "bill.pdf");
    expect([...phone.paper.keys()]).toEqual(["file:///cache/papers/two.pdf"]);
    expect(phone.shared[0]?.uri).toBe("file:///cache/papers/-..-one.pdf");
    clearPapers();
    expect(phone.paper.size).toBe(0);
  });
});

describe("other apps", () => {
  it("writes a number the way WhatsApp wants it", () => {
    expect(internationalNumber("98765 00000")).toBe("919876500000");
    expect(internationalNumber("098765 00000")).toBe("919876500000");
    expect(internationalNumber("+91 98765 00000")).toBe("919876500000");
    expect(internationalNumber("")).toBe("");
  });

  it("gives each phone a map it can open", () => {
    expect(mapAddresses({ address: "1 Main Road, Chennai" }, "ios")).toEqual(["https://maps.apple.com/?q=1%20Main%20Road%2C%20Chennai"]);
    expect(mapAddresses({ lat: 13.08, lng: "80.27", name: "Anna & Co" }, "android")).toEqual(["geo:13.08,80.27?q=13.08,80.27(Anna%20%26%20Co)", "https://www.google.com/maps/search/?api=1&query=13.08%2C80.27"]);
  });
});
