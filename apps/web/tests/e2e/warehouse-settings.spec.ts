import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Warehouse settings (MKT-06, /admin/warehouses): a branch's default receiving and issuing warehouse on the MSW mocks.
 * The mocks keep state in memory, so the spec moves between pages by clicking. Synthetic names only.
 */
test.describe("warehouse settings", () => {
  test("owner sets a branch's default warehouses, and a default can't be made inactive", async ({ page }) => {
    await signUpThroughForm(page);
    // A reload wipes the in-memory mocks, so the sample switch starts this one with a "Main store" in Head office.
    await page.evaluate(() => sessionStorage.setItem("meno.mock.warehouses", "sample"));
    await page.goto("/admin/warehouses/");
    await expect(page.getByRole("heading", { name: "Warehouse settings" })).toBeVisible();

    // A branch with no warehouse says so and offers nothing to pick.
    const annaNagar = page.getByRole("form", { name: "Default warehouses of Anna Nagar" });
    await expect(annaNagar).toContainText("No active warehouses in this branch yet");

    const head = page.getByRole("form", { name: "Default warehouses of Head office" });
    await expect(head).toContainText("1 warehouse");
    await expect(head.getByRole("button", { name: "Save" })).toBeDisabled();
    await head.getByLabel("Receives stock into").click();
    await page.getByRole("option", { name: "Main store" }).click();
    await head.getByLabel("Issues stock from").click();
    await page.getByRole("option", { name: "Main store" }).click();
    await head.getByRole("button", { name: "Save" }).click();
    await expect(head.getByRole("status")).toHaveText("Saved");

    // Warehouse management refuses to switch the default off and says where to change it.
    await page.getByRole("button", { name: "Warehouse management" }).click();
    await expect(page.getByRole("heading", { name: "Warehouse management" })).toBeVisible();
    await page.getByRole("button", { name: "Edit Main store" }).click();
    const form = page.getByTestId("warehouse-form");
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("This is the branch's default warehouse.", { exact: false })).toBeVisible();
    await page.keyboard.press("Escape");

    // Clear the defaults, then it can be made inactive.
    await page.getByTestId("warehouse-settings-link").click();
    const again = page.getByRole("form", { name: "Default warehouses of Head office" });
    await expect(again.getByLabel("Receives stock into")).toContainText("Main store");
    await again.getByLabel("Receives stock into").click();
    await page.getByRole("option", { name: "None" }).click();
    await again.getByLabel("Issues stock from").click();
    await page.getByRole("option", { name: "None" }).click();
    await again.getByRole("button", { name: "Save" }).click();
    await expect(again.getByRole("status")).toHaveText("Saved");
    await page.getByRole("button", { name: "Warehouse management" }).click();
    await page.getByRole("button", { name: "Edit Main store" }).click();
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByTestId("warehouse-list").getByText("Main store")).toBeHidden();
  });
});
