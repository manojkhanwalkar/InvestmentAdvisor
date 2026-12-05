# AGENTS.md

Guidance for AI coding agents (Claude Code, Codex, Copilot, Cursor, etc.) working in this repository.

## Project

InvestmentAdvisor is a demo multi-agent investment advisor built to the spec in
[`docs/spec/InvestmentAdvisor-spec-final.md`](docs/spec/InvestmentAdvisor-spec-final.md). Every requirement has an
ID (for example `ORC-8`). Cite IDs in commits, tests and docs, and keep [`docs/traceability.md`](docs/traceability.md)
current (WR-1).

## Hard rules (from the spec)

- **C-1:** never install or run Ollama, or call a live model, on the development machine. The `liveSmoke` profile is
  run only by the owner.
- **C-3:** the default `test` tier needs no Ollama, no internet and no Docker. Use the scripted stub `ChatModel`
  (TST-2), stub tool adapters and in-memory repository fakes. Loopback HTTP is allowed.
- **WR-7:** synthetic profiles only, in tests, fixtures, docs and examples.
- **REG-1:** demo only; never add deployment to a publicly reachable host.
- **RES-5 / WR-3:** enabling a real data adapter needs the owner's sign-off.
- **WR-4:** when the spec does not settle something, take the conservative, privacy-preserving option and record it
  as `A-n` in [`docs/assumptions.md`](docs/assumptions.md).

## Commands

```bash
./mvnw verify                    # test tier (offline)
./mvnw verify -PintegrationTest  # + DynamoDB Local via Testcontainers (Docker)
./mvnw verify -PuiTest           # browser tests (Chromium)
python3 scripts/trace_check.py   # traceability check (WR-1)
python3 -m unittest discover -s scripts/tests
python3 scripts/coverage_gate.py # project line coverage gate (95%), after verify
```

## Layout

```
a2a-core/          project A2A interfaces + the only code that touches the A2A SDK (STK-4)
contracts/         JSON Schemas (from docs/contracts/) and generated Java types (ARC-3)
config/            typed configuration, the C-2 LLM endpoint switch, versioned resources
llm-client/        LangChain4j model factory, prompt templates, LLM gateway (timeouts, concurrency cap)
guardrails/        guard-and-classify (GRD-0), denylists, output checks, PII scrubber (ARC-2)
test-support/      scripted stub LLM (TST-2), stub agents, fixtures
research-agent/    research.find / research.explain and the tool adapters (RES-*)
recommender-agent/ recommend.rank (REC-*)
review-agent/      review.check (REV-*)
orchestrator/      REST/SSE API, conversation state machine, DynamoDB repositories, web UI
e2e-tests/         end-to-end, UI and liveSmoke tests
docs/              spec, contracts, traceability, assumptions and design docs
scripts/           traceability and doc self-check scripts
```

## Conventions

- Tests carry `@Tag("REQ-<ID>")` for each requirement they verify, and the traceability row names them.
- Library versions live once as properties in the parent `pom.xml`; modules managed by a BOM take no `<version>`.
- Every outbound call has a timeout. Retries happen in one layer only: the orchestrator's stage retries (CON-7).
- Never log prompt text, reply text or personal answers; log `sessionId`, stage, duration and error code (PRV-2).
- Prompts, questions, refusal and error texts, disclaimers, denylists and allocation limits are versioned resource
  files with a `version` field (ARC-1, PRM-2).
- Format numbers that leave the program with `Locale.ROOT`; percentage arithmetic uses `BigDecimal` (REV-4).

## Before finishing a change

1. `./mvnw verify` and `python3 scripts/trace_check.py` pass.
2. Traceability rows are updated for every requirement touched (WR-8).
3. Never commit secrets, `.env`, `target/` or IDE workspace files.
