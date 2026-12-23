/** Reads the public OpenAPI document (GET /api/v1/developer/openapi) into what the portal shows. */
export type Schema = { $ref?: string; type?: string | string[]; format?: string; description?: string; enum?: unknown[]; properties?: Record<string, Schema>; items?: Schema; required?: string[]; allOf?: Schema[]; minLength?: number; maxLength?: number; minimum?: number; maximum?: number };
type Content = Record<string, { schema?: Schema }>;
type Parameter = { name: string; in: string; required?: boolean; description?: string; schema?: Schema };
type Operation = { summary?: string; security?: { oauth2?: string[] }[]; parameters?: Parameter[]; requestBody?: { content?: Content }; responses?: Record<string, { description?: string; content?: Content }> };
export type PublicApi = { paths?: Record<string, Record<string, Operation>>; components?: { schemas?: Record<string, Schema> } };

export type FieldRow = { name: string; type: string; required: boolean; note: string; depth: number };
export type Call = { id: string; method: string; path: string; summary: string; scopes: string[]; parameters: FieldRow[]; body: FieldRow[]; answer: FieldRow[]; errors: { status: string; codes: string }[] };

const MAX_DEPTH = 3;
const refName = (s?: Schema) => s?.$ref?.split("/").pop();

function resolve(doc: PublicApi, schema?: Schema): Schema {
  const name = refName(schema);
  const found = name ? doc.components?.schemas?.[name] : schema;
  if (!found) return {};
  return found.allOf ? found.allOf.reduce<Schema>((all, s) => { const r = resolve(doc, s); return { ...all, ...r, properties: { ...all.properties, ...r.properties } }; }, {}) : found;
}

function typeText(schema: Schema): string {
  const type = [schema.type ?? "object"].flat().filter((t) => t !== "null").join(" or ");
  if (schema.format === "uuid" || schema.format === "date" || schema.format === "date-time") return schema.format;
  return type;
}

function noteText(schema: Schema): string {
  const limits = [
    schema.maxLength != null && `Up to ${schema.maxLength} characters.`,
    schema.minimum != null && `At least ${schema.minimum}.`,
    schema.maximum != null && `At most ${schema.maximum}.`,
    schema.enum?.length && `One of ${schema.enum.join(", ")}.`,
  ];
  return [schema.description, ...limits].filter(Boolean).join(" ");
}

/** The fields of an object, with the fields of nested objects under them. */
export function fieldsOf(doc: PublicApi, schema?: Schema, depth = 0, seen: string[] = []): FieldRow[] {
  const name = refName(schema);
  if (!schema || depth > MAX_DEPTH || (name && seen.includes(name))) return [];
  const path = name ? [...seen, name] : seen;
  const s = resolve(doc, schema);
  if (s.items) return fieldsOf(doc, s.items, depth, path);
  return Object.entries(s.properties ?? {}).flatMap(([key, value]) => {
    const v = resolve(doc, value);
    const inner = v.items ?? (v.properties ? value : undefined);
    const type = v.items ? `list of ${typeText(resolve(doc, v.items))}` : typeText(v);
    return [{ name: key, type, required: s.required?.includes(key) ?? false, note: noteText({ ...v, description: value.description ?? v.description }), depth }, ...fieldsOf(doc, inner, depth + 1, path)];
  });
}

const schemaIn = (content?: Content) => Object.values(content ?? {})[0]?.schema;

export function callsOf(doc: PublicApi): Call[] {
  return Object.entries(doc.paths ?? {}).flatMap(([path, methods]) =>
    Object.entries(methods)
      .filter(([, op]) => op.security?.some((s) => s.oauth2))
      .map(([method, op]) => {
        const responses = Object.entries(op.responses ?? {});
        return {
          id: `${method} ${path}`,
          method: method.toUpperCase(),
          path,
          summary: op.summary ?? "",
          scopes: (op.security ?? []).flatMap((s) => s.oauth2 ?? []),
          parameters: (op.parameters ?? []).map((p) => ({ name: p.name, type: typeText(resolve(doc, p.schema)), required: p.required ?? false, note: [p.in === "header" ? "Header." : "", noteText({ ...resolve(doc, p.schema), description: p.description })].filter(Boolean).join(" "), depth: 0 })),
          body: fieldsOf(doc, schemaIn(op.requestBody?.content)),
          answer: fieldsOf(doc, schemaIn(responses.find(([code]) => code.startsWith("2"))?.[1].content)),
          errors: responses.filter(([code]) => !code.startsWith("2")).map(([status, r]) => ({ status, codes: r.description ?? "" })),
        };
      }),
  );
}

/** Calls whose name, path or scope has every word typed. */
export function searchCalls(calls: Call[], text: string): Call[] {
  const words = text.toLowerCase().split(/\s+/).filter(Boolean);
  return calls.filter((c) => words.every((w) => `${c.method} ${c.path} ${c.summary} ${c.scopes.join(" ")}`.toLowerCase().includes(w)));
}

export const callExample = (origin: string, call: Call) =>
  [
    `curl${call.method === "GET" ? "" : ` -X ${call.method}`} "${origin}${call.path}"`,
    `-H "Authorization: Bearer ACCESS_TOKEN"`,
    ...(call.method === "GET" ? [] : [`-H "Idempotency-Key: $(uuidgen)"`]),
    ...(call.parameters.some((p) => p.name.toLowerCase() === "if-match") ? [`-H 'If-Match: "0"'`] : []),
    ...(call.body.length ? [`-H "Content-Type: application/json"`, `-d @body.json`] : []),
  ].join(" \\\n  ");
