import { chunks, escposReceipt } from "@marunthagam/ui/receipt";
import { PermissionsAndroid, Platform, TurboModuleRegistry } from "react-native";
import type { Peripheral } from "react-native-ble-manager";
import { type KnownPrinter, type Printer, type PrinterConfig, PrinterProblem } from "./printer";

export type FoundPrinter = KnownPrinter & { /** It says itself that it is one of the printers in the settings. */ sure: boolean };

const SEARCH_SECONDS = 10;
const CONNECT_MS = 12_000;
/** What every Bluetooth device takes in one piece when it did not agree to more. */
const SMALLEST_PIECE = 20;

const wait = (ms: number) => new Promise<void>((done) => setTimeout(done, ms));

/** An iPhone waits for ever for a printer that is off. */
const inTime = (connected: Promise<void>) =>
  new Promise<void>((done, failed) => {
    const late = setTimeout(() => failed(new Error("late")), CONNECT_MS);
    connected.then(done, failed).finally(() => clearTimeout(late));
  });

/** False in Expo Go, which has no Bluetooth: offer the phone's print dialog there. */
export const hasBluetooth = () => TurboModuleRegistry.get("BleManager") != null;

/** Loaded only when it is used, and only where it exists. */
function load() {
  if (!hasBluetooth()) throw new PrinterProblem("This app can't use Bluetooth printers. Print with the phone instead.");
  // eslint-disable-next-line @typescript-eslint/no-require-imports -- an import at the top would stop the whole app in Expo Go
  return (require("react-native-ble-manager") as typeof import("react-native-ble-manager")).default;
}
type Ble = ReturnType<typeof load>;

const REFUSED = "Marunthagam may not use Bluetooth. Allow it in the phone's settings, or print with the phone.";

/** The phone's own question on Android. An iPhone asks by itself in `start`. */
async function allow() {
  if (Platform.OS !== "android") return;
  const { PERMISSIONS: P, RESULTS } = PermissionsAndroid;
  // Before Android 12 a Bluetooth search counted as finding out where the phone is.
  const needed = Number(Platform.Version) >= 31 ? [P.BLUETOOTH_SCAN, P.BLUETOOTH_CONNECT] : [P.ACCESS_FINE_LOCATION];
  const answers = Object.values(await PermissionsAndroid.requestMultiple(needed));
  if (answers.includes(RESULTS.NEVER_ASK_AGAIN)) throw new PrinterProblem(REFUSED, true);
  if (answers.includes(RESULTS.DENIED)) throw new PrinterProblem("Without Bluetooth the receipt printer can't be found. Try again and allow it, or print with the phone.");
}

/** Asks for permission if needed and waits until Bluetooth is ready; an iPhone says "unknown" while its question is open. */
async function ready(): Promise<Ble> {
  const ble = load();
  await allow();
  await ble.start({ showAlert: false });
  for (let i = 0; i < 120; i++) {
    const state: string = await ble.checkState();
    if (state === "on") return ble;
    if (state === "off" || state === "turning_off") throw new PrinterProblem("Bluetooth is off. Turn it on and try again.");
    if (state === "unauthorized") throw new PrinterProblem(REFUSED, true);
    if (state === "unsupported") break;
    await wait(250);
  }
  throw new PrinterProblem("Bluetooth doesn't work on this phone. Print with the phone instead.");
}

/** Some phones shorten an id: 18f0 is 000018f0-0000-1000-8000-00805f9b34fb. */
const fullId = (id: string) => (id.length <= 8 ? `${id.padStart(8, "0")}-0000-1000-8000-00805f9b34fb` : id).toLowerCase();

/**
 * Looks around for about ten seconds. Many receipt printers don't say what they are, so every device with a name is reported;
 * `sure` marks those that do.
 */
