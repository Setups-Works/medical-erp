/** A small piece of the public API description, in the shape of GET /api/v1/developer/openapi (INT-16). */
const problem = { content: { "application/problem+json": { schema: { $ref: "#/components/schemas/Problem" } } } };
export const PUBLIC_API = {
  openapi: "3.1.0",
  info: { title: "Marunthagam API", version: "v1" },
  paths: {
    "/api/v1/oauth/token": { post: { summary: "Get a token", security: [] } },
    "/api/v1/items": {
      get: {
        summary: "List medicines, one page at a time",
        security: [{ oauth2: ["items.read"] }],
        parameters: [{ name: "page", in: "query", schema: { type: "integer", minimum: 0 } }, { name: "size", in: "query", schema: { type: "integer", maximum: 200 } }],
        responses: { 200: { description: "OK", content: { "application/json": { schema: { $ref: "#/components/schemas/ItemPage" } } } } },
      },
      post: {
        summary: "Add a medicine",
        security: [{ oauth2: ["items.write"] }],
        parameters: [{ name: "Idempotency-Key", in: "header", description: "Send a new UUID for each write.", schema: { type: "string", maxLength: 100 } }],
        requestBody: { content: { "application/json": { schema: { $ref: "#/components/schemas/ItemCreateRequest" } } } },
        responses: { 201: { description: "Added", content: { "application/json": { schema: { $ref: "#/components/schemas/Created" } } } }, 409: { description: "CATALOG_ITEM_DUPLICATE", ...problem } },
      },
    },
  },
  components: {
    schemas: {
      Created: { type: "object", properties: { id: { type: "string", format: "uuid" } } },
      ItemCreateRequest: { type: "object", required: ["name"], properties: { name: { type: "string", maxLength: 200 }, packLabel: { type: "string" } } },
      ItemPage: { type: "object", properties: { items: { type: "array", items: { $ref: "#/components/schemas/Item" } }, totalItems: { type: "integer" } } },
      Item: { type: "object", properties: { id: { type: "string", format: "uuid" }, name: { type: "string" } } },
      Problem: { type: "object", properties: { code: { type: "string" } } },
    },
  },
};
