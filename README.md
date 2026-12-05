# InvestmentAdvisor

> **Demo — hypothetical illustrations, not investment advice.**
>
> This is a demonstration system (REG-1). Do not deploy it to a publicly reachable host.

InvestmentAdvisor is a set of small, single-purpose agents that answer investment questions from anonymous users. It
asks clarifying questions, researches options, ranks them and reviews them for safety. Advisory questions get a
hypothetical, illustrative plan; educational questions get a direct, general answer.

| Agent | A2A skill(s) | Job |
|---|---|---|
| Chat Orchestrator | — | Guard-and-classify, conversation state machine, clarification, stage sequencing, SSE streaming |
| Research Agent | `research.find`, `research.explain` | Gathers findings with its tools; drafts educational answers |
| Recommender Agent | `recommend.rank` | Ranks options against the user's profile into a draft plan |
| Review Agent | `review.check` | Validates the draft, applies output guardrails, adds disclaimers |

Stack: Java 25, Spring Boot 4.1, LangChain4j 1.23 on Ollama (Gemma by default), A2A protocol 1.0 (a2a-java-sdk
1.5.1.Final), DynamoDB. The full build specification is [`docs/spec/InvestmentAdvisor-spec-final.md`](docs/spec/InvestmentAdvisor-spec-final.md).

## Status

Phase 1 (scaffold and feasibility spike). The STK-5 spike has landed: an A2A Agent Card and structured-data round trip between
the orchestrator side and two stub agents on separate loopback ports with service tokens, a stub LangChain4j `ChatModel`
returning JSON, a DynamoDB TTL item on DynamoDB Local (integration tier), and Mockito's inline mock maker on Java 25.
The components are built in Phase 2; see the spec's §3 Execution Plan.

## Build and test

Requires a JDK 25 or newer (the build targets Java 25) and, for the `integrationTest` tier only, Docker.

```bash
./mvnw verify                    # test tier: unit + e2e tests, offline (no Ollama, no internet, no Docker)
./mvnw verify -PintegrationTest  # adds the DynamoDB Local tests (Testcontainers, needs Docker)
./mvnw verify -PuiTest           # headless Chromium browser tests
python3 scripts/trace_check.py   # every requirement ID has a traceability row (docs/traceability.md)
docker compose up -d             # DynamoDB Local on 127.0.0.1:8000
```

The `liveSmoke` profile runs scenarios against a real Ollama server (`OLLAMA_BASE_URL`). It is excluded from CI.

## Documentation

- [`docs/traceability.md`](docs/traceability.md): requirement → implementation → verification
- [`docs/assumptions.md`](docs/assumptions.md): decisions the spec leaves open
- [`SECURITY.md`](SECURITY.md): reporting vulnerabilities and data-handling rules

## Licence

[MIT](LICENSE)
