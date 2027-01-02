import { act, fireEvent, screen, waitFor } from "@testing-library/react-native";
import { renderRouter } from "expo-router/testing-library";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { dropCopiesOfOthers } from "@/offline/copies";
import { approvalsInbox } from "../../../tests/support/approvals";
import { answer, json, keychain } from "../../../tests/support/phone";
import { standardRoles } from "../../../tests/support/roles";

jest.mock("expo-secure-store", () => jest.requireActual("../../../tests/support/phone").secureStoreMock());
jest.mock("expo-local-authentication", () => ({ hasHardwareAsync: jest.fn(async () => false), isEnrolledAsync: jest.fn(async () => false), authenticateAsync: jest.fn() }));
jest.mock("@/theme/fonts", () => ({ ...jest.requireActual("@/theme/fonts"), fontFiles: {} }));

const server = jest.fn<Promise<Response>, [string, RequestInit]>();
let inbox = approvalsInbox();
let refuse: RegExp | null = null;

function serve(permissions: readonly string[] = standardRoles.owner) {
  server.mockImplementation(async (url, init) => {
    const { pathname, searchParams } = new URL(url, "http://localhost");
    const path = pathname.replace(/^.*\/api\/v1/, "");
    if (refuse?.test(`${init.method} ${path}`)) return json(403, { code: "COMMON_PERMISSION_DENIED", detail: "You don't have permission to do this." });
    if (path === "/auth/me") return json(200, { permissions });
    if (path === "/me/edition") return json(200, { code: "RETAIL" });
    if (path === "/auth/app/refresh") return json(200, answer(2));
    const headers = new Headers(init.headers);
    const given = inbox.answer(init.method ?? "GET", path, searchParams, init.body ? JSON.parse(String(init.body)) : {}, headers.get("if-match") ?? undefined);
    return given ? json(...given) : json(200, { items: [] });
  });
}
const sent = (method: string, end: string) => server.mock.calls.filter(([url, init]) => init.method === method && url.split("?")[0]!.endsWith(end));
const openAt = (initialUrl: string) => renderRouter("./app", { initialUrl });
const press = async (name: string | RegExp) => fireEvent.press(await screen.findByRole("button", { name }));
const inHeader = (text: string) => waitFor(() => expect(screen.getByText(text)).toBeTruthy());

beforeEach(async () => {
  queryClient.setDefaultOptions({ queries: { retry: false, gcTime: Infinity, staleTime: 30_000 }, mutations: { gcTime: Infinity } });
  keychain.clear();
  await session.end();
  await dropCopiesOfOthers();
  inbox = approvalsInbox();
  refuse = null;
  server.mockReset();
  serve();
  globalThis.fetch = server as unknown as typeof fetch;
  await session.start(answer(1), "owner@shop.example");
});
afterEach(async () => {
  await act(async () => session.end());
});

test("the newest request is open, the others follow, and what was decided today is below", async () => {
  await openAt("/approvals");
  await inHeader("3 pending");
  expect(await screen.findByText("Sample Pharma Distributors · 2 items")).toBeTruthy();
  expect(screen.getByText("₹1,84,500.00")).toBeTruthy();
  expect(screen.getByText("Asked by Test Buyer, Sample branch, 9:12 am")).toBeTruthy();
  expect(screen.getByText("12%")).toBeTruthy();
  expect(screen.getByText("₹75,000.00")).toBeTruthy();
  expect(screen.getByText("Decided today")).toBeTruthy();
  expect(screen.getByText("Stock adjustment ADJ/26-27/000007: Damaged, 1 batch, 6 units")).toBeTruthy();
  // Approved on another day, so under Approved only.
  expect(screen.queryByText(/SR\/26-27\/0091/)).toBeNull();
  await fireEvent.press(screen.getByRole("radio", { name: "Approved" }));
  expect(await screen.findByText("Sales return SR/26-27/0091 against invoice INV/26-27/001190")).toBeTruthy();
  expect(screen.queryByText("Decided today")).toBeNull();
});

test("one tap approves, with the version that was read, and the next request takes its place", async () => {
  await openAt("/approvals");
  await press("Approve");
  await inHeader("2 pending");
  expect(await screen.findByText("Approved.")).toBeTruthy();
  const [[, init]] = sent("POST", "/approvals/a1/approve") as [[string, RequestInit]];
  const headers = new Headers(init.headers);
  expect(headers.get("if-match")).toBe('"0"');
  expect(headers.get("idempotency-key")).toBe("approve-a1-0");
  expect(await screen.findByText(/^Asked by Test Counter/)).toBeTruthy();
});

