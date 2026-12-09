import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Suspended bills (POS-09, /sales/pos/held) on the MSW mocks: the seeded list, search, the status filter, "Only mine",
 * paging, the details drawer, discarding (with its confirmation, a stale version and a bill that is no longer held),
 * "Resume at the counter" shown as not built yet, the honest empty state, a failed load with retry, a person without the
 * permission, a view-only person, the keyboard, and the phone and counter-PC widths. Bills are synthetic: the mock seeds
 * four open bills and one discarded one. A held bill reserves no stock and works out no price or tax.
 */
const list = (page: Page) => page.locator('[data-testid="hld-table"], [data-testid="hld-list"]');
const setFlag = (page: Page, value: string | null) => page.evaluate((v) => (v === null ? sessionStorage.removeItem("meno.mock.heldbills") : sessionStorage.setItem("meno.mock.heldbills", v)), value);
const rows = (page: Page) => page.getByTestId("hld-open");

/** Changes a stored bill the way "someone else" would (the mock keeps its bills in sessionStorage). */
const changeStored = (page: Page, label: string, change: Record<string, unknown>) =>
  page.evaluate(
    ([name, patch]) => {
      const all = JSON.parse(sessionStorage.getItem("meno.mock-held-bills.v1") ?? "{}") as Record<string, { bills: { label?: string; version: number }[] }>;
      for (const t of Object.values(all)) for (const b of t.bills) if (b.label === name) Object.assign(b, patch);
      sessionStorage.setItem("meno.mock-held-bills.v1", JSON.stringify(all));
    },
    [label, change] as const,
  );

async function open(page: Page) {
  await signUpThroughForm(page);
  await page.goto("/sales/pos/held/");
  await expect(page.getByRole("heading", { level: 1, name: "Suspended bills" })).toBeVisible();
  await expect(rows(page).first()).toBeVisible();
}

