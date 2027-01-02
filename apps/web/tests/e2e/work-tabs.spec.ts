import { expect, test, type Page } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/** Work tabs on the counter PC: several bills and an invoice open at once. Synthetic medicines only. */
const shown = (page: Page) => page.locator("[data-testid=work-tab-pane]:not([hidden])");
const tabs = (page: Page) => page.getByTestId("work-tab");
const add = async (page: Page, name: string) => {
  await shown(page).getByTestId("pos-search").fill(name);
  await shown(page).getByTestId("pos-result").first().click();
  await expect(shown(page).getByTestId("pos-line")).toHaveCount(1);
};

test.beforeEach(async ({ page }) => {
  test.skip(test.info().project.name === "phone", "keys belong to the counter PC");
  await signUpThroughForm(page);
  await page.goto("/sales/pos/");
  await add(page, "feverfix");
});

test("each bill keeps its own lines, and Ctrl+1, Ctrl+2 switch between them", async ({ page }) => {
  await page.getByTestId("work-tab-add").click();
  await expect(tabs(page)).toHaveCount(2);
  await expect(shown(page).getByTestId("pos-line")).toHaveCount(0);
  await page.keyboard.press("Control+1");
  await expect(shown(page).getByTestId("pos-line")).toHaveCount(1);
  await page.keyboard.press("Control+2");
  await expect(shown(page).getByTestId("pos-line")).toHaveCount(0);
});

test("an invoice opens beside the bill and its dialog waits with it", async ({ page }) => {
  await page.getByTestId("work-tab-menu").click();
  await page.getByRole("menuitem", { name: "Invoice", exact: true }).click();
  await expect(page).toHaveURL(/\/sales\/invoices\/new\/$/);
  await expect(page.getByRole("dialog")).toBeVisible();
  await page.keyboard.press("Control+1");
  await expect(page).toHaveURL(/\/sales\/pos\/$/);
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await page.keyboard.press("Control+2");
  await expect(page.getByRole("dialog")).toBeVisible();
});

test("closing a typed bill asks first", async ({ page }) => {
  await page.getByTestId("work-tab-close").click();
  await page.getByRole("button", { name: "Keep it" }).click();
  await expect(shown(page).getByTestId("pos-line")).toHaveCount(1);
  await page.getByTestId("work-tab-close").click();
  await page.getByTestId("confirm-action").click();
  await expect(page).toHaveURL(/\/dashboard\/$/);
  await expect(tabs(page)).toHaveCount(0);
});
