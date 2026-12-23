# Module `assistant` (AIA-01..11, `/assistant`, `/admin/assistant`)
Read-only questions over the business's own figures. Design: `docs/architecture/AI_ASSISTANT.md`.

Rules that must not be broken
- Tools are read-only, allowlisted (`AssistantTool` beans), take no tenant or branch argument, and check the permission of the screen that shows the same data. A new tool = a new bean with bounds-checked arguments and tests.
- Nothing leaves MENO, and nothing is stored, without `Redactor`. Patient and doctor names are always removed; other party names unless the owner allowed them.
- `OutputGuard`: a number in the answer must come from a tool result or the question.
- Never log question or answer text. `ai_question_log` has none.
- Tests use a scripted `LlmClient`; CI never calls a real provider.

Pieces: `AssistantService` (quota lock, replay by Idempotency-Key, refusal of change requests, at most `max-tool-rounds`), `AssistantSettingsService` (notice, switch, quota, usage), `SalesTools`, `StockTools`, `AssistantRetentionJob`. The provider is `integrations::api` `LlmClient` (`GroqLlmAdapter`, `meno.ai.*`). Metrics `meno.assistant.{questions,latency,tokens}`; alerts and dashboard in `infrastructure/monitoring`.

Not built: AIA-12 (store documents), Hindi/regional prompts, a real-provider smoke job.
