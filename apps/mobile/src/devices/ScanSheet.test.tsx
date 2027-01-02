import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { AppState, Linking, Vibration } from "react-native";
import { renderScreen } from "../../tests/support/render";
import { ScanSheet } from "./ScanSheet";

type Camera = { onBarcodeScanned: (r: { data: string }) => void; onMountError: () => void; barcodeScannerSettings: { barcodeTypes: string[] } };
const phone = (globalThis as unknown as { mockPhone: { camera: { granted: boolean; canAskAgain: boolean }; scan: Camera | null; ask?: jest.Mock } }).mockPhone;
const GS = String.fromCharCode(29);
const PACK = `010890123456789417280731${"10"}B12${GS}21SN1`;

const show = (data: string) => act(async () => phone.scan?.onBarcodeScanned({ data }));

beforeEach(() => {
  phone.camera = { granted: true, canAskAgain: true };
  phone.scan = null;
  phone.ask = undefined;
  jest.spyOn(Vibration, "vibrate").mockImplementation(() => undefined);
});
afterEach(() => jest.restoreAllMocks());

it("splits a GS1 pack code into product, batch and expiry, and closes", async () => {
  const onCode = jest.fn();
  const onClose = jest.fn();
  await renderScreen(<ScanSheet open onClose={onClose} onCode={onCode} />);
  expect(phone.scan?.barcodeScannerSettings.barcodeTypes).toEqual(expect.arrayContaining(["ean13", "code128", "qr", "datamatrix"]));
  await show(PACK);
  await show(PACK);
  expect(onCode).toHaveBeenCalledTimes(1);
  expect(onCode).toHaveBeenCalledWith({ codes: ["08901234567894", "8901234567894"], batchNo: "B12", expiryMonth: "2028-07" });
  expect(onClose).toHaveBeenCalledTimes(1);
});

it("stays open and says what was wrong, and keeps going for a count", async () => {
  const onClose = jest.fn();
  await renderScreen(<ScanSheet open many onClose={onClose} onCode={async ({ codes }) => (codes[0] === "8901234567894" ? undefined : "No medicine has this code.")} />);
  await show("ABC-1");
  expect(screen.getByText("No medicine has this code.")).toBeTruthy();
  await show("8901234567894");
  expect(screen.queryByText("No medicine has this code.")).toBeNull();
  expect(onClose).not.toHaveBeenCalled();
});

it("turns the torch on and off", async () => {
  await renderScreen(<ScanSheet open onClose={jest.fn()} onCode={jest.fn()} />);
  await fireEvent.press(screen.getByRole("button", { name: "Turn the torch on" }));
  expect(screen.getByTestId("camera").props.torch).toBe(true);
  await fireEvent.press(screen.getByRole("button", { name: "Turn the torch off" }));
  expect(screen.getByTestId("camera").props.torch).toBe(false);
});

it("takes a typed code without the camera, and refuses one with a wrong check digit", async () => {
  phone.camera = { granted: false, canAskAgain: true };
  const onCode = jest.fn();
  await renderScreen(<ScanSheet open onClose={jest.fn()} onCode={onCode} />);
  const box = screen.getByLabelText("Or type the code");
  await fireEvent.press(screen.getByRole("button", { name: "Use this code" }));
  expect(screen.getByText("Scan or type the barcode.")).toBeTruthy();
  await fireEvent.changeText(box, "8901234567894");
  await fireEvent.press(screen.getByRole("button", { name: "Use this code" }));
  expect(screen.getByText(/check digit/)).toBeTruthy();
  expect(onCode).not.toHaveBeenCalled();
  await fireEvent.changeText(box, "8901234567890");
  await fireEvent.press(screen.getByRole("button", { name: "Use this code" }));
  expect(onCode).toHaveBeenCalledWith({ codes: ["8901234567890"] });
});

it("says why before the phone asks, and shows the way to the settings after a refusal", async () => {
  phone.camera = { granted: false, canAskAgain: true };
  phone.ask = jest.fn();
  const settings = jest.spyOn(Linking, "openSettings").mockResolvedValue();
  let wake: (s: "active" | "background") => void = () => undefined;
  jest.spyOn(AppState, "addEventListener").mockImplementation((_, f) => {
    wake = f as typeof wake;
    return { remove: () => undefined } as never;
  });
  await renderScreen(<ScanSheet open onClose={jest.fn()} onCode={jest.fn()} />);
  expect(screen.getByText(/No picture is taken or kept/)).toBeTruthy();
  expect(phone.ask).not.toHaveBeenCalled();
  await fireEvent.press(screen.getByRole("button", { name: "Use the camera" }));
  expect(phone.ask).toHaveBeenCalledTimes(1);

  phone.camera = { granted: false, canAskAgain: false };
  await act(async () => wake("active"));
  await fireEvent.press(screen.getByRole("button", { name: "Open settings" }));
  expect(settings).toHaveBeenCalled();
  expect(screen.queryByTestId("camera")).toBeNull();

  phone.camera = { granted: true, canAskAgain: true };
  await act(async () => wake("active"));
  await waitFor(() => expect(screen.getByTestId("camera")).toBeTruthy());
  await act(async () => wake("background"));
  expect(screen.queryByTestId("camera")).toBeNull();
});

it("falls back to typing when the camera fails", async () => {
  await renderScreen(<ScanSheet open onClose={jest.fn()} onCode={jest.fn()} />);
  await act(async () => phone.scan?.onMountError());
  expect(screen.getByText(/camera doesn't work right now/)).toBeTruthy();
  expect(screen.getByLabelText("Or type the code")).toBeTruthy();
});
