import { createServer } from "node:net";
import { describe, expect, it } from "vitest";
import { isSerialPath, parseHardware } from "../src/devices/hardware/config";
import { displayFrame, displayLine, drawerKick } from "../src/devices/hardware/escpos";
import { labelBytes, parseLabelJob } from "../src/devices/hardware/label";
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
    expect(parseHardware({ drawer: { kind: "network", host: "a b;rm" }, display: { kind: "serial", path: "/etc/passwd" } })).toEqual({ drawer: { kind: "off" }, display: { kind: "off" }, label: { kind: "off" } });
    expect(isSerialPath("COM3") && isSerialPath("/dev/ttyUSB0") && isSerialPath("\\\\.\\COM12")).toBe(true);
    expect(parseHardware({ drawer: { kind: "system", printer: "-o evil" } }).drawer.kind).toBe("off");
  });

  it("keeps only a safe label printer", () => {
    expect(parseHardware({ label: { kind: "network", host: "192.168.1.60", dotsPerMm: 9, paper: "x", cut: "yes" } }).label).toEqual({ kind: "network", host: "192.168.1.60", port: 9100, dotsPerMm: 8, paper: "gap", cut: false });
    expect(parseHardware({ label: { kind: "system", printer: "-o evil" } }).label.kind).toBe("off");
  });

  it("refuses a label whose size and picture disagree", () => {
    const bits = new Uint8Array(4);
    expect(parseLabelJob({ width: 10, height: 2, bits, count: 1 })).toMatchObject({ width: 10, height: 2, count: 1 });
    for (const bad of [{ height: 3 }, { width: 17 }, { width: 0 }, { count: 0 }, { count: 1001 }, { count: 1.5 }, { bits: [0, 0, 0, 0] }, { width: 99999 }]) expect(parseLabelJob({ width: 10, height: 2, bits, count: 1, ...bad })).toBeNull();
    expect(parseLabelJob(null)).toBeNull();
  });

  it("prints each label as a raster image and feeds to the next one", () => {
    const job = { width: 10, height: 2, bits: Buffer.from([1, 2, 3, 4]), count: 2 };
    const label = [0x1d, 0x76, 0x30, 0, 2, 0, 2, 0, 1, 2, 3, 4];
    expect([...labelBytes(job, { paper: "gap", cut: true })]).toEqual([0x1b, 0x40, ...label, 0x1d, 0x0c, ...label, 0x1d, 0x0c]);
    expect([...labelBytes({ ...job, count: 1 }, { paper: "roll", cut: true })].slice(-4)).toEqual([0x1d, 0x56, 66, 0]);
    expect([...labelBytes({ ...job, count: 1 }, { paper: "roll", cut: false })].slice(-3)).toEqual([0x1b, 0x64, 3]);
  });

  it("splits a tall label into bands that together are the whole picture", () => {
    const bits = Buffer.from(Array.from({ length: 300 }, (_, i) => i % 251));
    const out = labelBytes({ width: 8, height: 300, bits, count: 1 }, { paper: "gap", cut: false });
    const got: number[] = [];
    let at = 2;
    while (out[at + 1] === 0x76) {
      const n = out[at + 6]! + out[at + 7]! * 256;
      got.push(...out.subarray(at + 8, at + 8 + n));
      at += 8 + n;
    }
    expect(got).toEqual([...bits]);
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
