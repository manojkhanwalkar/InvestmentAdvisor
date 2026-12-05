## What and why

<!-- One or two sentences. Cite the requirement IDs (for example ORC-8, REV-4) this PR implements. -->

## Checklist

- [ ] Tests added or updated (`./mvnw verify`); every behaviour change has a test that fails without it, tagged `@Tag("REQ-<ID>")`
- [ ] `docs/traceability.md` rows updated for every requirement ID touched (WR-1, WR-8); `python3 scripts/trace_check.py` passes
- [ ] Coverage stays at or above 95% (`python3 scripts/coverage_gate.py`)
- [ ] Synthetic data only in tests, fixtures and docs (WR-7); no prompt, reply or personal answer text in logs (PRV-2)
- [ ] No live Ollama, internet or Docker needed by the `test` tier (C-3)
- [ ] New assumptions recorded as `A-n` in `docs/assumptions.md` (WR-4)
