import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** The owner's phone overview (/dashboard/owner, MOB-01) on the MSW mocks, at 1280 px and on a phone. Fake data only. */
const noSideScroll = () => document.documentElement.scrollWidth - document.documentElement.clientWidth;

/** A browser that records the notifications instead of showing them, and grants the permission when asked. */
const stubNotifications = () => {
  const shown: string[] = [];
  class Stub {
    static permission = "default";
    static requestPermission() {
      Stub.permission = "granted";
      return Promise.resolve("granted");
    }
    constructor(_title: string, options: { body: string }) {
      shown.push(options.body);
    }
  }
  Object.assign(window, { Notification: Stub, shownNotifications: shown });
};

test.describe("owner overview", () => {
  for (const scheme of ["light", "dark"] as const) {
    test(`shows figures, approvals and alerts and approves a request by keyboard (${scheme})`, async ({ page }, info) => {
      // The phone project is wider than the narrowest screen Marunthagam supports.
      if (info.project.name === "phone") await page.setViewportSize({ width: 375, height: 812 });
      await page.emulateMedia({ colorScheme: scheme });
      await signUpThroughForm(page);
      await page.goto("/dashboard/owner/");
      await expect(page.getByRole("heading", { level: 1, name: "Owner overview" })).toBeVisible();
      await expect(page.getByTestId("home-headline")).toContainText("Sales");
      await expect(page.getByTestId("owner-alerts")).toContainText("3 batches expire within 90 days");
      await expect(page.getByTestId("owner-expiry")).toBeVisible();
      await expect(page.getByTestId("owner-credit")).toBeVisible();
      await expect(page.locator("html")).toHaveClass(scheme === "dark" ? /dark/ : /^(?!.*\bdark\b)/);
      expect(await page.evaluate(noSideScroll)).toBeLessThanOrEqual(0);
      await page.screenshot({ path: info.outputPath(`owner-${scheme}.png`), fullPage: true });

      const approvals = page.getByTestId("owner-approvals");
      await expect(approvals).toContainText("2 pending");
      await approvals.getByTestId("owner-approval").filter({ hasText: "PO/0001" }).press("Enter");
      await expect(page.getByTestId("approval-detail")).toContainText("PO/0001");
      await page.getByTestId("approval-approve").press("Enter");
      await expect(page.getByTestId("approval-detail")).toContainText("Approved");
      await page.keyboard.press("Escape");
      await expect(approvals).toContainText("1 pending");
    });
  }

  test("a request is rejected with a reason, and an alert is marked read", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/owner/");
    await page.getByTestId("owner-approval").filter({ hasText: "PO/0001" }).click();
    await page.getByTestId("approval-reject").click();
    await page.getByRole("button", { name: "Reject" }).last().click();
    await expect(page.getByRole("dialog").last()).toContainText("Give a reason");
    await page.getByTestId("approval-reason").fill("Too much for one order");
    await page.getByRole("button", { name: "Reject" }).last().click();
    await expect(page.getByTestId("approval-note")).toHaveText("Too much for one order");
    await page.keyboard.press("Escape");

    const alerts = page.getByTestId("owner-alerts");
    await expect(alerts).toContainText("2 unread");
    await alerts.getByRole("button", { name: 'Mark "3 batches expire within 90 days" read' }).click();
    await expect(alerts).toContainText("1 unread");
  });

  test("phone alerts are turned on and off, and stay chosen", async ({ page }) => {
    await page.addInitScript(stubNotifications);
    await signUpThroughForm(page);
    await page.goto("/dashboard/owner/");
    const toggle = page.getByTestId("owner-phone-toggle");
    await expect(toggle).toHaveText("Turn on");
    await toggle.press("Enter");
    await expect(toggle).toHaveText("Turn off");
    // What was already on screen is not announced.
    expect(await page.evaluate(() => (window as unknown as { shownNotifications: string[] }).shownNotifications)).toEqual([]);
    await toggle.click();
    await expect(toggle).toHaveText("Turn on");
    await expect(page.locator('link[rel="manifest"]')).toHaveAttribute("href", "/owner-manifest.json");
  });
});
