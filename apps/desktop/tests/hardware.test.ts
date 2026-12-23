import { createServer } from "node:net";
import { describe, expect, it } from "vitest";
import { isSerialPath, parseHardware } from "../src/devices/hardware/config";
import { displayFrame, displayLine, drawerKick } from "../src/devices/hardware/escpos";
import { sendNetwork } from "../src/devices/hardware/send";

describe("cash drawer and pole display (POS-13)", () => {
  it("builds the ESC/POS drawer pulse", () => {
    expect([...drawerKick(2, 50, 500)]).toEqual([0x1b, 0x70, 0, 25, 250]);
    expect(drawerKick(5, 1000, 1)[2]).toBe(1);
    expect(drawerKick(5, 1000, 1)[3]).toBe(255);
  });

  it("fits two lines to the display", () => {
    expect(displayLine("Total ₹12.50", 20)).toBe("Total Rs 12.50      ");
    expect(displayLine("A very long medicine name", 10)).toBe("A very lon");
    expect(displayFrame("a", "b", 8).length).toBe(3 + 16);
  });

  it("keeps only safe settings", () => {
    expect(parseHardware({ drawer: { kind: "network", host: "192.168.1.50" } }).drawer).toMatchObject({ kind: "network", port: 9100, pin: 2 });
    expect(parseHardware({ drawer: { kind: "network", host: "a b;rm" }, display: { kind: "serial", path: "/etc/passwd" } })).toEqual({ drawer: { kind: "off" }, display: { kind: "off" } });
    expect(isSerialPath("COM3") && isSerialPath("/dev/ttyUSB0") && isSerialPath("\\\\.\\COM12")).toBe(true);
    expect(parseHardware({ drawer: { kind: "system", printer: "-o evil" } }).drawer.kind).toBe("off");
  });

  it("sends the bytes to a network printer", async () => {
    let got = Buffer.alloc(0);
    let done: () => void;
    const received = new Promise<void>((r) => (done = r));
    const server = createServer((s) => s.on("data", (d) => (got = Buffer.concat([got, d]))).on("end", () => done()));
    await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
    await sendNetwork("127.0.0.1", (server.address() as { port: number }).port, drawerKick(2, 50, 500));
    await received;
    server.close();
    expect(got.length).toBe(5);
  });
});
