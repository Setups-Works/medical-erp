/**
 * A Bluetooth receipt printer from the phone's browser (MOB-06): Web Bluetooth and ESC/POS. Which services and
 * characteristics a printer may use, how much is written at a time and the paper widths come from the server's
 * configuration (ADR-0031). The desktop counter prints through the operating system instead.
 * The receipt and its bytes are shared with the phone app: `@marunthagam/ui/receipt`.
 */
import type { PosOptions } from "@marunthagam/api-client";
import { appBridge } from "@/lib/publicAddress";
import { chunks } from "@marunthagam/ui/receipt";

export type PrinterConfig = NonNullable<PosOptions["bluetoothPrinter"]>;

/** The parts of Web Bluetooth used here; TypeScript has no types for it. */
type Characteristic = { properties: { write?: boolean; writeWithoutResponse?: boolean }; writeValueWithResponse: (v: BufferSource) => Promise<void>; writeValueWithoutResponse: (v: BufferSource) => Promise<void> };
type Service = { getCharacteristic: (uuid: string) => Promise<Characteristic> };
type Server = { connected: boolean; getPrimaryService: (uuid: string) => Promise<Service> };
type Device = { name?: string; gatt?: { connected: boolean; connect: () => Promise<Server> } };
type Bluetooth = { requestDevice: (options: { acceptAllDevices: boolean; optionalServices: string[] }) => Promise<Device> };

const bluetooth = () => (typeof navigator === "undefined" ? undefined : (navigator as unknown as { bluetooth?: Bluetooth }).bluetooth);
export const bluetoothSupported = () => Boolean(bluetooth()) && !appBridge()?.isDesktop;

export class PrinterError extends Error {}

/** The printer chosen last, kept for this visit so the phone asks only once. */
let chosen: Device | null = null;

export const forgetPrinter = () => {
  chosen = null;
};

/**
 * Connects and returns the writer. Call it first in the click handler: the browser only shows its list of devices while
 * the tap is fresh.
 */
export async function connectPrinter(config: PrinterConfig): Promise<{ name: string; print: (bytes: Uint8Array) => Promise<void> }> {
  const api = bluetooth();
  if (!api) throw new PrinterError("This browser can't use Bluetooth printers.");
  const services = config.services ?? [];
  if (services.length === 0) throw new PrinterError("No printer services are configured. Ask your administrator.");
  try {
    chosen ??= await api.requestDevice({ acceptAllDevices: true, optionalServices: services });
  } catch {
    throw new PrinterError("No printer was chosen. Switch the printer on, turn Bluetooth on and try again.");
  }
  const device = chosen;
  let characteristic: Characteristic | undefined;
  try {
    const server = await device.gatt!.connect();
    for (const service of services) {
      const found = await server.getPrimaryService(service).catch(() => null);
      if (!found) continue;
      for (const id of config.characteristics ?? []) {
        const candidate = await found.getCharacteristic(id).catch(() => null);
        if (candidate && (candidate.properties.write || candidate.properties.writeWithoutResponse)) {
          characteristic = candidate;
          break;
        }
      }
      if (characteristic) break;
    }
  } catch {
    chosen = null;
    throw new PrinterError("Couldn't connect to the printer. Check that it is on, close to the phone and not connected elsewhere.");
  }
  if (!characteristic) {
    chosen = null;
    throw new PrinterError(`${device.name ?? "That device"} isn't a printer Marunthagam knows. Choose another, or ask for its ids to be added.`);
  }
  const target = characteristic;
  return {
    name: device.name ?? "Printer",
    print: async (bytes) => {
      try {
        for (const part of chunks(bytes, config.chunkBytes ?? 100)) {
          if (target.properties.write) await target.writeValueWithResponse(part as BufferSource);
          else await target.writeValueWithoutResponse(part as BufferSource);
          if (config.chunkPauseMs) await new Promise((done) => setTimeout(done, config.chunkPauseMs));
        }
      } catch {
        chosen = null;
        throw new PrinterError("The printer stopped. Check the paper and power, then print again.");
      }
    },
  };
}
