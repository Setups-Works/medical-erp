import { ApiError } from "@marunthagam/api-client";
import { session } from "@/api/session";
import { answer, keychain } from "../../tests/support/phone";
import { dropCopiesOfOthers, withCopy } from "./copies";
import { newId } from "./id";
import { ago } from "./SavedNote";

jest.mock("expo-secure-store", () => jest.requireActual("../../tests/support/phone").secureStoreMock());

const signal = new AbortController().signal;
const noSignal = () => Promise.reject(new ApiError(0, {}));
const as = (id: string) => session.start({ ...answer(1), user: { ...answer(1).user, id } }, "x");
const customer = { id: "c1", name: "Anbu", phone: "9000000001", due: "1250.5000", gstin: "33AAAAA0000A1Z5", healthNotes: "diabetic" };

beforeEach(async () => {
  keychain.clear();
  await session.end();
  await dropCopiesOfOthers();
  await as("u1");
});

test("keeps only the named fields, and gives them with their time when there is no answer", async () => {
  const kept = { id: "c1", code: undefined, name: "Anbu", phone: "9000000001", due: "1250.5000" };
  expect(await withCopy("customers", async () => [customer])({ signal })).toEqual({ data: [kept], savedAt: null });
  const copy = await withCopy("customers", noSignal)({ signal });
  expect(copy.savedAt).toMatch(/^20\d\d-/);
  expect(copy.data).toEqual([JSON.parse(JSON.stringify(kept))]);
});

test("nothing saved, or the server refused: the error is shown", async () => {
  await expect(withCopy("customers", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
  await withCopy("customers", async () => [customer])({ signal });
  await expect(withCopy("customers", () => Promise.reject(new ApiError(403, {})))({ signal })).rejects.toMatchObject({ status: 403 });
});

test("another person never gets them, and after signing out they are gone", async () => {
  await withCopy("customers", async () => [customer])({ signal });
  await as("u2");
  await expect(withCopy("customers", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
  await session.end();
  await dropCopiesOfOthers();
  await as("u1");
  await expect(withCopy("customers", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
});

test("an answer that comes after signing out is not saved", async () => {
  await withCopy("customers", async () => {
    await session.end();
    return [customer];
  })({ signal });
  await as("u1");
  await expect(withCopy("customers", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
});

test("each branch has its own copy", async () => {
  session.setBranch("b1");
  await withCopy("medicines", async () => [{ id: "i1", name: "Dolo 650" }])({ signal });
  session.setBranch("b2");
  await expect(withCopy("medicines", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
});

test("a salesman's day ends after the business's hours, and when the phone's date is set back", async () => {
  const day = { me: { offlineHours: 12 }, day: {}, sheets: {}, names: [] };
  await withCopy("day", async () => day)({ signal });
  const at = Date.now();
  const clock = jest.spyOn(Date, "now");
  clock.mockReturnValue(at + 11 * 3_600_000);
  expect((await withCopy("day", noSignal)({ signal })).data.me.offlineHours).toBe(12);
  for (const wrong of [at + 13 * 3_600_000, at - 3_600_000]) {
    clock.mockReturnValue(wrong);
    await expect(withCopy("day", noSignal)({ signal })).rejects.toMatchObject({ status: 0 });
  }
  clock.mockRestore();
});

test("ids are version 7 UUIDs in the order they were made, and never the same", () => {
  const ids = [1, 2, 1_798_000_000_000].map((t) => newId(t));
  ids.forEach((id) => expect(id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/));
  expect([...ids].sort()).toEqual(ids);
  expect(Number.parseInt(ids[2]!.replace(/-/g, "").slice(0, 12), 16)).toBe(1_798_000_000_000);
  expect(newId(5)).not.toBe(newId(5));
});

test.each([
  [0, "just now"],
  [-5, "just now"],
  [1, "1 minute ago"],
  [59, "59 minutes ago"],
  [60, "1 hour ago"],
  [47 * 60, "47 hours ago"],
  [48 * 60, "2 days ago"],
])("%i minutes old is %p", (minutes, words) => expect(ago(new Date(1_000_000_000_000 - minutes * 60_000).toISOString(), 1_000_000_000_000)).toBe(words));
