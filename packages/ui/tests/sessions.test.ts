import { expect, it } from "vitest";
import { deviceName, isPhone } from "../src/sessions";

const WEBKIT = "AppleWebKit/537.36 (KHTML, like Gecko)";
it.each([
  ["MarunthagamApp (iPhone; iOS)", "Marunthagam app on iPhone", true],
  ["MarunthagamApp (SM-A546E; Android)", "Marunthagam app on SM-A546E", true],
  [`Mozilla/5.0 (Windows NT 10.0; Win64; x64) ${WEBKIT} Chrome/149.0.0.0 Safari/537.36`, "Chrome on Windows", false],
  [`Mozilla/5.0 (Windows NT 10.0; Win64; x64) ${WEBKIT} Chrome/149.0.0.0 Safari/537.36 Edg/149.0`, "Edge on Windows", false],
  [`Mozilla/5.0 (Windows NT 10.0) ${WEBKIT} Marunthagam/1.0 Chrome/149.0.0.0 Electron/44.0 Safari/537.36`, "Desktop app on Windows", false],
  ["Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 Version/26.0 Mobile/15E148 Safari/604.1", "Safari on iPhone", true],
  ["Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 Chrome/149.0.0.0 Mobile Safari/537.36", "Chrome on Android", true],
  ["Old counter PC", "Old counter PC", false],
  ["", "Unknown browser", false],
  [undefined, "Unknown browser", false],
])("names %s", (device, name, phone) => {
  expect(deviceName(device)).toBe(name);
  expect(isPhone(device)).toBe(phone);
});
