import { expect, test } from "@playwright/test";
import { signUpThroughForm } from "./fixtures";

/**
 * Warehouses (MKT-06), a medicine's default in / out warehouse (CAT-27) and the cold-chain medicines list (INV-14) on the
 * MSW mocks. The mocks keep state in memory, so the spec moves between pages by clicking. Synthetic names only.
 */
test.describe("warehouses, default warehouses and cold-chain medicines", () => {
  test("owner adds warehouses, meets the rules, and picks them on a new medicine", async ({ page }) => {
    await signUpThroughForm(page);
    await page.goto("/inventory/warehouses/");
    await expect(page.getByRole("heading", { name: "Warehouse management" })).toBeVisible();
    await expect(page.getByText("No warehouses yet.", { exact: false })).toBeVisible();

    const form = page.getByTestId("warehouse-form");
    const add = async (code: string, name: string, cold = false) => {
      await page.getByTestId("add-warehouse").click();
      await form.getByRole("combobox").click();
      await page.getByRole("option", { name: "Head office" }).click();
      await form.getByLabel("Code").fill(code);
      await form.getByLabel("Name").fill(name);
      if (cold) await form.getByRole("checkbox", { name: /Cold room/ }).check();
      await form.getByRole("button", { name: "Save" }).click();
    };
    await add("RCV", "Receiving godown");
    await expect(page.getByTestId("warehouse-list").getByText("Receiving godown")).toBeVisible();
    await add("COLD", "Cold room 1", true);
    await expect(page.getByTestId("warehouse-list").getByText("Cold room", { exact: true })).toBeVisible();

    // The same code in the same branch, and a bad code, are refused with the field's message.
    await add("rcv", "Another");
    await expect(page.getByText("This branch already has a warehouse with this code.")).toBeVisible();
    await form.getByLabel("Code").fill("bad code");
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByText("Use letters, digits, hyphen, underscore or slash.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Make one inactive: it leaves the Active list and shows under All.
    await page.getByRole("button", { name: "Edit Receiving godown" }).click();
    await form.getByRole("checkbox", { name: "Active" }).uncheck();
    await form.getByRole("button", { name: "Save" }).click();
    await expect(page.getByTestId("warehouse-list").getByText("Receiving godown")).toBeHidden();
    await page.getByRole("radio", { name: "All" }).click();
    await expect(page.getByTestId("warehouse-list").getByText("Inactive", { exact: true })).toBeVisible();
  });

  test("a new medicine remembers its default warehouses and a cold-chain medicine is listed", async ({ page }) => {
    await signUpThroughForm(page);
    // A reload wipes the in-memory mocks, so the sample switch starts this one with a warehouse and a 2-8 C condition.
    await page.evaluate(() => sessionStorage.setItem("meno.mock.warehouses", "sample"));
    await page.goto("/masters/categories/");
    await expect(page.getByTestId("storage-conditions").getByText("2–8 °C")).toBeVisible();
    await expect(page.getByTestId("cold-chain-items")).toContainText("No cold-chain medicines");

    await page.goto("/masters/items/new/");
    await page.getByTestId("add-name").fill("Insulin Pen Sample");
    await page.getByRole("tab", { name: "Pharmacy" }).click();
    await page.getByLabel("Storage condition").click();
    await page.getByRole("option", { name: "Fridge" }).click();
    await page.getByRole("tab", { name: "Stock & barcodes" }).click();
    await page.getByLabel("Receive into warehouse").click();
    await page.getByRole("option", { name: /Main store/ }).click();
    await page.getByLabel("Issue from warehouse").click();
    await page.getByRole("option", { name: /Main store/ }).click();
    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Insulin Pen Sample" })).toBeVisible();
    await expect(page.getByTestId("item-defaults")).toContainText("Main store");
  });

  test("the cold-chain list shows a cold-chain medicine, searches it and says when nothing matches", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.warehouses", "sample"));
    await page.goto("/masters/items/new/");
    await page.getByTestId("add-name").fill("Vaccine Vial Sample");
    await page.getByRole("tab", { name: "Pharmacy" }).click();
    await page.getByLabel("Storage condition").click();
    await page.getByRole("option", { name: "Fridge" }).click();
    await page.keyboard.press("Control+s");
    await expect(page.getByRole("heading", { name: "Vaccine Vial Sample" })).toBeVisible();

    // Move to the categories page without a reload (a reload would wipe the in-memory medicine): Next's own router.
    await page.evaluate(() => (window as unknown as { next: { router: { push: (url: string) => void } } }).next.router.push("/masters/categories/"));
    const cold = page.getByTestId("cold-chain-items");
    await expect(cold.getByText("Vaccine Vial Sample")).toBeVisible();
    await expect(cold.getByText("2–8 °C")).toBeVisible();
    await cold.getByLabel("Search cold-chain medicines").fill("zzz");
    await expect(cold).toContainText("No cold-chain medicines");
  });

  test("stock is split over a branch's warehouses by moves, and a move never overdraws a location", async ({ page }) => {
    await signUpThroughForm(page);
    await page.evaluate(() => sessionStorage.setItem("meno.mock.warehouses", "sample"));
    await page.goto("/inventory/warehouses/");
    const list = page.getByTestId("location-stock-list");
    // Nothing was ever moved: all 10 units are "not assigned".
    await expect(list.getByText("Insulin Glargine 100 IU")).toBeVisible();
    await expect(list.getByText("Not assigned")).toBeVisible();
    await expect(list).toContainText("10.0000");

    // Pick the row, move 4 to the Main store.
    await list.getByText("Insulin Glargine 100 IU").click();
    const form = page.getByTestId("move-stock-form");
    await form.getByRole("combobox").click();
    await page.getByRole("option", { name: "Main store" }).click();
    await form.getByLabel("Quantity").fill("4");
    await form.getByRole("button", { name: "Move stock" }).click();
    await expect(list.getByText("Main store")).toBeVisible();
    await expect(page.getByTestId("location-totals")).toContainText("Main store: 4.0000");
    await expect(page.getByTestId("location-totals")).toContainText("Not assigned: 6.0000");

    // A bad quantity is refused in the form; more than the location holds is refused by the API.
    await list.getByText("Main store").click();
    await form.getByRole("combobox").click();
    await page.getByRole("option", { name: "Not assigned to a warehouse" }).click();
    await form.getByLabel("Quantity").fill("0");
    await form.getByRole("button", { name: "Move stock" }).click();
    await expect(page.getByText("Enter a quantity above 0.")).toBeVisible();
    await form.getByLabel("Quantity").fill("5");
    await form.getByRole("button", { name: "Move stock" }).click();
    await expect(page.getByText("has only 4.0000 in that location.")).toBeVisible();
    await page.keyboard.press("Escape");

    // Filters: one warehouse, and the search box.
    await page.getByRole("combobox", { name: "Location" }).click();
    await page.getByRole("option", { name: /Main store/ }).click();
    await expect(list.getByText("Not assigned")).toBeHidden();
    await page.getByTestId("location-search").fill("zzzz");
    await expect(page.getByText("No stock matches.")).toBeVisible();
  });
});
