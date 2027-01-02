import { type ApiError, type Body, isApiError, type PosBillRequest, type FieldVisitRequest } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import { api } from "@/api/client";

/** What the server calls a change by somebody else since the version we hold. */
const isStale = (e: ApiError) => e.status === 409;
const same = (a: string | undefined, b: string | undefined) => (a && b ? d(a).eq(d(b)) : !a && !b);

/** `id` was made on the phone and is the Idempotency-Key of every attempt. */
type Kind<B, A> = {
  /** In a list of what waits: "Order", "Delivery". */
  name: string;
  send: (body: B, id: string) => Promise<A>;
  /**
   * The server refused. Was it because an earlier attempt had arrived and only its answer was lost? Then this gives the answer, and
   * otherwise null. Only for endpoints that do not recognise the Idempotency-Key themselves.
   */
  arrived?: (body: B, id: string, error: ApiError) => Promise<A | null>;
};
const kind = <B, A>(k: Kind<B, A>) => k;

type Lines<T> = T extends (infer L)[] ? L : never;
type CountLine = Lines<NonNullable<Body<"/api/v1/stock-counts/{id}/entries", "put">["entries"]>>;
export type CountBody = { countId: string; version: number; /** `seen`: what the line said when it was counted. */ entries: (CountLine & { seen?: string })[] };
export type DeliveryBody = { challanId: string; version: number; receivedBy: string };
/** A bill that says who the patient is or what was prescribed is not kept on the phone: it is saved with a connection, from the screen. */
export type KeptBill = Omit<PosBillRequest, "prescriptionId" | "doctorId" | "walkIn" | "customerName">;

const putCount = (b: CountBody, version: number, id: string) =>
  api.put("/api/v1/stock-counts/{id}/entries", {
    params: { id: b.countId },
    ifMatch: version,
    idempotencyKey: id,
    body: { entries: b.entries.map(({ lineId, countedQty }) => ({ lineId, countedQty })) },
  });
const postDelivery = (b: DeliveryBody, version: number, id: string) =>
  api.post("/api/v1/delivery-challans/{id}/deliver", { params: { id: b.challanId }, ifMatch: version, idempotencyKey: id, body: { receivedBy: b.receivedBy } });

/** Everything the app may take without a connection, and nothing else (docs/mobile/SCREENS.md, "Without a connection"). */
export const KINDS = {
  /** A salesman's visit, with or without an order. The server knows it by its own id. */
  visit: kind({
    name: "Visit",
    send: (body: Omit<FieldVisitRequest, "id">, id) => api.post("/api/v1/field-sales/visits", { body: { ...body, id }, idempotencyKey: id }),
  }),

  bill: kind({
    name: "Bill",
    send: (body: KeptBill, id) => api.post("/api/v1/pos/bills", { body, idempotencyKey: id }),
  }),

  /** Counted quantities. Another shelf counted meanwhile is no conflict; the same line with another number is, and a person decides. */
  count: kind({
    name: "Stock count",
    send: (body: CountBody, id) => putCount(body, body.version, id),
    arrived: async (body, id, error) => {
      if (!isStale(error)) return null;
      const now = await api.get("/api/v1/stock-counts/{id}", { params: { id: body.countId } });
      const line = new Map(now.lines?.map((l) => [l.id, l.countedQty]));
      if (body.entries.every((e) => same(line.get(e.lineId), e.countedQty))) return now;
      const untouched = body.entries.every((e) => same(line.get(e.lineId), e.countedQty) || same(line.get(e.lineId), e.seen));
      return untouched && now.version !== undefined && now.version !== body.version ? putCount(body, now.version, id) : null;
    },
  }),

  /** Who received a delivery. */
  delivery: kind({
    name: "Delivery",
    send: (body: DeliveryBody, id) => postDelivery(body, body.version, id),
    arrived: async (body, id, error) => {
      if (!isStale(error)) return null;
      const now = await api.get("/api/v1/delivery-challans/{id}", { params: { id: body.challanId } });
      if (now.status === "DELIVERED") return now.receivedBy === body.receivedBy.trim() ? now : null;
      // Billed or changed in the office meanwhile, and still on its way.
      return now.status === "DISPATCHED" && now.version !== undefined && now.version !== body.version ? postDelivery(body, now.version, id) : null;
    },
  }),
};

export type KindName = keyof typeof KINDS;
export type BodyOf<K extends KindName> = Parameters<(typeof KINDS)[K]["send"]>[0];
export type AnswerOf<K extends KindName> = Awaited<ReturnType<(typeof KINDS)[K]["send"]>>;

const PATIENT = ["prescriptionId", "doctorId", "walkIn", "customerName"];

/** False for a bill with patient or prescription details: save it with `api.post` and the same id, with a connection. */
export const mayKeep = (name: KindName, body: object) => name !== "bill" || !PATIENT.some((k) => (body as Record<string, unknown>)[k]);

export const sendEntry = (name: KindName, body: unknown, id: string) => (KINDS[name] as Kind<unknown, unknown>).send(body, id);

/** The answer of an attempt that had arrived after all. Throws only when the server could not be asked. */
export async function arrivedBefore(name: KindName, body: unknown, id: string, error: unknown) {
  const check = (KINDS[name] as Kind<unknown, unknown>).arrived;
  return check && isApiError(error) ? check(body, id, error) : null;
}
