import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Global keyboard shortcuts (NAV-04) and My keyboard shortcuts (/me/shortcuts) on the MSW mocks: Ctrl+/ opens the sheet,
 * Ctrl+B hides the sidebar, G sequences go to a built screen and say so for one that isn't built, keys typed in a field
 * are ignored, and the page lists the document's shortcuts. Fake data only.
 */
test.describe("keyboard shortcuts", () => {
  test("the sheet, the sidebar key and the G and N sequences", async ({ page, isMobile }) => {
    test.skip(isMobile === true, "a phone has no keyboard");
    await signUpThroughForm(page);
    await page.goto("/dashboard/");
    await expect(page.getByTestId("sidebar")).toBeVisible();
    await page.waitForTimeout(500); // the listeners attach after hydration

    await page.keyboard.press("Control+/");
    const sheet = page.getByTestId("shortcut-sheet");
    await expect(sheet).toBeVisible();
    await expect(sheet).toContainText("Command search");
    await sheet.getByLabel("Search shortcuts").fill("sidebar");
    await expect(sheet.getByTestId("shortcut-row")).toHaveCount(1);
    await page.keyboard.press("Escape");
    await expect(sheet).toBeHidden();

    const sidebar = page.getByTestId("sidebar");
    const before = await sidebar.getAttribute("data-state");
    await page.keyboard.press("Control+b");
    await expect(sidebar).not.toHaveAttribute("data-state", before ?? "");

    // G then a letter: a built screen opens, an unbuilt one says so, a field ignores the keys.
    await page.keyboard.press("g");
    await page.keyboard.press("m");
    await expect(page).toHaveURL(/\/masters\/items\/$/);
    await page.keyboard.press("g");
    await page.keyboard.press("o");
    await expect(page.getByText("Sales Orders isn’t available yet.")).toBeVisible();
    await page.keyboard.press("n");
    await page.keyboard.press("m");
    await expect(page.getByText(/isn’t available yet\./).first()).toBeVisible();
    await page.getByRole("searchbox").first().focus();
    await page.keyboard.type("gh");
    await expect(page).toHaveURL(/\/masters\/items\/$/);
  });

  test("My keyboard shortcuts lists them with what works today", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/dashboard/");
    await page.getByTestId("user-menu").click();
    await page.getByTestId("my-shortcuts-link").click();
    await expect(page).toHaveURL(/\/me\/shortcuts\/$/);
    await expect(page.getByRole("heading", { level: 1, name: "My keyboard shortcuts" })).toBeVisible();
    for (const g of ["global", "goto", "create", "list", "form", "grid", "desktop"]) await expect(page.getByTestId(`shortcut-group-${g}`)).toBeVisible();
    const goto = page.getByTestId("shortcut-group-goto");
    await expect(goto.getByTestId("shortcut-row").filter({ hasText: "Home dashboard" })).toContainText("Works now");
    await expect(goto.getByTestId("shortcut-row").filter({ hasText: "Sales orders (wholesale)" })).toContainText("With its screen");
    await page.getByTestId("shortcut-search").fill("theme");
    await expect(page.getByTestId("shortcut-row")).toHaveCount(1);
    await expect(page.getByTestId("shortcut-row")).toContainText("Ctrl+Alt+T");
    await page.getByTestId("shortcut-search").fill("zzzz");
    await expect(page.getByText("No shortcut matches.")).toBeVisible();
  });
});
