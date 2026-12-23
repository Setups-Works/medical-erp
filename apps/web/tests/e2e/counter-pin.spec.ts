import { expect, test, type Page } from "@playwright/test";
import { OWNER, signUpThroughForm } from "./fixtures";

/** Counter PIN and the lock screen (PLT-10) on the MSW mocks, with a stand-in for the desktop app's device bridge. */
const DEVICE = "0192f3a4-9000-7000-8000-000000000001";
const COLLEAGUE = { id: "0192f3a4-9000-7000-8000-000000000002", name: "Asha Billing", pin: "4821" };

async function counterComputer(page: Page) {
  await page.addInitScript((deviceId) => {
    const w = window as unknown as { meno: unknown; goIdle?: () => void };
    w.meno = {
      device: { get: async () => ({ id: deviceId, name: "Front counter" }), set: async () => true, wipe: async () => true },
      onIdleLock: (handler: () => void) => {
        w.goIdle = handler;
        return () => undefined;
      },
    };
  }, DEVICE);
}

/** Registers the stand-in device and adds a colleague with a PIN to the mock business. */
async function addDeviceAndColleague(page: Page) {
  await page.evaluate(
    ({ deviceId, colleague }) => {
      const db = JSON.parse(sessionStorage.getItem("meno.mock-db.v1") ?? "{}") as { users: Record<string, unknown>[]; tenants: Record<string, Record<string, unknown>> };
      const owner = db.users[0]!;
      const tenant = db.tenants[owner.tenantId as string]!;
      tenant.devices = [{ id: deviceId, branchId: "b-1", name: "Front counter", active: true, registeredAt: new Date().toISOString(), version: 0 }];
      db.users.push({ ...owner, id: colleague.id, email: "asha@e2e.test", mobile: "9876500000", fullName: colleague.name });
      sessionStorage.setItem("meno.mock-db.v1", JSON.stringify(db));
      sessionStorage.setItem("meno.mock-state.counter-pins", JSON.stringify({ [colleague.id]: colleague.pin }));
    },
    { deviceId: DEVICE, colleague: COLLEAGUE },
  );
}

async function setMyPin(page: Page, pin: string) {
  await page.goto("/me/counter-pin/");
  await page.getByTestId("pin-password").fill(OWNER.password);
  await page.getByTestId("pin-new").fill(pin);
  await page.getByTestId("pin-confirm").fill(pin);
  await page.getByTestId("pin-save").click();
  await expect(page.getByTestId("pin-state")).toContainText("You have a counter PIN.");
}

test.describe("counter PIN", () => {
  test("sets, checks and removes the PIN", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/me/counter-pin/");
    await expect(page.getByTestId("pin-state")).toContainText("don’t have a counter PIN");
    await page.getByTestId("pin-password").fill(OWNER.password);
    await page.getByTestId("pin-new").fill("12");
    await page.getByTestId("pin-confirm").fill("13");
    await page.getByTestId("pin-save").click();
    await expect(page.getByText("Use 4 to 6 digits.")).toBeVisible();
    await page.getByTestId("pin-password").fill("wrong-password-1");
    await page.getByTestId("pin-new").fill("5173");
    await page.getByTestId("pin-confirm").fill("5173");
    await page.getByTestId("pin-save").click();
    await expect(page.getByText("That password is wrong.")).toBeVisible();
    await setMyPin(page, "5173");
    await page.getByTestId("pin-remove-password").fill(OWNER.password);
    await page.getByTestId("pin-remove").click();
    await expect(page.getByTestId("pin-state")).toContainText("don’t have a counter PIN");
  });

  test("Ctrl+Alt+L locks, the page stays, and a colleague takes over with their PIN", async ({ page }) => {
    await counterComputer(page);
    await signUpThroughForm(page);
    await addDeviceAndColleague(page);
    await page.goto("/me/counter-pin/");
    // Something typed but not saved stands in for the bill being made: it must survive the lock and the switch.
    await page.getByTestId("pin-new").fill("999");
    await page.keyboard.press("Control+Alt+L");
    await expect(page.getByTestId("lock-screen-dialog")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("lock-screen-dialog")).toBeVisible();
    await expect(page.getByTestId("lock-person")).toHaveText(COLLEAGUE.name);
    await page.getByTestId("lock-pin").fill("0000");
    await page.getByTestId("lock-pin").press("Enter");
    await expect(page.getByTestId("lock-error")).toContainText("That PIN is wrong.");
    await page.getByTestId("lock-pin").fill(COLLEAGUE.pin);
    await page.getByTestId("lock-pin").press("Enter");
    await expect(page.getByTestId("lock-screen-dialog")).toBeHidden();
    await expect(page.getByTestId("pin-new")).toHaveValue("999");
    await expect(page.getByRole("button", { name: `Account: ${COLLEAGUE.name}` })).toBeVisible();
  });

  test("the bill being made survives a change of user", async ({ page }) => {
    await counterComputer(page);
    await signUpThroughForm(page);
    await addDeviceAndColleague(page);
    await page.goto("/sales/pos/");
    await page.getByTestId("pos-search").fill("acme");
    await page.getByRole("list", { name: "Matching medicines" }).getByRole("button").first().click();
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
    await page.keyboard.press("Control+Alt+L");
    await expect(page.getByTestId("lock-person")).toHaveText(COLLEAGUE.name);
    await page.getByTestId("lock-pin").fill(COLLEAGUE.pin);
    await page.getByTestId("lock-pin").press("Enter");
    await expect(page.getByTestId("lock-screen-dialog")).toBeHidden();
    await expect(page.getByTestId("pos-line")).toHaveCount(1);
  });

  test("a locked browser stays locked after a reload and opens with the password", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/me/counter-pin/");
    await expect(page.getByTestId("counter-pin")).toBeVisible();
    await page.keyboard.press("Control+Alt+L");
    await page.reload();
    await expect(page.getByTestId("lock-screen-dialog")).toBeVisible();
    await page.getByTestId("lock-password").fill(OWNER.password);
    await page.getByTestId("lock-password").press("Enter");
    await expect(page.getByTestId("lock-screen-dialog")).toBeHidden();
  });

  test("the idle lock locks a person with a PIN and signs out one without", async ({ page }) => {
    await counterComputer(page);
    await signUpThroughForm(page);
    await addDeviceAndColleague(page);
    await setMyPin(page, "5173");
    await page.evaluate(() => (window as unknown as { goIdle: () => void }).goIdle());
    await expect(page.getByTestId("lock-screen-dialog")).toBeVisible();
    await page.getByTestId("lock-pin").fill("5173");
    await page.getByTestId("lock-pin").press("Enter");
    await expect(page.getByTestId("lock-screen-dialog")).toBeHidden();
    await page.getByTestId("pin-remove-password").fill(OWNER.password);
    await page.getByTestId("pin-remove").click();
    await expect(page.getByTestId("pin-state")).toContainText("don’t have a counter PIN");
    await page.evaluate(() => (window as unknown as { goIdle: () => void }).goIdle());
    await expect(page).toHaveURL(/\/login\/$/);
  });
});