test("a rejection needs a reason, and sends it", async () => {
  await openAt("/approvals");
  await press("Reject");
  expect(screen.getByText("The document stays as it is. Give the reason.")).toBeTruthy();
  const answers = screen.getAllByRole("button", { name: "Reject" });
  await fireEvent.press(answers[answers.length - 1]!);
  expect(await screen.findByText("Give a reason of 3 to 200 characters.")).toBeTruthy();
  expect(sent("POST", "/reject")).toHaveLength(0);
  await fireEvent.changeText(screen.getByLabelText("Reason, required"), "  Too much for one order ");
  await fireEvent.press(answers[answers.length - 1]!);
  await inHeader("2 pending");
  expect(inbox.rows[0]).toMatchObject({ status: "REJECTED", decisionNote: "Too much for one order" });
  expect(screen.queryByText("Reject this request?")).toBeNull();
});

test("somebody else was first: it says so and shows what is true now", async () => {
  await openAt("/approvals");
  await screen.findByRole("button", { name: "Approve" });
  Object.assign(inbox.rows[0]!, { status: "REJECTED", version: 1 });
  await press("Approve");
  expect(await screen.findByText("This request is already rejected.")).toBeTruthy();
  await inHeader("2 pending");
});

test("your own request waits for somebody else, and you can withdraw it", async () => {
  await openAt("/approvals/a3");
  expect(await screen.findByText("Someone else has to decide this request.")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Approve" })).toBeNull();
  expect(await screen.findByText("₹1,98,400.00")).toBeTruthy(); // What the customer owes.
  await press("Withdraw");
  const answers = screen.getAllByRole("button", { name: "Withdraw" });
  await fireEvent.press(answers[answers.length - 1]!);
  await waitFor(() => expect(inbox.rows[2]!.status).toBe("CANCELLED"));
  expect(await screen.findByText("Withdrawn")).toBeTruthy();
});

test("a request opens with its document; a decided one with its answer and nothing to press", async () => {
  await openAt("/approvals/a1");
  expect(await screen.findByText("Sample syrup 100 ml")).toBeTruthy();
  expect(screen.getByText("500 × ₹120.00")).toBeTruthy();
  await act(async () => screen.unmount());
  await openAt("/approvals/a6");
  expect(await screen.findByText("Use the account we have")).toBeTruthy();
  expect(screen.getByText("Rejected")).toBeTruthy();
  for (const name of ["Approve", "Reject", "Withdraw"]) expect(screen.queryByRole("button", { name })).toBeNull();
});

test("without the permission for the document it is not asked for", async () => {
  serve(["approval.request.view", "approval.request.decide"]);
  await openAt("/approvals/a1");
  expect(await screen.findByText("You don't have permission to open the document itself.")).toBeTruthy();
  expect(sent("GET", "/purchase-orders/po1")).toHaveLength(0);
  expect(screen.getByRole("button", { name: "Approve" })).toBeTruthy();
});

test("a discount's bill is not saved yet", async () => {
  await openAt("/approvals/a2");
  expect(await screen.findByText("The bill is still open at the counter. It is saved once it is finished.")).toBeTruthy();
});

test("more than a page is asked for when wanted", async () => {
  inbox = approvalsInbox(2);
  await openAt("/approvals");
  await inHeader("3 pending");
  expect(screen.queryByText("₹75,000.00")).toBeNull();
  await press("Show more");
  expect(await screen.findByText("₹75,000.00")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Show more" })).toBeNull();
});

test("nothing waits", async () => {
  inbox.rows.splice(0);
  await openAt("/approvals");
  expect(await screen.findByText("Nothing is waiting for approval.")).toBeTruthy();
  await fireEvent.press(screen.getByRole("radio", { name: "Rejected" }));
  expect(await screen.findByText("No request matches.")).toBeTruthy();
});

test("without a connection it says so, and tries again", async () => {
  await openAt("/approvals");
  await inHeader("3 pending");
  await act(async () => screen.unmount());
  queryClient.removeQueries({ queryKey: ["approvals"] });
  const online = server.getMockImplementation()!;
  server.mockImplementation(async (url, init) => {
    if (url.includes("/approvals")) throw new TypeError("Network request failed");
    return online(url, init);
  });
  await openAt("/approvals");
  await screen.findByRole("button", { name: "Try again" });
  expect(screen.queryByText("Nothing is waiting for approval.")).toBeNull();
  server.mockImplementation(online);
  await press("Try again");
  await inHeader("3 pending");
});

test("the permission was taken away meanwhile", async () => {
  refuse = /GET \/approvals$/;
  await openAt("/approvals");
  expect(await screen.findByText("You don't have permission to do this.")).toBeTruthy();
});

test("who may not look at approvals does not get there", async () => {
  serve(["sales.bill.create"]);
  await openAt("/approvals");
  expect(await screen.findByText(/You don't have permission to open this/)).toBeTruthy();
  expect(sent("GET", "/approvals")).toHaveLength(0);
});