test.describe("suspended bills", () => {
  test("lists the open bills newest first with the summary, and offers no way to hold one here", async ({ page }) => {
    await open(page);
    await expect(rows(page)).toHaveCount(4);
    await expect(rows(page).first()).toHaveText("Counter 2 / lady in red");
    await expect(page.getByText("Asha Devi").first()).toBeVisible();
    await expect(page.getByText("Unnamed bill").first()).toBeVisible();
    await expect(page.getByText("Walk-in customer").first()).toBeVisible();
    await expect(page.getByText("Priya Nair").first()).toBeVisible();
    await expect(page.getByText("Test Owner").first()).toBeVisible();
    await expect(page.getByText(/ago|Just now/).first()).toBeVisible();
    await expect(page.getByTestId("hld-open-count")).toHaveText("4");
    await expect(page.getByTestId("hld-discarded-count")).toHaveText("1");
    await expect(page.getByTestId("hld-note")).toContainText("reserves no stock");
    await expect(page.getByTestId("hld-note")).toContainText("up to 50 open bills");
    await expect(page.getByRole("button", { name: /hold a new bill|new bill/i })).toHaveCount(0);
    await expect(page.getByText("Left without buying")).toHaveCount(0);
  });

  test("search needs two letters and finds a bill, a customer or a medicine", async ({ page }) => {
    await open(page);
    const search = page.getByTestId("hld-search");
    await search.fill("a");
    await expect(page.getByText("Type at least 2 letters to search.")).toBeVisible();
    await expect(rows(page)).toHaveCount(4);
    await search.fill("asha");
    await expect(rows(page)).toHaveCount(1);
    await search.fill("rack 3");
    await expect(rows(page)).toHaveCount(1);
    await search.fill("pantoprazole");
    await expect(rows(page).first()).toBeVisible();
    await search.fill("zzzz");
    await expect(page.getByText("No suspended bills match.")).toBeVisible();
    await search.fill("");
    await expect(rows(page)).toHaveCount(4);
  });

  test("the status filter switches between open, discarded and all", async ({ page }) => {
    await open(page);
    await page.getByRole("radio", { name: "Discarded" }).click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toHaveText("Left without buying");
    await expect(page.getByText("Discarded", { exact: true }).first()).toBeVisible();
    await page.getByRole("radio", { name: "All" }).click();
    await expect(rows(page)).toHaveCount(5);
    await page.getByRole("radio", { name: "Open" }).click();
    await expect(rows(page)).toHaveCount(4);
  });

  test("Only mine shows the bills the signed-in person held", async ({ page }) => {
    await open(page);
    await page.getByTestId("hld-mine").check();
    await expect(rows(page)).toHaveCount(2);
    await expect(page.getByText("Priya Nair")).toHaveCount(0);
    await expect(page.getByTestId("hld-open-count")).toHaveText("2");
    await page.getByTestId("hld-mine").uncheck();
    await expect(rows(page)).toHaveCount(4);
  });

  test("pages through many bills", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/held/");
    await setFlag(page, "many");
    await page.reload();
    await expect(rows(page)).toHaveCount(25);
    await expect(page.getByText("Showing 1–25 of 60")).toBeVisible();
    await expect(rows(page).first()).toHaveText("Bill 01");
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(page.getByText("Showing 26–50 of 60")).toBeVisible();
    await expect(rows(page).first()).toHaveText("Bill 26");
    await page.getByRole("button", { name: "Next", exact: true }).click();
    await expect(rows(page)).toHaveCount(10);
    await expect(page.getByRole("button", { name: "Next", exact: true })).toBeDisabled();
    await expect(page.getByTestId("hld-open-count")).toHaveText("60");
  });

  test("a row opens a drawer with the lines as sent, and Resume says it is not built yet", async ({ page }) => {
    await open(page);
    await rows(page).first().click();
    const drawer = page.getByTestId("hld-drawer");
    await expect(drawer).toBeVisible();
    await expect(page.getByRole("dialog", { name: /Suspended bill: Counter 2 \/ lady in red/ })).toBeVisible();
    await expect(drawer).toContainText("Asha Devi");
    await expect(drawer).toContainText("Test Owner");
    const lines = page.getByTestId("hld-drawer-lines");
    await expect(lines).toContainText("Amoxycillin 500 Capsule");
    await expect(lines).toContainText("AX-2201");
    await expect(lines).toContainText("10 + 1 free");
    await expect(lines).toContainText("₹112.50");
    await expect(lines).toContainText("10%");
    await expect(page.getByTestId("hld-drawer-note")).toContainText("Totals are worked out at the counter");
    await expect(page.getByTestId("hld-drawer-resume")).toBeDisabled();
    await expect(page.getByTestId("hld-resume-note")).toHaveText("Not built yet");
    await expect(page.getByTestId("hld-resume-reason")).toContainText("needs the POS billing screen");
    await page.keyboard.press("Escape");
    await expect(drawer).toBeHidden();
  });

  test("the list is keyboard operable: Enter opens the drawer and Escape closes it", async ({ page }) => {
    await open(page);
    const first = rows(page).first();
    await first.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByTestId("hld-drawer")).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByTestId("hld-drawer")).toBeHidden();
  });

  test("discarding asks first, keeps the bill as Discarded and updates the counts", async ({ page }) => {
    await open(page);
    await rows(page).filter({ hasText: "Rack 3 customer" }).click();
    await page.getByTestId("hld-drawer-discard").click();
    const dialog = page.getByRole("dialog", { name: "Discard Rack 3 customer?" });
    await expect(dialog).toContainText("This cannot be undone. The bill is kept in the list as Discarded.");
    await dialog.getByRole("button", { name: "Keep the bill" }).click();
    await expect(dialog).toBeHidden();
    await expect(rows(page)).toHaveCount(4);

    await page.getByTestId("hld-drawer-discard").click();
    await page.getByTestId("hld-discard-confirm").click();
    await expect(page.getByText("Rack 3 customer discarded.")).toBeVisible();
    await expect(page.getByTestId("hld-drawer")).toBeHidden();
    await expect(rows(page)).toHaveCount(3);
    await expect(page.getByTestId("hld-open-count")).toHaveText("3");
    await expect(page.getByTestId("hld-discarded-count")).toHaveText("2");
    await page.getByRole("radio", { name: "Discarded" }).click();
    await expect(rows(page)).toHaveCount(2);
    await rows(page).filter({ hasText: "Rack 3 customer" }).click();
    await expect(page.getByTestId("hld-drawer")).toContainText("Discarded");
    await expect(page.getByTestId("hld-drawer-discard")).toHaveCount(0);
  });

  test("a bill changed by someone else says so and reloads", async ({ page }) => {
    await open(page);
    await rows(page).filter({ hasText: "Waiting for card" }).click();
    await expect(page.getByTestId("hld-drawer")).toContainText("Gone to the car");
    await changeStored(page, "Waiting for card", { version: 5 });
    await page.getByTestId("hld-drawer-discard").click();
    await page.getByTestId("hld-discard-confirm").click();
    await expect(page.getByTestId("hld-dialog-error")).toContainText("Someone else changed this bill just now");
    await expect(page.getByTestId("hld-discard-confirm")).toHaveCount(0);
    await page.getByTestId("hld-dialog-reload").click();
    await expect(page.getByTestId("hld-dialog-error")).toBeHidden();
    await expect(rows(page).filter({ hasText: "Waiting for card" })).toHaveCount(1); // still open: nothing was discarded
  });

  test("a bill that was discarded meanwhile says it is no longer on hold", async ({ page }) => {
    await open(page);
    await rows(page).filter({ hasText: "Waiting for card" }).click();
    await expect(page.getByTestId("hld-drawer")).toBeVisible();
    await changeStored(page, "Waiting for card", { status: "DISCARDED", version: 1 });
    await page.getByTestId("hld-drawer-discard").click();
    await page.getByTestId("hld-discard-confirm").click();
    await expect(page.getByTestId("hld-dialog-error")).toContainText("no longer on hold");
    await page.getByTestId("hld-dialog-reload").click();
    await page.getByTestId("hld-drawer").waitFor({ state: "visible" });
    await expect(page.getByTestId("hld-drawer")).toContainText("Discarded");
    await expect(page.getByTestId("hld-drawer-discard")).toHaveCount(0);
  });

  test("an empty list says so honestly", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/held/");
    await setFlag(page, "empty");
    await page.reload();
    await expect(page.getByText("No suspended bills. A bill held at the counter shows up here.")).toBeVisible();
    await expect(page.getByTestId("hld-open-count")).toHaveText("0");
    await expect(page.getByTestId("hld-discarded-count")).toHaveText("0");
    await expect(rows(page)).toHaveCount(0);
  });

  test("a failed load says so and Try again recovers", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/held/");
    await setFlag(page, "error");
    await page.reload();
    await expect(page.getByTestId("hld-retry")).toBeVisible();
    await expect(page.getByText("Couldn't load the suspended bills.").or(page.getByText(/went wrong on our side/))).toBeVisible();
    await setFlag(page, null);
    await page.getByTestId("hld-retry").click();
    await expect(rows(page).first()).toBeVisible();
  });

  test("a person without the permission sees a friendly message", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/held/");
    await setFlag(page, "noaccess");
    await page.reload();
    await expect(page.getByTestId("hld-denied")).toContainText("You don’t have permission to see suspended bills.");
    await expect(list(page)).toHaveCount(0);
  });

  test("a view-only person can look but not discard", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/sales/pos/held/");
    await setFlag(page, "viewonly");
    await page.reload();
    await rows(page).first().click();
    await expect(page.getByTestId("hld-drawer")).toBeVisible();
    await expect(page.getByTestId("hld-drawer-resume")).toBeDisabled();
    await expect(page.getByTestId("hld-drawer-discard")).toHaveCount(0);
  });

  for (const [name, size] of [["phone", { width: 375, height: 800 }], ["counter PC", { width: 1280, height: 800 }]] as const) {
    test(`fits on a ${name} without sideways scrolling`, async ({ page }) => {
      await page.setViewportSize(size);
      await open(page);
      const overflow = async () => page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
      expect(await overflow()).toBe(false);
      await rows(page).first().click();
      await expect(page.getByTestId("hld-drawer-lines")).toBeVisible();
      expect(await overflow()).toBe(false);
    });
  }
});
