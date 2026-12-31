# Module `assistant` (AIA-01..11, `/assistant`, `/admin/assistant`)
Read-only questions over the business's own figures. Design: `docs/architecture/AI_ASSISTANT.md`.

Rules that must not be broken
- Tools are read-only, allowlisted (`AssistantTool` beans), take no tenant or branch argument, and check the permission of the screen that shows the same data. A new tool = a new bean with bounds-checked arguments and tests.
- Nothing leaves Marunthagam, and nothing is stored, without `Redactor`. Patient and doctor names are always removed; other party names unless the owner allowed them.
- `OutputGuard`: a number in the answer must come from a tool result or the question.
- Never log question or answer text. `ai_question_log` has none.
- Tests use a scripted `LlmClient`; CI never calls a real provider.

Pieces: `AssistantService` (quota lock, replay by Idempotency-Key, refusal of change requests, at most `max-tool-rounds`), `AssistantSettingsService` (notice, switch, quota, usage), `SalesTools`, `StockTools`, `AssistantRetentionJob`. The provider is `integrations::api` `LlmClient` (`GroqLlmAdapter`, `meno.ai.*`). Metrics `meno.assistant.{questions,latency,tokens}`; alerts and dashboard in `infrastructure/monitoring`.

Not built: Hindi/regional prompts, a real-provider smoke job.

## Documents (AIA-12)
`DocumentService` (add / rename / remove / search), `DocumentText` (PDF or UTF-8 text, pieces that keep their page), `DocumentTools` (`search_store_documents`). Text is redacted before it is stored or embedded; snippets are untrusted data. Provider calls happen outside transactions (`AssistantTool.transactional()` is false for this tool). Limits: `meno.assistant.documents.*`; embeddings: `integrations::api` `EmbeddingClient` (`meno.ai.embedding.*`).

## Medicines from a supplier bill (MKT-09, V202612320200, `/masters/items/ai-onboard`)
`ItemProposalService` (`GET|POST /assistant/item-proposals`, `PUT /assistant/item-proposals/setting`), permission `assistant.items.propose` (OWNER, INVENTORY_MANAGER); the switch also needs `assistant.settings.manage`.
- Off until the owner switches it on (`ai_setting.items_enabled`, with who and when): the 2026-12 notice does not mention bill lines. Switching the assistant off stops it too.
- It proposes and saves nothing. The person adds each medicine through `POST /items`. A batch, expiry, quantity, price, GST, schedule or prescription is never read from the model; HSN and pack size only when they are printed on the line. `guessed` names the values that are not on the line.
- The model's reply is untrusted: other tools, unknown lines, over-long values and names unrelated to the line are dropped.
- Same quota and per-minute limit as the chat (`ai_question_log.kind = 'ITEMS'`, no conversation). `meno.assistant.items.{lines-per-question,max-cells,max-cell-chars}`; keep the lines few, the answer is capped by `meno.ai.max-tokens`.
- Errors: `ASSISTANT_ITEMS_OFF`, `ASSISTANT_ITEMS_INVALID`, `ASSISTANT_QUOTA_EXCEEDED`, `ASSISTANT_PROVIDER_UNAVAILABLE`.