export async function findPrinters(config: PrinterConfig, onFound: (p: FoundPrinter) => void, signal: AbortSignal): Promise<void> {
  const ble = await ready();
  if (signal.aborted) return;
  const services = (config.services ?? []).map(fullId);
  const report = (p: Peripheral) => {
    const name = p.name || p.advertising?.localName;
    if (name && !signal.aborted) onFound({ id: p.id, name, sure: (p.advertising?.serviceUUIDs ?? []).some((s) => services.includes(fullId(s))) });
  };
  if (Platform.OS === "android") (await ble.getBondedPeripherals().catch(() => [])).forEach(report);
  const found = ble.onDiscoverPeripheral(report);
  let over = () => {};
  const ended = new Promise<void>((done) => (over = done));
  const stopped = ble.onStopScan(() => over());
  signal.addEventListener("abort", over);
  const late = setTimeout(over, (SEARCH_SECONDS + 2) * 1000);
  try {
    await ble.scan({ seconds: SEARCH_SECONDS });
    await ended;
  } catch {
    throw new PrinterProblem("Couldn't look for printers. Turn Bluetooth off and on, then try again.");
  } finally {
    clearTimeout(late);
    signal.removeEventListener("abort", over);
    found.remove();
    stopped.remove();
    await ble.stopScan().catch(() => undefined);
  }
}

/** A receipt printer that takes ESC/POS over Bluetooth Low Energy. It is let go after each bill, so another phone can use it. */
export function bluetoothPrinter(config: PrinterConfig, { id, name }: KnownPrinter): Printer {
  let send: ((bytes: Uint8Array) => Promise<void>) | null = null;
  let ble: Ble | null = null;

  const close = async () => {
    send = null;
    await ble?.disconnect(id).catch(() => undefined);
  };

  /** The place on the printer that takes text: the first pair in the settings that this printer has. */
  const target = async (b: Ble) => {
    const { characteristics = [] } = await b.retrieveServices(id);
    for (const service of (config.services ?? []).map(fullId)) {
      for (const wanted of (config.characteristics ?? []).map(fullId)) {
        const c = characteristics.find((x) => fullId(x.service) === service && fullId(x.characteristic) === wanted);
        if (c?.properties.Write || c?.properties.WriteWithoutResponse) return c;
      }
    }
    return null;
  };

  /** How much fits in one piece: what the settings say, or less when this printer takes less. */
  const pieceSize = async (b: Ble, answered: boolean) => {
    const wish = config.chunkBytes ?? SMALLEST_PIECE;
    const room =
      Platform.OS === "android"
        ? b.requestMTU(id, wish + 3).then((mtu) => mtu - 3)
        : answered
          ? b.getMaximumWriteValueLengthForWithResponse(id)
          : b.getMaximumWriteValueLengthForWithoutResponse(id);
    return Math.max(SMALLEST_PIECE, Math.min(wish, await room.catch(() => SMALLEST_PIECE)));
  };

  return {
    name,
    async open() {
      const b = (ble = await ready());
      let c: Awaited<ReturnType<typeof target>>;
      try {
        await inTime(b.connect(id));
        c = await target(b);
      } catch {
        await close();
        throw new PrinterProblem(`Couldn't connect to ${name}. Check that it is on, close to the phone and not connected elsewhere.`);
      }
      if (!c) {
        await close();
        throw new PrinterProblem(`${name} isn't a printer Marunthagam knows. Choose another, or ask for its ids to be added.`);
      }
      const { service, characteristic } = c;
      const answered = !!c.properties.Write;
      const size = await pieceSize(b, answered);
      send = async (bytes) => {
        for (const part of chunks(bytes, size)) {
          if (answered) await b.write(id, service, characteristic, Array.from(part), size);
          else await b.writeWithoutResponse(id, service, characteristic, Array.from(part), size);
          if (config.chunkPauseMs) await wait(config.chunkPauseMs);
        }
      };
    },
    async print({ lines }) {
      if (!send) throw new Error("open() comes first");
      try {
        await send(escposReceipt(lines));
      } catch {
        throw new PrinterProblem("The printer stopped. Check the paper and power, then print again.");
      }
      return true;
    },
    close,
  };
}
