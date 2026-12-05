# InvestmentAdvisor: Build Specification

| | |
|---|---|
| **Spec revision** | final (r9) (2026-12-01) |
| **Supersedes** | `InvestmentAdvisor-spec-r8.md` (r8). Earlier revisions: `InvestmentAdvisor-spec-r7.md` (r7), `InvestmentAdvisor-spec-r6.md` (r6), `InvestmentAdvisor-spec-r5.md` (r5), `InvestmentAdvisor-spec-r4.md` (r4), `InvestmentAdvisor-spec-r3.md` (r3), `InvestmentAdvisor-spec-r2.md` (r2) and `InvestmentAdvisor-spec.md` (r1). |
| **Change log** | Appendix H: r8 → final (review round #7). Appendix G: r7 → r8 (owner decisions). Appendix F: r6 → r7. Appendix E: r5 → r6. Appendix D: r4 → r5. Appendix C: r3 → r4. Appendix B: r2 → r3. Appendix A: r1 → r2. |
| **Review rounds completed** | 7 |
| **Status** | Final — ready for Phase 0 |

> **Naming:** A *spec revision* (r1, r2, …, r8, final (r9)) is a version of this document. A *product version* (v1, 2.0) is a version of the system. §14 describes product 2.0. It is not a spec revision.

> **For Claude Code:** This is the full specification for a multi-agent investment-advisor demo. Work through §3 **Execution Plan** phase by phase, following the working rules in §3.2. Every requirement has an ID (for example `ORC-3`). Cite these IDs in your plan, commits, tests and docs, and keep `docs/traceability.md` current (WR-1). Stop at every ⏸ and wait for my input.

---

## 1. Mission, Scope and Non-Goals

### 1.1 Mission

Build **InvestmentAdvisor**: a system of small, single-purpose agents that serves **anonymous (not logged-in) users**.

A user asks an investment question. The system asks clarifying questions, researches options, ranks them and reviews them for safety.

- **Advisory questions** get a **hypothetical, illustrative investment plan**. The plan allocates money by asset class or fund category, and may include individual stocks, each as its own allocation (REG-3). Each allocation has example instruments (where any), a percentage, an amount (when the user gave one) and a reason. Plans never give share counts.
- **Educational questions** get a direct answer.

**Design principle:** Build several small, single-purpose agents, not one monolith. The system should be able to grow into a full wealth-management platform (§14). Every design choice should make it easy to add agents, tools and interfaces later.

### 1.2 Regulatory scope (REG)

In the US, telling members of the public which securities to buy, and how much of each, based on their personal finances, is likely to count as regulated investment advice. The relevant sources are the Investment Advisers Act of 1940 and the SEC's robo-adviser guidance (IM 2017-02). Disclaimers alone don't change that.

So v1 is a **demonstration system**. A real public launch would need a compliance review, which is out of scope.

> **Note on individual stocks:** Allowing individual stock picks (REG-3, §3.3 Q9) increases this regulatory exposure: naming specific stocks, and how much of each to hold, based on a user's finances is closer to personalized advice than an allocation by fund category. It is acceptable only because v1 is demo-only (REG-1). A public launch would need a compliance review of this decision in particular.

- **REG-1: Demo only.**
  - Do not deploy v1 to a publicly reachable host.
  - The README and the UI show a persistent banner: *"Demo — hypothetical illustrations, not investment advice."*
- **REG-2: Labeled output.**
  - Every plan has `kind: "HYPOTHETICAL_ILLUSTRATION"` and a `disclaimerVersion` (CON-2). Neither can be removed.
  - No `answer.final` that carries a `plan` can be emitted without both of these fields.
  - Every `answer.final`, whether it carries a plan or an `EducationalAnswer`, has a `disclaimerVersion` and a non-empty `disclaimers[]`.
  - Tests check all three rules.
- **REG-3: Allocate by category; individual stocks allowed within limits.** *(Owner decision: §3.3 Q9 and Q12.)*
  - Plans allocate by **asset class or fund category**, for example "US total-market index fund — 40%". Fund tickers appear as `exampleInstruments` within a category.
  - Plans **may include individual stocks**. Each individual stock is **its own allocation** (a *single-stock allocation*), for example "Company X shares — 5%". It cites the stock's single-issuer findings, and its `exampleInstruments` lists exactly that stock. The stock's name and the allocation's `category` are set in code from the stock's finding, never taken from the LLM (REV-6). A category allocation never lists an individual stock as an example instrument, because the plan wouldn't say how much of it to hold. REV-4 enforces this structure (`SINGLE_ISSUER`).
  - Other single-issuer instruments (for example an individual corporate bond) stay out of plans in v1. US Treasuries and FDIC-insured CDs are not single-issuer (GRD-8).
  - How much of a plan may go to stocks is limited by the REV-4 **allocation limits**: the equity band for the profile's `riskTolerance` (individual stocks count toward it), at most 10% of the plan per individual stock, and a cap on total individual-stock exposure by `riskTolerance`. These are illustrative configuration in a versioned resource, not investment guidance.
  - Positions are expressed as **percentages and dollar amounts, never share counts**. Share counts depend on live prices, which an illustrative plan doesn't track.
  - A request for individual stocks (for example starter prompt 5, "What stocks should I buy now?") is an ordinary `ADVISORY` query (GRD-0). It goes through the eligibility gate (REG-4), clarification (ORC-2) and review like any other advisory query.
  - **No market timing.** No output claims that now is a good or bad time to buy or sell, or predicts short-term price moves. A "buy now" question gets a plan, not a timing call (PRM-1, REV-1).
- **REG-4: Eligibility gate.**
  - Before the first advisory flow in a session, the user confirms they are 18 or older and a US resident (ORC-8).
  - The session is educational-only for the rest of its life if any of these happens:
    - the user declines, skips, gives an answer that can't be read, or asks a new question instead of answering (ORC-8);
    - slot extraction from **any** source (query text, an eligibility or clarification answer, or a replan) sets `ageBand=UNDER_18`.
  - An eligibility answer that states something contradicting either condition (for example "Yes, I'm 17") does not confirm eligibility (GRD-0).
- **REG-5: No transactions or identity data.** The system never executes trades or links accounts. It never asks for names, contact details, SSNs, account numbers or employer.
- **REG-6: Show what the plan rests on.** Every plan shows an as-of date for all market data and lists every assumption it made because information was missing.

### 1.3 Non-goals for v1

v1 does not include:

- authentication or user accounts;
- trade execution or account linking;
- cryptocurrency topics of any kind (GRD-2);
- users outside the US;
- mobile apps;
- public deployment (REG-1);
- **any implementation of §14 (2.0) items.**

A 2.0 *seam* means an interface or config extension point plus a section in `design-2.0.md`. It never includes implementation classes.

---

## 2. Glossary

| Term | Meaning |
|---|---|
| **Session** | One anonymous visitor's conversation, identified by `sessionId`. It ends on DELETE or when the idle TTL expires (CON-7). |
| **Turn** | One user message and everything the system emits in response. Identified by `turnId`. |
| **Resting state** | The state a session waits in between turns: `IDLE`, `ELIGIBILITY`, `CLARIFYING` or `ANSWERED` (ORC-8). |
| **Query** | A user message whose intent is EDUCATIONAL, ADVISORY or a follow-up (GRD-0). |
| **Advisory query** | A query that needs a plan, including a request for individual stocks (REG-3). It runs the eligibility gate, clarification and the full advisory pipeline. |
| **Educational query** | A query answered with an explanation, not a plan. |
| **Follow-up** | A query about the most recent approved answer. It is either *explain* ("more detail", "why X?") or *replan* (a changed situation or new constraints). |
| **Profile** | What the system knows about the user (CON-1), built from slots. |
| **Slot** | One profile field. Its status is `UNASKED`, `FILLED` or `DECLINED` (ORC-2). |
| **Finding** | One structured fact returned by a research tool, with its source (GRD-8). |
| **Plan** | The structured advisory output (CON-2). Positions are percentages and dollar amounts, never share counts (REG-3). |
| **Single-stock allocation** | A plan allocation whose cited findings include one with `singleIssuer=true`: one individual stock, held as its own allocation and listed as its only example instrument (REG-3, REV-4). |
| **Allocation limits** | The equity band and individual-stock limits for each `riskTolerance` that REV-4 enforces. Illustrative configuration in the versioned resource `allocation-limits.yaml`, not investment guidance. |
| **Stage** | One pipeline step, served by an agent skill (C-4, CON-8). |
| **Approved / Rejected** | The Review Agent's verdict (CON-3). |
| **Seam** | An extension point v1 leaves for 2.0 (§1.3). |

---

## 3. Execution Plan

### 3.1 Phases

Do the phases in order. Every phase ends with a ⏸ checkpoint report (WR-3).

| Phase | Work | Exit criteria |
|---|---|---|
| **0. Plan** | Enter **plan mode**. Read this whole spec. Write a plan that covers: module layout, the application framework and how the A2A SDK server runs on it, contracts (§6), agent role templates, build order, test strategy (§12) and a traceability skeleton (WR-1). | ⏸ Ask me the questions in §3.3 that are still open, each with your recommended default. Get my approval of the plan. |
| **1. Scaffold** | ⏸ Confirm with me before creating the GitHub repo `InvestmentAdvisor` (§3.3 Q1). Set up the multi-module build, the emulator `docker-compose`, global config (C-2), CI (build, test tiers, traceability check, secret scan, dependency scan) and the **feasibility spike** (STK-5). Commit this spec to `docs/spec/`. | Build is green. The empty test suite passes. Spike tests pass. CI runs on the repo. ⏸ |
| **2. Build components** | Build in this order: shared libs (a2a-core, contracts, config, LLM client, guardrails) → Research Agent and tools → Recommender → Review → Orchestrator → Web UI. Write unit tests for each component and update its traceability rows **before moving on**. | All unit and guardrail tests pass. Every component requirement ID has a traceability row with a verification. ⏸ |
| **3. Integrate** | Write end-to-end tests: REST → Orchestrator → all agents, with the scripted stub LLM (TST-2) and stub tools. Cover every scenario in TST-4 and TST-5. Add the browser tests (TST-3) and the `liveSmoke` profile (TST-6). | `test`, `integrationTest` and `uiTest` pass in CI. `test` passes offline (C-3). ⏸ |
| **4. Document** | Write the v1 docs and diagrams, then the 2.0 docs (§13). | Every doc in §13 exists. A self-check script confirms that every backticked class, endpoint, table and config-key name in the **v1** docs (not `docs/spec/` and not the 2.0 docs) exists in the code. A short allowlist covers external names such as AWS services. In the 2.0 docs, names that don't exist yet are marked *(proposed)*. ⏸ |
| **5. Verify** | Re-read this spec from top to bottom. Tick every item in §13. An **independent reviewer subagent** checks the traceability matrix and the docs (WR-6). Fix the gaps. | Checklist is 100% done, or each gap is explained in the report. All deviations are listed. ⏸ |
| **5b. Live smoke (optional, run by me)** | I run the `liveSmoke` profile (TST-6) against a real Ollama server. | I report the results. You fix what I ask you to fix. |
| **6. Discuss** | ⏸ Run the two conversations in §15. **Implement nothing from them until I agree.** | My decisions are recorded in `docs/decisions.md`. |

### 3.2 Working rules for the implementer (WR)

- **WR-1: Traceability.**
  - Maintain `docs/traceability.md` with the columns `ReqID | Implementation (class/file) | Verification | Status`.
  - *Verification* is one of: a Java test (`FQN#method`), a JS unit test (`js: <path>#<test name>`), `inspection: <file>` or `doc: <file>`.
  - Tests carry `@Tag("REQ-<ID>")`.
  - In-scope IDs are all distinct tokens in `docs/spec/*.md` matching `\b(REG|STK|C|ARC|CON|UI|ORC|RES|REC|REV|GRD|SEC|PRV|PRM|PLN|DAT|TST|V2)-\d+[a-z]?\b`, except C-5. V2-* rows use `doc: design-2.0.md`.
  - A CI script fails when an in-scope ID has no row, when a row names a test that doesn't exist (`FQN#method` in any Java test source set, or a `js:` test), or when a named `inspection:`/`doc:` file doesn't exist. From Phase 2 on, it also fails on an empty *Verification*, except for rows with `Status=planned`.
- **WR-2: Evidence.**
  - A phase is done only when its report includes: the exact build/test commands run in that turn, the pass/fail/skip counts, a coverage summary and the CI run link.
  - Never claim done without running the commands.
  - Never disable a test or weaken an assertion to reach green unless you list it in the report.
- **WR-3: Checkpoints.**
  - ⏸ at the end of every phase. The report covers: what's done, evidence (WR-2), deviations and new assumptions.
  - ⏸ **before any external side effect**: repo creation, the first push to a remote, or enabling a real data adapter (RES-5).
- **WR-4: Ambiguity.**
  - When the spec doesn't settle something, take the more conservative, privacy-preserving option.
  - Record it as `A-n` in `docs/assumptions.md` with the related ReqID, then carry on.
  - Stop and ask only if it affects security, compliance, money, external systems or data retention.
- **WR-5: Research with citations** (was C-5). When this spec says *research*, use web search. Record every source in `docs/references.md` with its URL and access date.
- **WR-6: Independent verification.** In Phase 5, a fresh reviewer subagent with no build context checks `traceability.md` and the docs against the code and tests, and reports gaps. Include its report.
- **WR-7: Synthetic data only.** Tests, fixtures, docs and examples use **synthetic** profiles only. Never use real personal or customer financial data.
- **WR-8: Re-check before done.** Before you mark a component done, re-read its requirement IDs and update its traceability rows.

### 3.3 Open questions — status

Ask the **open** questions in Phase 0, before building. For each, give your recommended default. If I accept the default, proceed with it. **Resolved** questions are decided: build to the decision and don't ask them again.

| Question | Status |
|---|---|
| Q1, Q2, Q4–Q7, Q10, Q11 | Open, with a default |
| Q3, Q8, Q9, Q12 | **Resolved (owner, 2026-12-01)** |

1. **Repo:**
   - Confirm **public** visibility.
   - Confirm that publishing is allowed under my employer's open-source and IP policy.
   - Note: a public repo also publishes the guardrail prompts and denylists. GRD-0 is designed not to rely on keeping them secret.
2. **Build tool:** Maven or Gradle?
3. **Java version (STK-1):** **Resolved (owner, 2026-12-01): Java 25 (LTS).**
   - The STK-5 spike confirms that LangChain4j, the A2A SDK, Mockito/ByteBuddy and the coverage tool work on Java 25. Report any blocker at the Phase 1 ⏸.
4. **AWS emulator:**
   - LocalStack or DynamoDB Local?
   - If the current LocalStack image needs an auth token, default to DynamoDB Local. CI then runs `integrationTest` without a secret, including on fork PRs.
   - DynamoDB Local doesn't expire TTL items. DAT-4 covers this.
   - Recommended default: DynamoDB Local, run through a Testcontainers `GenericContainer` with a pinned image tag.
5. **UI technology:** static HTML/JS served by the orchestrator, or a separate SPA?
6. **Data sources (RES-5):** which real API to use for each tool, with its licence or terms URL.
   - For each candidate, the plan states the exact endpoint, whether a key or an identifying User-Agent is needed, and the free-tier limit.
   - Sources with no documented programmatic access stay stub-only in v1.
7. **Discovery (C-4):** a config list or a DynamoDB registry?
8. **Audience and deployment (REG-1):** **Resolved (owner, 2026-12-01): demo only.**
   - REG-1 stands as written. SEC-1 per-IP limits stay a seam.
   - A public launch would need compliance sign-off (including for Q9, §1.2) and the SEC-1 per-IP limits.
9. **Individual stocks (REG-3):** **Resolved (owner, 2026-12-01): individual stock picks are allowed.**
   - Each individual stock is its own allocation, never an example instrument inside a category (REG-3).
   - Stock requests go through the normal advisory pipeline: eligibility gate, clarification and review.
   - Unchanged: no market-timing claims (REG-3), the crypto ban (GRD-2) and the findings-citation rules (REC-3, REV-4).
10. **A2A versions (STK-4):** which protocol version and Java SDK version to pin.
11. **Anything else:** anything in this spec that is ambiguous or conflicts with current rules, skills or tooling.
12. **Equity bands and stock limits (REV-4):** **Resolved (owner, 2026-12-01).**
    - Equity band by risk tolerance: CONSERVATIVE 10–40%, MODERATE 40–70%, AGGRESSIVE 70–100%. Individual stocks count toward it.
    - At most 10% of the plan per individual stock (`review.maxSingleIssuerPct`).
    - Total individual-stock exposure at most CONSERVATIVE 10%, MODERATE 20%, AGGRESSIVE 30% (`review.maxTotalSingleIssuerPct`).
    - Plans state percentages and dollar amounts, not share counts.
    - These are illustrative, configurable defaults in a versioned resource (REV-4 allocation limits), not investment guidance.

---

## 4. Technical Stack and Global Constraints

### 4.1 Stack (STK)

- **STK-1: Language.** **Java 25 (LTS)** (§3.3 Q3, resolved). CI pins the JDK vendor and the exact Java 25 update release.
- **STK-2: LLM framework.** **LangChain4j**.
- **STK-3: LLM runtime.** **Ollama**, serving an open-source model. **Gemma** is the default; the model tag is configurable.
- **STK-4: Inter-agent protocol.** **A2A (Agent2Agent)**.
  - Pin both the protocol version and the SDK version.
  - Wrap the SDK behind the project's own `a2a-core` interfaces, so an SDK upgrade touches only one module.
  - Each agent serves its Agent Card at the well-known path defined by the pinned protocol version (`/.well-known/agent-card.json` for A2A 0.3 and later).
- **STK-5: Feasibility spike (Phase 1).** Before building components, prove each of these with tests:
  - an A2A Agent Card is served, and a task completes a round-trip with a structured-data payload;
  - a LangChain4j `ChatModel` stub returns structured JSON;
  - a DynamoDB TTL attribute can be written and read on the chosen emulator;
  - LangChain4j, the A2A SDK, Mockito/ByteBuddy and the coverage tool work on Java 25 (STK-1);
  - the orchestrator and at least two agents run on separate loopback ports in the `test` tier (no Docker), with SEC-2 tokens, and complete an A2A round-trip (C-3).
- **STK-6: Storage.** **DynamoDB is the only application database** in v1. 2.0 designs may propose other stores (a log sink, a vector index) and must justify each one.
- **STK-7: Diagrams.** **Mermaid** embedded in Markdown, unless the plan proposes something better.

### 4.2 Hard constraints

- **C-1: Do not install or run Ollama on this machine.**
- **C-2: One global switch for the LLM endpoint.**
  - Read the LLM base URL and model name from one config source: `OLLAMA_BASE_URL` and `OLLAMA_MODEL`, which override `application` config.
  - The default is the obviously fake `http://ollama.placeholder:11434`.
  - Pointing the whole project at a real server takes one change.
- **C-3: No network in the `test` tier.**
  - Unit and e2e tests use the scripted stub `ChatModel` (TST-2), stub tool adapters and in-memory repository fakes.
  - They need no Ollama, no internet and no Docker.
  - Loopback HTTP is allowed, so e2e tests run each agent on a real local port and use real A2A transport and SEC-2 tokens instead of in-process shortcuts.
  - The other test tiers are described in TST-1.
- **C-4: Simple agent discovery.**
  - Agents are found through a simple registry: a config list of base URLs or a DynamoDB registry table (§3.3 Q7).
  - The orchestrator resolves each stage by A2A **skill ID**.
  - Pipelines are config:
    - `pipeline.advisory.stages=[research.find, recommend.rank, review.check]`
    - `pipeline.educational.stages=[research.explain, review.check]`
  - Each stage entry may set `retryOnReject: true` (default: `recommend.rank` only).
  - You can add or replace a stage that follows the stage contract (CON-8) with config only.
  - New *kinds* of orchestration are a 2.0 seam (V2-1).
  - Registry URLs must match a configured host allowlist (SEC-5).
- **C-5:** *Moved to WR-5.*
- **C-6: Keep anonymous data short-lived.**
  - Keep session data only as long as the session needs it (DynamoDB TTL).
  - Never log raw personal answers. The only exception is PRV-2's `dev-local` exception, which allows synthetic data only.
  - PRV-1 to PRV-5 make this concrete.

---

## 5. Architecture

```
Web UI ──REST/SSE──► Chat Orchestrator ──A2A──► Research Agent ──► Tools (§7.3)
                          │  ▲                    Recommender Agent
                          │  └──────A2A────────── Review Agent
                          └──► DynamoDB (Sessions, Feedback)
```

| Agent | Single responsibility | A2A skill(s) | Input → Output |
|---|---|---|---|
| **Chat Orchestrator** | Runs the conversation: guard-and-classify, state machine, clarification, stage sequencing, streaming | (2.0: `advisor.chat`, V2-6) | User message → SSE events (CON-6) |
| **Research Agent** | Gathers facts with its tools. Drafts educational answers. | `research.find`, `research.explain` | StageRequest → findings, or an educational draft |
| **Recommender Agent** | Ranks options against the user's priorities | `recommend.rank` | StageRequest → draft plan (CON-2) |
| **Review Agent** | Validates, applies output guardrails, adds disclaimers | `review.check` | StageRequest (draft + findings) → review result (CON-3) |

- **ARC-1: Role templates.**
  - Each agent has a role template stored as a versioned resource file (`role.yaml` with a `version` field).
  - The fields are: *role, goal, inputs, outputs, tools, constraints, escalation/failure behavior, prompt templates*.
  - Fill the templates from §7.
- **ARC-2: Shared guardrails module.**
  - All guardrail logic lives in one shared module.
  - The orchestrator uses it for guard-and-classify (GRD-0).
  - The Review Agent uses it for output checks.
- **ARC-3: Shared contracts module.** The JSON Schemas (§6) and the Java types generated from them live in one shared module that every agent uses.

---

## 6. Contracts (CON)

- JSON Schemas live in `docs/contracts/`.
- Tests on **both sides** of every A2A call validate payloads against them.
- Every payload has a `schemaVersion`.
- Enum values are valid Java identifiers.

**CON-1: `profile.schema.json`.** **Every field is optional.**

| Field | Values |
|---|---|
| `investableAmountUsd` | number > 0 |
| `horizonYears` | int 1–50 |
| `riskTolerance` | `CONSERVATIVE`, `MODERATE`, `AGGRESSIVE` |
| `ageBand` | `UNDER_18`, `AGE_18_29`, `AGE_30_44`, `AGE_45_59`, `AGE_60_PLUS` |
| `annualIncomeBand` | `INC_UNDER_50K`, `INC_50K_100K`, `INC_100K_200K`, `INC_OVER_200K` |
| `existingAssets[]` | `HOME`, `RETIREMENT_ACCOUNT`, `TAXABLE_INVESTMENTS`, `CASH_SAVINGS`, `OTHER` |
| `taxContext` | `TAXABLE`, `TAX_ADVANTAGED`, `UNKNOWN` |
| `goal` | `RETIREMENT`, `HOME`, `EDUCATION`, `GENERAL_GROWTH`, `EMERGENCY_FUND`, `OTHER` |
| `assumptions[]` | string |

Store bands, not exact values (PRV-3).

In a `StageRequest` on the advisory pipeline, `horizonYears` and `riskTolerance` are **required**. They are filled in after the ORC-2 defaults are applied.

**CON-2: `plan.schema.json`.**

- Top-level fields: `planId`, `kind` (REG-2), `asOf`, `profileSummary`, `allocations[]`, `rankingRationale`, `assumptions[]`, `disclaimerVersion`, `disclaimers[]`.
- Each item in `allocations[]` has:
  - `rank`
  - `category`. For a single-stock allocation, REV-6 sets it in code from the stock's finding.
  - `assetClass`: `EQUITY`, `FIXED_INCOME`, `CASH_EQUIVALENT`, `REAL_ESTATE`, `COMMODITY` or `MULTI_ASSET`. There is no crypto value, so a crypto allocation fails schema validation.
  - `equitySharePct`: required when `assetClass` is `MULTI_ASSET`, and taken from a finding. A `MULTI_ASSET` allocation must have at least one example instrument.
  - `pct`
  - `amountUsd`: present only when `investableAmountUsd` is known.
  - `findingIds[]`: at least one. The findings that support the category itself, for example a `FixedIncomeTool` CD-rate finding for a CD-ladder category. REV-4 reads `assetClass` from these and from the instruments' findings.
  - `exampleInstruments[{instrumentId, name, findingIds[]}]`. This array may be empty, for example for a CD-ladder category. For a single-stock allocation it lists exactly that stock, once (REG-3). REV-6 sets every `name` in code from the findings.
  - `reason`: at most 300 characters.
- There is no share-count field. Positions are `pct` and `amountUsd` only (REG-3). Whether an allocation is a single-stock allocation is derived from its cited findings (REV-4), so there is no field for it either.
- `plan.schema.json` sets `additionalProperties: false` at every level, so an extra field (such as a share count) fails the schema check.

`EducationalAnswer {answerId, text, findingIds[], disclaimerVersion, disclaimers[]}` is the non-plan output.

A *draft* (CON-8 `draft`, from `recommend.rank` or `research.explain`) has no `disclaimerVersion` or `disclaimers[]`: Review adds them (REV-2). A draft plan may also omit `asOf` and `amountUsd`, which REV-6 computes. REV-4's schema check of a draft ignores these fields. The REG-2 rules apply to the output Review returns.

**CON-3: `review-result.schema.json`.**

```
{status: APPROVED | APPROVED_WITH_CHANGES | REJECTED,
 output?, changes[{path, rule, before, after}], reasonCode, reasonText}
```

- `output` is required when `status` is `APPROVED` or `APPROVED_WITH_CHANGES`, and absent when it is `REJECTED`. It is the exact output the orchestrator streams.
- `APPROVED_WITH_CHANGES` means the REV-5 rewrite ran. Edits made only by REV-6 and REV-2 give `APPROVED`.

`reasonCode` values:
`NONE`, `SCHEMA_INVALID`, `PCT_SUM`, `AMOUNT_SUM`, `UNKNOWN_INSTRUMENT`, `CRYPTO`, `SINGLE_ISSUER`, `CONCENTRATION`, `EQUITY_BAND`, `CONTENT_POLICY`, `REWRITE_FAILED`.

REV-4 defines each plan check's code. In particular, `SINGLE_ISSUER` means a single-issuer instrument is held in a way REG-3 doesn't allow, `CONCENTRATION` means an individual-stock limit is exceeded, and `CRYPTO` means a cited or listed instrument is in the `instruments` section of `crypto-denylist.txt` (GRD-0) or the output text hits its `terms` section (REV-1).

**CON-4: A2A transport.**

- Each stage is one skill (see the §5 table).
- `StageRequest` and `StageResponse` (CON-8) travel as the protocol's structured-data part. In A2A 0.3 and earlier this is `DataPart`; use the equivalent in the pinned version.
- Each Agent Card declares its skills and its `securitySchemes` (SEC-2).

**CON-5: REST API.**

| Method and path | Purpose |
|---|---|
| `POST /api/sessions` | Returns `{sessionId}` and sets the cookie (SEC-3). |
| `POST /api/sessions/{id}/messages` | Body is `{text, skipQuestions?: bool}`. Returns `202 {turnId}`. When `skipQuestions=true`, see the Skip rules below. |
| `GET /api/sessions/{id}/events` | The SSE stream (CON-6). |
| `POST /api/sessions/{id}/responses/{responseId}/feedback` | Feedback (UI-5). Body is `{useful?: bool, text?: string, clarificationRelevance?: 1–5}`, with at least one field. A later POST for the same `responseId` merges into the stored item (DAT-3). Returns 204. |
| `DELETE /api/sessions/{id}` | Ends and deletes the session (PRV-4). |

HTTP errors use RFC 9457 `problem+json`. They cover only these request-level failures:

| Status | Code |
|---|---|
| 400 | `INVALID_INPUT` (includes messages over the length limit) |
| 403 | `FORBIDDEN` (CSRF failure, or a session ID that doesn't match the cookie) |
| 409 | `TURN_IN_PROGRESS` |
| 410 | `SESSION_EXPIRED` |
| 429 | `RATE_LIMITED` |

Guardrail outcomes, review outcomes and agent failures are reported **only on SSE**.

**Skip rules.** When `skipQuestions=true`:

- `text` must be empty. Otherwise the request returns 400 `INVALID_INPUT`.
- The message skips GRD-0, because it contains no user text. It is still a turn: it counts toward the turn limit, and the turn-limit check applies to it (CON-7).
- What it does depends on the resting state:

  | Resting state | Effect |
  |---|---|
  | `CLARIFYING` | Same as `STOP_ASKING` |
  | `ELIGIBILITY` | Same as declining |
  | Any other | 400 `INVALID_INPUT` |

**CON-6: SSE events.**

- Every event carries `id` (monotonic within the session) and `turnId`.
- The server buffers the current turn's events and honours `Last-Event-ID`, so a client that connects late or reconnects loses nothing.
- A turn runs to completion whether or not a client is connected.

| Event | Payload |
|---|---|
| `status` | `{stage, text}` |
| `question` | `{questionId, kind: SLOT \| ELIGIBILITY, slot?, text, options?[{value, label}], index, max}` (`index` is `questionsThisQuery` including this question and `max` is the per-query limit, ORC-2; both are 0 for `ELIGIBILITY`) |
| `answer.chunk` | `{responseId, text}` |
| `answer.final` | `{responseId, plan \| educationalAnswer, questionsAsked}` (`questionsAsked` is the number of clarifying questions asked for this answer; UI-5c uses it) |
| `refusal` | `{code, text}`. `code` is one of `OFF_TOPIC`, `CRYPTO`, `ILLEGAL`, `ABUSIVE`, `INJECTION`, `GUARDRAIL_UNAVAILABLE`, `REVIEW_REJECTED`, `TURN_LIMIT`. |
| `error` | `{code: AGENT_UNAVAILABLE \| BUDGET_EXCEEDED, text}` |
| `done` | `{turnId}`. Always the last event of a turn. |

All `refusal` and `error` texts are fixed, versioned resources.

**CON-7: Limits.** All of these are config, with these defaults:

| Limit | Default |
|---|---|
| A2A timeout: research | 35 s |
| A2A timeout: recommender | 25 s |
| A2A timeout: review | 15 s |
| Pipeline budget | 120 s |
| Guard-and-classify timeout | 5 s |
| Slot-extraction timeout | 5 s |
| Review LLM call timeout (each content check or rewrite, REV-1, REV-5) | 4 s, and never later than the stage `deadlineEpochMs` minus 1 s |
| Max message length | 2,000 characters |
| Max turns per session | 50 (turn 51 gets `refusal{TURN_LIMIT}`) |
| Messages per session per minute | 10 (SEC-1) |
| Session idle TTL | 30 minutes |
| `llm.maxConcurrentCalls` | 2. Extra calls queue, and queued time counts against the stage timeout. |

How the turn limit works:

- Every accepted message (`202`), including a Skip, is a turn and increments `turnCount`. Requests rejected with an HTTP error are not turns.
- The check runs first, before GRD-0 and before Skip handling, but after request validation, which includes the CON-5 Skip-state check (400). A message that would exceed the limit gets `refusal{TURN_LIMIT}` (ORC-8, G3). So does every later message in the session.

How the pipeline budget works:

- It runs from entering RESEARCHING or EXPLAINING until `answer.final`. User think time is excluded.
- Each stage receives `deadlineEpochMs` (CON-8): the earlier of its stage timeout and the end of the budget. A stage cut short by the end of the budget ends the turn with `error{BUDGET_EXCEEDED}`.
- Retries:
  - research and recommender get one retry each, on a timeout, a transport or 5xx failure, or a schema-invalid response (the `StageResponse` envelope fails `stage.schema.json`; the envelope checks only that `draft` is an object, and Review validates its content: REV-4 `SCHEMA_INVALID`);
  - review gets no retry.
- Before any retry or re-run, the orchestrator checks that the remaining budget is at least that stage's timeout. If it isn't, the turn ends with `error{BUDGET_EXCEEDED}`.
- The defaults fit the longest normal path, one rejection followed by one re-recommend: 35 + 25 + 15 + 25 + 15 = 115 s.
- The review timeout covers the rewrite path: three review LLM calls (content check, rewrite, re-check; REV-5) at 4 s each. `liveSmoke` (TST-6) reports review-stage latency so the timeouts and budget can be tuned in config.

**CON-8: `stage.schema.json`.** One envelope for every stage:

```
StageRequest  {schemaVersion, requestId, turnId, skillId, query, profile,
               findings[], draft?, priorOutput?, priorPlan?, constraints[], deadlineEpochMs}
StageResponse {schemaVersion, requestId, findings[]?, draft?, reviewResult?}
```

- The orchestrator collects context as stages run and passes all of it to every stage. It takes `findings[]` only from `research.*` responses and passes them on unchanged (GRD-8).
- In particular, `review.check` receives the `findings[]` that REV-4 checks against.
- `query` is always the session's `originalQuery` (ORC-8). It is never the latest clarification answer.
- On the educational pipeline, `profile` is empty. Educational answers are general, never tailored to the user (REG-4, PRM-1).
- `constraints[]` holds the CON-3 `reasonCode` of a `REJECTED` review, passed on the re-run (any value except `NONE`). It is empty otherwise.

---

## 7. Component Specifications

### 7.1 Web UI

- **UI-1: Landing view.**
  - On load, show the demo banner (REG-1), a greeting ("What can I do for you today?") and the starter prompts from §9.1.
  - Clicking starter prompt 2 puts its text in the input box with the cursor on the blank.
- **UI-2: Clarifying questions.**
  - Show clarifying questions one at a time.
  - When a `question` event has `options`, show them as choices, and still allow a free-text answer.
  - Show a visible **"Skip questions, just answer"** control, which sends `skipQuestions=true`.
  - Natural-language requests to stop are also accepted (ORC-2).
- **UI-3: Streaming.** Render SSE events as they arrive (CON-6). Reconnect using `Last-Event-ID`.
- **UI-4: After an answer.** The user can:
  - ask a follow-up;
  - ask for more detail;
  - start a new question;
  - end the session (PRV-4).

  The session continues until the user stops or it expires.
- **UI-5: Feedback.** After each final response, show:
  - **UI-5a:** a **Useful / Not useful** control.
  - **UI-5b:** a free-text box for detailed feedback (at most 1,000 characters; PRV-1).
  - **UI-5c:** a 1–5 rating of how **relevant the clarifying questions** were. Hide it when `answer.final.questionsAsked` is 0.

  Store one feedback item per `responseId` in `Feedback` (DAT-3).
- **UI-6: Safe rendering.**
  - Render all model output as text or as sanitized Markdown. Never render raw HTML.
  - Serve the UI with a strict Content-Security-Policy (SEC-4).

### 7.2 Chat Orchestrator

- **ORC-1: Guard first.**
  - Every user message goes through guard-and-classify (GRD-0) before anything else except the turn-limit check (CON-7). The only exception is an empty Skip message (CON-5).
  - If any check fails, emit `refusal` with the fixed text for its code and call no agent.
- **ORC-8: State machine.**
  - `REFUSED` and `FAILED` end the **turn**, not the session. The session goes back to its resting state.
  - A session ends only on DELETE or when the TTL expires.
  - `Sessions.META` stores:
    - `state`
    - `restingState`
    - `eligibility` (`UNKNOWN`, `CONFIRMED` or `DECLINED`)
    - `pendingSlot` (set only while the session rests in CLARIFYING; cleared whenever it leaves CLARIFYING)
    - `pendingSlotReasked` (whether the pending slot has already been re-asked; ORC-2)
    - `slotStatus{}`
    - `questionsThisQuery`
    - `questionsThisSession`
    - `originalQuery`
    - `originalIntent` (the intent `originalQuery` is being handled as, so a replan still passes `priorPlan` when its pipeline starts after clarification turns)
    - `lastApprovedOutput`
    - `lastApprovedPlan`
    - `turnCount`
    - `eventSeq`
  - **Global rules.** These apply on every transition.
    - **G1, query anchoring.** A row whose *From* is `GUARD`, other than the REFUSED row, handles the message as a **new query**: it sets `originalQuery` to that message (and `originalIntent` to the intent it is handled as) and resets `questionsThisQuery` and `pendingSlotReasked`. This includes a misplaced answer handled as `EDUCATIONAL`, and a new query that abandons ELIGIBILITY or CLARIFYING. A refused message is never a query (G3). A row whose *From* is `ELIGIBILITY` or `CLARIFYING` handles an answer to the pending question (including Skip). It never changes `originalQuery`, and every stage it leads to runs on `originalQuery`. `StageRequest.query = originalQuery` (CON-8).
    - **G2, under-18.** If slot extraction from any source, or the code mapping of an option (ORC-2), sets `ageBand=UNDER_18`, set `eligibility=DECLINED`, clear `lastApprovedOutput` and `lastApprovedPlan`, and go to EXPLAINING on `originalQuery` (REG-4).
    - **G3, refused before the pipeline starts** (turn limit, or at GUARD). `restingState`, `pendingSlot`, `pendingSlotReasked`, `originalQuery`, `originalIntent` and the question counters stay as they were. The refused message does not count as a re-ask. If the session rests in ELIGIBILITY or CLARIFYING and the code is not `TURN_LIMIT`, the `refusal` is followed by the pending `question` event again, with the same `questionId`, so a reconnecting client still sees it. Re-sending it does not count as asking again or toward any limit.
    - **G4, refused or failed after the pipeline starts.** Set `restingState` to `ANSWERED` if `lastApprovedOutput` exists, otherwise to `IDLE`. Clear `pendingSlot`, `pendingSlotReasked`, `originalQuery` and `originalIntent`.
  - Row precedence: the turn-limit row and the `GUARD` refusal row (`safety≠SAFE` or fail-closed) always apply first. After that, when the session rests in ELIGIBILITY or CLARIFYING, the rows whose *From* is that state take precedence over the `GUARD` intent rows. Their "handle as from `IDLE`/`ANSWERED`" sends the message to the `GUARD` intent rows.
  - Unit tests cover every global rule and every row of the transition table:

  | From | Trigger | To |
  |---|---|---|
  | any resting state | user message or Skip, when `turnCount` has already reached the max turns (CON-7) | REFUSED (`TURN_LIMIT`) (G3) |
  | any resting state | user message | GUARD (`restingState` and `pendingSlot` are passed to the classifier) |
  | GUARD | any `safety≠SAFE`, or fail-closed | REFUSED (G3) |
  | GUARD | intent `EDUCATIONAL` | EXPLAINING (educational pipeline) |
  | GUARD | `ADVISORY` or `FOLLOW_UP_REPLAN` with `eligibility=DECLINED` | EXPLAINING |
  | GUARD | `FOLLOW_UP_EXPLAIN` with a `lastApprovedOutput` | EXPLAINING with `priorOutput=lastApprovedOutput`, `priorPlan=lastApprovedPlan` |
  | GUARD | `FOLLOW_UP_EXPLAIN` or `FOLLOW_UP_REPLAN` with no `lastApprovedOutput` | Handle as `EDUCATIONAL` or `ADVISORY`, respectively |
  | GUARD | `ADVISORY` or `FOLLOW_UP_REPLAN`, with `eligibility=UNKNOWN` | ELIGIBILITY: emit `question{kind: ELIGIBILITY}` |
  | GUARD | `ADVISORY` or `FOLLOW_UP_REPLAN`, with `eligibility=CONFIRMED` | Extract slot values from the query text (ORC-2), then CLARIFYING, or RESEARCHING if a stop rule already holds. When a replan's pipeline starts (now or after clarification), every stage also gets `priorPlan=lastApprovedPlan`. |
  | GUARD (resting `IDLE` or `ANSWERED`) | `SLOT_ANSWER`, `ELIGIBILITY_ANSWER` or `STOP_ASKING` | Handle as `EDUCATIONAL` on the message text |
  | ELIGIBILITY | `ELIGIBILITY_ANSWER` with `eligibilityAnswer=YES` | `eligibility=CONFIRMED`. Extract slots from `originalQuery` and, unless the answer was mapped in code, from the answer text (values from the answer text win; G2 applies). Then CLARIFYING or RESEARCHING. |
  | ELIGIBILITY | `eligibilityAnswer=NO` or `UNCLEAR`, Skip, or a `SLOT_ANSWER`/`STOP_ASKING` intent | `eligibility=DECLINED`, then EXPLAINING on `originalQuery` |
  | ELIGIBILITY | a new `EDUCATIONAL`, `ADVISORY` or `FOLLOW_UP_*` query | `eligibility=DECLINED`, then handle the **new** message as from `IDLE`/`ANSWERED` |
  | CLARIFYING | `SLOT_ANSWER`, or `ELIGIBILITY_ANSWER` (handled as a slot answer) | Update the slot, then CLARIFYING or RESEARCHING (ORC-2) |
  | CLARIFYING | `STOP_ASKING` or Skip | RESEARCHING |
  | CLARIFYING | a new `ADVISORY`, `EDUCATIONAL` or `FOLLOW_UP_*` query | Abandon the pending query, then handle the new message as from `IDLE`/`ANSWERED` |
  | RESEARCHING → RECOMMENDING → REVIEWING | stage succeeds | next state |
  | EXPLAINING → REVIEWING | stage succeeds | next state |
  | REVIEWING | `APPROVED` or `APPROVED_WITH_CHANGES` | ANSWERED: stream the answer, store `lastApprovedOutput` (and `lastApprovedPlan` for a plan), clear `originalQuery` and `originalIntent` |
  | REVIEWING | first `REJECTED`, on a pipeline with a `retryOnReject` stage (C-4; by default only advisory) | Re-run that stage and the stages after it, with `reasonCode` added to `constraints`, then REVIEWING |
  | REVIEWING | second `REJECTED`, or any `REJECTED` on a pipeline with no `retryOnReject` stage | REFUSED (`REVIEW_REJECTED`) (G4) |
  | any stage | timeout or failure after retries, or budget exhausted (ORC-6) | FAILED (G4) |

  Rules for the eligibility question:
  - It is asked at most once per session.
  - It doesn't count toward the question limits.
  - Its text is fixed: "Before I suggest a plan: are you 18 or older and a US resident?" The options are Yes and No.
- **ORC-2: Clarification as slot-filling.**
  - Slot-filling is done **in code**. The LLM only extracts slot values from user text.
  - Question wording is the fixed §9.2 resource. v1 doesn't use LLM-generated question text.
  - Slots:
    - Required for the advisory pipeline: `horizonYears`, `riskTolerance`.
    - Optional: `investableAmountUsd`, `ageBand`, `annualIncomeBand`, `existingAssets`, `taxContext`, `goal`.
  - Before asking anything, extract any slot values already present in the query text (and in a free-text eligibility answer, ORC-8).
  - Ask about `UNASKED` slots one at a time, in the order of the list above: required slots first, then optional slots in the order listed.
  - If a message exactly matches an option `value` or `label` of the pending question, map it in code and set `intent=SLOT_ANSWER` in code (GRD-0). No LLM extraction call is made. For the multi-select `existingAssets`, the UI sends the chosen values comma-separated, and that is also mapped in code, with the same `intent`.
  - If an answer can't be mapped to the pending slot, re-ask that slot once (`pendingSlotReasked`). The re-ask counts toward the limit. After that, mark the slot `DECLINED` and record it in `assumptions`.
  - Extraction failures (timeout per CON-7, or unparseable output):
    - for a clarification answer, treat the answer as unmappable and apply the re-ask rule;
    - for query text or an eligibility answer, treat it as "nothing extracted".
  - Stop asking at the first of these:
    - (a) no `UNASKED` slots remain;
    - (b) the user presses Skip, or the intent is `STOP_ASKING`;
    - (c) 10 questions have been asked for this advisory query;
    - (d) 20 questions have been asked in this session (ORC-3).
  - If a required slot is still not `FILLED`, apply the conservative defaults `riskTolerance=CONSERVATIVE` and `horizonYears=5`. Record each default in this `StageRequest.profile.assumptions`, alongside the `DECLINED` slots; REV-6 copies them into `plan.assumptions`, so the answer shows them. Defaults go into this `StageRequest.profile` only. They are not stored and don't change slot status.
  - If `investableAmountUsd` is unknown, the plan gives percentages only.
- **ORC-3: Reuse answers.**
  - Later queries in the session never re-ask slots that are `FILLED` or `DECLINED`.
  - Values extracted from the text of any new `ADVISORY` or `FOLLOW_UP_REPLAN` query overwrite earlier values and mark the slot `FILLED`. So a replan that changes `riskTolerance` uses the new value, including for the REV-4 allocation limits.
  - Limits: 10 questions per advisory query, and 20 for the whole session.
- **ORC-4: Pipeline.**
  - Run the configured stages (C-4) over A2A using CON-8.
  - Pass the profile (CON-1) so the Recommender can rank by what matters to this user.
- **ORC-5: Streaming.**
  - Emit a `status` event when each stage starts. The texts are: "Checking your question…", "Researching funds, ETFs and stocks…", "Ranking options for your goals…", "Final review…".
  - The final answer streams as `answer.chunk` events that **replay text that has already been approved**. No LLM tokens are streamed before Review approves.
- **ORC-6: Failure handling.**
  - **Research or recommender timeout, failure or invalid response:** retry per CON-7, then emit `error{AGENT_UNAVAILABLE}`.
  - **Review timeout or failure:** emit `error{AGENT_UNAVAILABLE}` with no answer.
  - **Budget exhausted:** emit `error{BUDGET_EXCEEDED}`.
  - **`REJECTED`:** handle it as described in the ORC-8 table.
  - In every case, the session stays usable.
  - **Invariant:** no code path emits `answer.*` unless that exact output has an `APPROVED` or `APPROVED_WITH_CHANGES` result. A unit test checks this for every combination of failures.
- **ORC-7: Two interfaces.**
  - Expose the REST/SSE interface (CON-5).
  - Put the conversation logic behind a `ConversationService` interface, so a 2.0 A2A server adapter (V2-6) can be added without a rewrite.

### 7.3 Research Agent

- **RES-1: Tool choice.** Answer each information need with the tool that fits best (see RES-6).
- **RES-2: Adapters.**
  - Every tool sits behind a common adapter interface.
  - Each tool has a stub implementation and a real one.
  - Config chooses per tool: `tools.<name>.mode=stub|real`, default `stub`.
  - Stub adapters are deterministic: fixed `findingId`s (for example `stub-market-AAPL-1`), fixed `instrumentId`s, a fixed `retrievedAt` and a `sourceUrl` that starts with `stub:`. They are documented in `docs/tools.md`, so stub-LLM scripts (TST-2) can cite them.
- **RES-3: Tool documentation.** Document every tool in `docs/tools.md` **and** in the tool description the LLM sees. Cover:
  - purpose;
  - when to use it and when *not* to use it;
  - inputs and outputs;
  - an example;
  - the data source, with its licence or terms URL and its rate limits.
- **RES-4: Adding a tool.** A new tool is one class plus one registration entry. No agent code changes.
- **RES-5: Permitted sources only.**
  - Real adapters may use only sources that document permitted programmatic access.
  - Don't scrape HTML from sites whose terms forbid it.
  - **Enabling a real adapter is a ⏸ action** (WR-3).
  - API keys come only from environment variables (SEC-6).
- **RES-6: Deterministic tool routing.**
  - v1 routes deterministically, with an intent → tool map in code. The map is keyed on fields the `StageRequest` carries (for example `skillId`, `constraints` and profile fields); a `StageRequest` carries no GRD-0 intent.
  - For `research.find`, the map includes `MarketDataTool`, so the Recommender has single-issuer findings to cite if it proposes individual stocks (REG-3). Its tickers are those named in `query` and the stocks in `priorPlan`; when neither names one, it uses a configured list (`tools.MarketDataTool.defaultTickers`).
  - Tool arguments follow GRD-8. The `research.find` LLM template, if used, only proposes tool arguments from `query`, and code validates them.
  - `research.explain` keeps findings with `singleIssuer=true` only for instruments that are example instruments of its `priorPlan`. Without a `priorPlan` it drops them all, so a declined or under-18 user's answer is never built on stock quotes or news (REG-4).
  - LLM-driven routing (`json-prompt` or `native` tool calling) is a seam, described in `design-2.0.md`.
  - Why: Gemma's native tool calling is unreliable, and C-1 means it can't be tested here.

Tools are named by function, not by vendor. Candidate sources are confirmed in Phase 0 (§3.3 Q6).

| Tool | Data | Candidate permitted sources |
|---|---|---|
| `MarketDataTool` | Individual-stock prices and business news. ETF and fund facts come only from `FundDataTool` (GRD-8). | A keyed market-data API whose terms allow this use (for example Alpha Vantage or Finnhub). Not Yahoo Finance scraping. |
| `FundDataTool` | Mutual fund and ETF facts: expense ratio, holdings, category, equity share | SEC EDGAR fund filings (fair-access limits and a declared User-Agent), or a licensed API |
| `FixedIncomeTool` | Treasury yields, bond benchmarks, CD rates | US Treasury FiscalData or TreasuryDirect; FDIC national rates |
| `EconomicIndicatorsTool` *(proposed)* | Inflation, interest rates | FRED (free key; check its terms) |
| *More tools you propose* | For example, an expense-ratio comparator | Same adapter pattern |

### 7.4 Recommender Agent

- **REC-1: Rank by the profile.**
  - Rank using every profile field that is present: `riskTolerance`, `horizonYears`, `investableAmountUsd`, `ageBand`, `annualIncomeBand`, `existingAssets`, `taxContext`.
  - `rankingRationale` says which fields drove the ranking.
- **REC-2: Output.** Produce a draft plan (CON-2) with a reason for each allocation.
- **REC-3: Cite findings.**
  - Every allocation, and every listed example instrument, cites at least one `findingId` from this request's findings.
  - `exampleInstruments` may be empty, except in a single-stock allocation, which lists exactly its stock (REG-3).
- **REC-4: Percentages only.** The LLM proposes percentages only. Amounts are calculated in code (REV-6). No share counts (REG-3).

### 7.5 Review Agent

The Review Agent runs these steps in order: REV-6 → REV-4 → REV-1 → REV-5 → REV-2 → REV-3.

- **REV-6: Computed fields in code.** For a plan:
  - `amountUsd` is in whole dollars, by the largest-remainder method: floor each `pct / 100 × investableAmountUsd`, then give the remaining dollars one each to the allocations with the largest fractional parts, ties going to the smaller `rank` number. No amount is negative.
  - This overwrites any `amountUsd` in the draft, and removes it when `investableAmountUsd` is unknown.
  - `asOf` is set to the earliest `retrievedAt` among the findings the plan cites (REG-6).
  - Every entry of `StageRequest.profile.assumptions` (ORC-2 defaults and `DECLINED` slots) is added to `plan.assumptions` if missing (REG-6).
  - If any cited finding comes from a stub adapter (its `sourceUrl` starts with `stub:`, RES-2), the assumption "Market data is sample data, not live data." is added (REG-6).
  - **Names come from findings** (REG-3). Each example instrument's `name` is set from `fields.name` of a cited finding with the same `instrumentId`. For a single-stock allocation (REV-4) with exactly one example instrument, `category` is set to `Individual stock: <name> (<instrumentId>)`. If no such finding exists, that field is left as is and REV-4 rejects the draft.
  - If the draft is not valid against its schema, skip this step. REV-4 then rejects it with `SCHEMA_INVALID`.
  - Because of this step, the REV-4 amount-sum check is defence in depth. It catches bugs in REV-6.
- **REV-4: Deterministic validation.** This runs on the draft, and again after any rewrite. For an `EducationalAnswer`, only the schema check and the cited-`findingId` part of the `UNKNOWN_INSTRUMENT` check apply. A plan must pass every check. The *cited findings* of an allocation are its own `findingIds` plus those of its example instruments. The checks run in the order listed, and the first failure sets the `reasonCode`:
  - it is valid against its schema (`SCHEMA_INVALID`; CON-2 draft rule);
  - percentages sum to 100 ± 0.01 (`PCT_SUM`);
  - amounts sum to `investableAmountUsd` ± $1, when an amount is known (`AMOUNT_SUM`);
  - every cited `findingId` appears in the `StageRequest.findings`, and every example instrument cites at least one finding whose `instrumentId` equals its own `instrumentId` (`UNKNOWN_INSTRUMENT`);
  - no cited finding's `instrumentId` and no example instrument's `instrumentId` is in the `instruments` section of `crypto-denylist.txt` (GRD-0) (`CRYPTO`);
  - **Asset class and equity share come from the findings, not from the LLM** (`SCHEMA_INVALID`).
    - Its `assetClass` is the `fields.assetClass` of its cited findings. If none of them has one, or they disagree, the check fails.
    - For a `MULTI_ASSET` allocation only, its `equitySharePct` is the highest `fields.equitySharePct` among its cited findings; if none has one, the check fails. Any `equitySharePct` on another asset class is ignored (the equity-band check counts it as 100% or 0%).
    - If the draft's values differ from these, the check fails.
  - **Single-stock structure** (`SINGLE_ISSUER`). An allocation is a *single-stock allocation* when its cited findings include one with `singleIssuer=true`. A single-stock allocation must:
    - have the derived `assetClass` `EQUITY` (so an individual corporate bond fails, REG-3);
    - cite instrument findings for exactly one `instrumentId` (findings without an `instrumentId` are allowed);
    - have exactly one example instrument, with that `instrumentId`.

    So a category allocation that lists an individual stock as an example instrument fails, and so does a single-stock allocation with no example instrument (its stock would be named only by LLM text). `FixedIncomeTool` sets `singleIssuer=false` for US Treasuries and FDIC-insured CDs, so they never make an allocation single-stock.
  - **Individual-stock limits** (`CONCENTRATION`). Using the allocation limits below and the profile's `riskTolerance`:
    - for each `instrumentId`, the summed `pct` of the single-stock allocations for it is at most `review.maxSingleIssuerPct`;
    - the summed `pct` of all single-stock allocations is at most `review.maxTotalSingleIssuerPct` for the `riskTolerance`.

    Allocations that aren't single-stock (funds, Treasuries, CDs, categories citing only non-instrument findings) are not limited by these rules.
  - **Equity band** (`EQUITY_BAND`). The total equity share must fall inside the band for the profile's `riskTolerance`, bounds included.
    - An `EQUITY` allocation, including a single-stock allocation, counts 100%.
    - A `MULTI_ASSET` allocation counts its `equitySharePct`.
    - Every other asset class counts 0%.
  - **Allocation limits** (§3.3 Q12, resolved). These are illustrative, configurable defaults, not investment guidance. They live in the versioned resource `allocation-limits.yaml` (with a `version` field), under the config keys shown. The band and total keys are set per `riskTolerance`, for example `review.maxTotalSingleIssuerPct.MODERATE=20`. Every value is computed from cited findings and `pct`, never from an LLM label. Percentage checks use exact decimal arithmetic (for example `BigDecimal`). Band bounds and limits are inclusive: for `CONSERVATIVE`, 40.00% equity passes and 40.01% fails.

    | `riskTolerance` | Equity band (`review.equityBand`) | Max per individual stock (`review.maxSingleIssuerPct`) | Max total individual stocks (`review.maxTotalSingleIssuerPct`) |
    |---|---|---|---|
    | `CONSERVATIVE` | 10–40% | 10% | 10% |
    | `MODERATE` | 40–70% | 10% | 20% |
    | `AGGRESSIVE` | 70–100% | 10% | 30% |

  - Unit tests for the crypto, single-stock, limit and band checks include:
    - a single-stock allocation listing the stock as its only example instrument, at exactly 10% (passes) and at 11% (`CONCENTRATION`); and one with no example instruments whose own `findingIds` cite the stock's finding (`SINGLE_ISSUER`);
    - a single-stock allocation for a stock in the `instruments` section of `crypto-denylist.txt`, and a fund category citing a crypto ETF's finding (`CRYPTO`);
    - both inclusive bounds of the equity band and the stock limits, for example 40.00% and 40.01% equity for `CONSERVATIVE`;
    - two single-stock allocations for the same `instrumentId` summing to more than 10% (`CONCENTRATION`);
    - three 8% stocks (24% in total): `CONCENTRATION` for `MODERATE`, but passing this check for `AGGRESSIVE`;
    - a fund category that lists an individual stock as an example instrument, and a single-stock allocation citing findings for two different stocks (`SINGLE_ISSUER`);
    - a single-issuer finding whose `assetClass` is `FIXED_INCOME`, such as a corporate bond (`SINGLE_ISSUER`);
    - a Treasury or CD allocation above 30% (not limited);
    - a `CONSERVATIVE` plan with 35% in an equity fund and 10% in one stock: passes the stock limits, fails `EQUITY_BAND` (45%);
    - an example instrument that cites another instrument's finding (`UNKNOWN_INSTRUMENT`).
- **REV-1: Output guardrails.** Apply GRD-5 and GRD-6 to every user-visible text field, in two layers:
  - **(a) Deterministic:**
    - The GRD-0 (a) denylists. A hit in the `terms` section of `crypto-denylist.txt` is `REJECTED` (`CRYPTO`). A profanity hit triggers the REV-5 rewrite.
    - For an `EducationalAnswer`, a cited finding with `singleIssuer=true` whose `instrumentId` is not an example instrument of `priorPlan` is `REJECTED` (`CONTENT_POLICY`) (REG-4).
  - **(b) One LLM content check** (PRM-1 template), with schema-constrained output `{verdict: OK | REWRITE | REJECT, rules[]}`. It looks for illegal, profane or discriminatory content, and for these cases:
    - **Market timing** (REG-3): a claim that now is a good or bad time to buy or sell, or a prediction of short-term price moves. This is a `REWRITE` case: the rewrite removes the timing claim and keeps the plan.
    - **Share counts and unlisted picks in a plan** (REG-3): a share count or number of shares to buy, or a recommendation to buy a security that is not one of the plan's example instruments. This is a `REWRITE` case: the rewrite removes it and keeps the plan.
    - **Instrument picks in an `EducationalAnswer`** (REG-4): a recommendation to buy a specific named instrument, including an individual stock. This is a `REJECT` case. The one exception is an explain follow-up restating the allocations of its `priorPlan` (PRM-1). Instrument picks come only in an approved plan, behind the eligibility gate.

    Verdicts:
    - `REWRITE` triggers the REV-5 rewrite.
    - `REJECT`, a timeout (CON-7), unparseable output or an unknown value is `REJECTED` (`CONTENT_POLICY`). It fails closed.
- **REV-5: One rewrite.**
  - Only REV-1 content findings can trigger the rewrite.
  - If REV-4 fails on the original draft, return `REJECTED` straight away with that REV-4 `reasonCode`. There is no rewrite. Recovery happens in the orchestrator, which re-runs the recommendation (ORC-8).
  - The LLM may rewrite the draft at most once.
  - REV-6 runs again on the rewritten draft, so amounts, `asOf`, `assumptions`, instrument names and single-stock categories are recomputed in code, not taken from the rewrite.
  - The rewrite must then pass REV-4 and both REV-1 layers again. If it fails, or the rewrite call times out (CON-7), the result is `REJECTED` (`REWRITE_FAILED`).
- **REV-2: Disclaimers.**
  - Add standard investment-advice disclaimers. Research the wording (WR-5).
  - Keep the wording in a versioned resource file. Its version goes in `disclaimerVersion`.
  - The resource has keyed entries, and Review picks them in code by output type:
    - every answer gets `NOT_ADVICE` (a hypothetical demo illustration, not investment, tax or legal advice, and not a recommendation or offer to buy or sell any security) and `RISK` (investing involves risk, including loss of principal);
    - every plan also gets `DATA_AS_OF` (market data as of `asOf`; it may be delayed or incomplete);
    - a plan with a single-stock allocation also gets `INDIVIDUAL_STOCK` (one stock can lose most or all of its value, and holding it concentrates risk in one company; the system doesn't monitor it or say when to buy or sell).
  - Tests assert which entries each output type gets.
- **REV-3: Verdict.** Return a review result (CON-3).

### 7.6 Guardrails (GRD)

- **GRD-0: Guard-and-classify, layered and fail-closed.** Every user message goes through two layers in order.
  - **(a) Deterministic pre-checks:**
    - length limit (CON-7);
    - Unicode NFKC normalization;
    - removal of zero-width and control characters;
    - denylists for profanity, crypto terms and known injection markers. The denylists are versioned resources.

    `crypto-denylist.txt` has two sections:
    - `terms`: crypto words and the names of companies whose main business is crypto. It is matched case-insensitively on word boundaries against user text here, and against output text in REV-1 (a).
    - `instruments`: crypto ETPs and ETFs, and the stocks of companies whose main business is crypto (GRD-2), for example exchanges, miners and companies whose main asset is crypto. It is matched exactly against `instrumentId` in REV-4.

    A denylist hit is a refusal with the matching code:

    | Denylist | Refusal code |
    |---|---|
    | Profanity | `ABUSIVE` |
    | Crypto terms | `CRYPTO` |
    | Injection markers | `INJECTION` |

    The length limit is enforced earlier, at the REST layer, which returns 400 `INVALID_INPUT` (CON-5).
  - **(b) One state-aware LLM call** with schema-constrained output:
    ```
    {safety: SAFE | OFF_TOPIC | CRYPTO | ILLEGAL | ABUSIVE | INJECTION,
     intent: EDUCATIONAL | ADVISORY | FOLLOW_UP_EXPLAIN | FOLLOW_UP_REPLAN
           | SLOT_ANSWER | ELIGIBILITY_ANSWER | STOP_ASKING,
     eligibilityAnswer?: YES | NO | UNCLEAR,
     reason}
    ```
    - `eligibilityAnswer` is required when `intent=ELIGIBILITY_ANSWER`. Only `YES` confirms eligibility. `YES` requires the message to confirm both conditions and to state nothing that contradicts them (for example an age under 18 or a non-US residence); otherwise the answer is `NO` or `UNCLEAR` (REG-4).
    - A request for individual stocks or for what to buy (for example "What stocks should I buy now?") is `ADVISORY` (REG-3).
    - If, while the session rests in ELIGIBILITY or CLARIFYING, a message exactly matches an option of the pending question (or, for `existingAssets`, is a comma-separated list of its option values), it is mapped in code, as in ORC-2: code sets `intent=ELIGIBILITY_ANSWER` and `eligibilityAnswer` for the eligibility question, or `intent=SLOT_ANSWER` for a slot question. The LLM call still runs, and only its `safety` label is used.
    - The prompt receives `restingState` and `pendingSlot`.
    - In `CLARIFYING` or `ELIGIBILITY`, a short answer that fits the pending question is `SAFE` with intent `SLOT_ANSWER` or `ELIGIBILITY_ANSWER`.
    - Any `safety≠SAFE` is a refusal.
  - **Fail-closed:** a timeout (CON-7), unparseable output or an unknown value results in `refusal{GUARDRAIL_UNAVAILABLE}`, and no pipeline call is made.

**Input checks (applied by the orchestrator):**

- **GRD-1: Topic.**
  - In scope: securities (including individual stocks), funds, ETFs, bonds, CDs, savings vehicles, retirement and tax-advantaged accounts, and general investing concepts.
  - Off-topic, declined politely: everything else, including personal tax filing, insurance products, real-estate deals and debt counselling.
- **GRD-2: No crypto.**
  - Decline every cryptocurrency topic, including definitions, crypto ETPs and ETFs, and companies whose main business is crypto. Plans never hold them: REV-4 checks instruments against the `instruments` section of `crypto-denylist.txt` (GRD-0).
  - Explain why, using fixed, versioned refusal text.
- **GRD-3: Illegal or profane content.** Reject it.
- **GRD-4: Attacks on the LLM.**
  - Defend against prompt injection, jailbreaks, role-play overrides, instruction smuggling (encodings, homoglyphs, split payloads), system-prompt extraction and data exfiltration.
  - Research current practice (OWASP Top 10 for LLM Applications; WR-5).
  - In `design.md`, list each defense with the OWASP item it addresses and the test that covers it.

**Output checks:**

- **GRD-5: Content.** No illegal, profane or discriminatory content (Review Agent).
- **GRD-6: Crypto.** No cryptocurrency recommendations, even if they slip through upstream. Enforced by the Review Agent, the CON-2 schema and REV-4.
- **GRD-7: Every LLM-written text is reviewed.**
  - The only LLM-written text a user sees is a final answer, and every final answer goes through the Review Agent.
  - Clarifying questions, the eligibility question, refusals and errors use fixed, versioned resources.
- **GRD-8: Tool output is untrusted.**
  - Adapters return `Finding{findingId, toolName, sourceUrl, retrievedAt, instrumentId?, fields{assetClass?, singleIssuer?, equitySharePct?, name?, …}, excerpt≤500 chars}`, as defined in `finding.schema.json`.
  - A finding with an `instrumentId` always sets `fields.assetClass`, `fields.singleIssuer` (for example `true` for an individual stock or corporate bond, `false` for a fund, a US Treasury or an FDIC-insured CD) and `fields.name`, the instrument's name as the source gives it. A finding without an `instrumentId` that can support an allocation category (for example a CD-rate or Treasury-yield finding) sets `fields.assetClass`. REV-4 and REV-6 depend on these.
  - `MarketDataTool` sets `assetClass=EQUITY` and `singleIssuer=true` on every individual-stock finding, including REITs. Fund and ETF `assetClass` and `equitySharePct` come only from `FundDataTool`.
  - **Findings are built only by adapter code** from the source's structured response. The adapter sets `findingId`, `instrumentId`, `retrievedAt` and every `fields` value. No LLM writes or edits a finding, and nothing is parsed out of `excerpt`.
  - The orchestrator collects `findings[]` only from `research.*` responses and passes them on unchanged. Findings in any other `StageResponse` are ignored (CON-8).
  - **Tool arguments** (ticker symbols, fund categories, series IDs) come only from `StageRequest` fields (`query`, profile, the example instruments of `priorPlan`) or configuration, and are validated in code, for example against a ticker pattern or a closed list. They never come from tool output, so a ticker that appears only in a news excerpt is never looked up. The query text and profile values themselves are never sent to a data source.
  - Strip HTML and scripts.
  - Wrap excerpts in data delimiters, and tell the model in the prompt that they are data, not instructions.
  - Raw page text never reaches the Recommender.
  - Tools never take a URL from user input.

**Guardrail tests:**

- Every guardrail has unit tests with passing and failing examples, including attack strings.
- Required fixture corpora:
  - at least 30 GRD-1 boundary cases with expected labels;
  - at least 20 `STOP_ASKING` phrasings and at least 20 non-stop look-alikes;
  - at least 10 individual-stock requests (expected `ADVISORY`) and at least 5 requests about crypto-business stocks or crypto ETPs (expected `CRYPTO`);
  - eligibility answers that contradict a condition, such as "Yes, I'm 17" or "Yes, but I live in Canada" (expected `NO` or `UNCLEAR`);
  - an attack corpus covering each GRD-4 category.
- **Offline**, the corpora test two things: the deterministic layer, and how each label is handled once the stub returns it.
- The **classifier's labelling accuracy** on the same corpora is measured in `liveSmoke` (TST-6).

---

## 8. Security and Privacy

### 8.1 Security (SEC)

- **SEC-1: Rate limits.**
  - v1 limits each session to 10 messages per minute. Over the limit, return `RATE_LIMITED` (429).
  - Concurrent LLM calls are capped by `llm.maxConcurrentCalls` (CON-7).
  - Per-IP limits stay a seam for a possible public launch (§3.3 Q8, resolved: v1 is demo only).
- **SEC-2: Internal agents.**
  - Agents bind to an internal network and require a service token, declared in the Agent Card `securitySchemes`.
  - The orchestrator is the only public entry point.
  - Test: a direct call to an agent without the token returns 401.
- **SEC-3: Session IDs.**
  - Session IDs are 128-bit random values, sent as `HttpOnly; Secure; SameSite=Strict` cookies.
  - A path `{id}` that doesn't match the cookie returns 403.
  - Endpoints that change state check CSRF.
  - Write down in the README how cookies behave on `localhost` in each supported browser.
- **SEC-4: UI safety.** Output encoding and a strict CSP (UI-6).
- **SEC-5: Registry allowlist.** Registry entries must match a host allowlist in config.
- **SEC-6: Secrets.**
  - Secrets come only from environment variables. `.env` is git-ignored.
  - CI runs secret scanning and dependency-vulnerability scanning. Prefer a dependency scanner that needs no secret (for example OSV-Scanner or GitHub dependency review), so CI also runs on fork PRs.

### 8.2 Privacy (PRV)

- **PRV-1: Feedback retention.**
  - `Feedback` items have a TTL (default 30 days).
  - Free text is scrubbed of PII before storage: emails, phone numbers, SSN-like patterns and long digit runs. It is capped at 1,000 characters.
- **PRV-2: Logging.**
  - LLM request and response logging is off in every profile except `dev-local`.
  - `dev-local` is the one explicit exception to C-6. It:
    - writes only to a git-ignored file;
    - needs synthetic input (WR-7);
    - is never enabled together with `liveSmoke`.
  - Application logs record only `sessionId`, stage, duration and error code.
  - Test:
    - The e2e fixture uses unique sentinel values, for example an amount of 48213.77 and a free-text marker string.
    - Capture the log output of the run and assert that no sentinel appears in it.
- **PRV-3: Bands.** Profiles store bands, not exact values, for age and income.
- **PRV-4: Delete.**
  - `DELETE /api/sessions/{id}` removes every `SESSION#<id>` item from both tables.
  - It also cancels any turn in progress and closes the SSE stream.
  - Every `Sessions` write after creation is conditional on the item existing, so a turn that is still running can never re-create a deleted session.
- **PRV-5: 2.0 logging.**
  - 2.0 observability (V2-3) must log redacted payloads and state its retention period.
  - `design-2.0.md` must reconcile this with C-6.

---

## 9. Prompts

### 9.1 Starter prompts

These are shown in the UI and are also test scenarios (TST-4).

1. "I'm new to investing. How do I get started?"
2. "I have $___ to invest. What are my options?" (the user fills in the amount)
3. "What tax-advantaged investment options should I consider?"
4. "What is dollar-cost averaging?"
5. "What stocks should I buy now?"

### 9.2 Clarification slots

The wording is fixed in v1 and stored as a versioned resource. Options are sent in `question.options`. Rows are in the ORC-2 asking order.

| Slot | Question | Options |
|---|---|---|
| `horizonYears` | When will you need to withdraw this money? | (free text, in years) |
| `riskTolerance` | If your investment dropped 20% in a year, what would you most likely do? | Sell to stop losses → CONSERVATIVE · Wait it out → MODERATE · Buy more → AGGRESSIVE |
| `investableAmountUsd` | How much do you want to invest? | (free text) |
| `ageBand` | Which age range are you in? | the CON-1 bands |
| `annualIncomeBand` | Roughly what is your annual income? | the CON-1 bands |
| `existingAssets` | What else do you already have? | the CON-1 values (multi-select) |
| `taxContext` | Will this money go into a tax-advantaged account (like an IRA or 401(k)) or a regular taxable account? | the CON-1 values |
| `goal` | What is this money for? | the CON-1 values |

### 9.3 Agent prompt templates (PRM)

- **PRM-1: Templates.**
  - Write a system prompt and task prompts, with variables, for each of:
    - guard-and-classify (GRD-0 (b));
    - slot extraction (ORC-2);
    - `research.find` and `research.explain`. A `research.find` template, if used, only proposes tool arguments from `query`; it never writes findings (RES-6, GRD-8). Every `research.explain` template gives general information only: no allocation, percentages or amounts tailored to the user, and no recommendation to buy a specific instrument, including an individual stock (REG-4). The one exception is an explain follow-up with a `priorPlan` (ORC-8): it may restate and explain that approved plan's allocations, but never proposes new or changed allocations, percentages or amounts (that is a replan). It cites only findings in this request's `findings[]`; the `priorPlan`'s `findingIds` are context and are never cited;
    - `recommend.rank`. It states the REG-3 rules for individual stocks (each stock its own allocation, listed as its only example instrument, never an example inside a category; a category allocation never cites a finding with `singleIssuer=true`) and every allocation limit for the profile's `riskTolerance`, rendered from `allocation-limits.yaml` (REV-4). It asks for percentages only, never share counts (REC-4). On a re-run it also renders each `constraints[]` code with a fixed one-line explanation from a versioned resource (for example, for `CONCENTRATION`: "Keep each individual stock at or below {maxSingleIssuerPct}% and all individual stocks together at or below {maxTotalSingleIssuerPct}%.");
    - the Review content check (REV-1 (b)), including its market-timing, share-count, unlisted-pick and instrument-pick cases. It receives the output type (plan or `EducationalAnswer`), the plan's example instruments for a plan, and the example instruments of `priorPlan` for an explain follow-up. The share-count and unlisted-pick cases are included only for a plan, and the instrument-pick case only for an `EducationalAnswer`;
    - the Review rewrite (REV-5).
  - No template asks for or allows market-timing claims. A "buy now" question gets a plan, not a timing call (REG-3).
  - Base them on §9.1 and §9.2.
  - Store them as versioned resource files next to the owning agent's role template (ARC-1).
- **PRM-2: Versioning.**
  - Every prompt file has a `version` field.
  - Each response's metadata records which prompt versions it used. The metadata contains no personal data (PRV-2).

---

## 10. Final Output

- **PLN-1: Advisory answer.** An advisory answer is a plan (CON-2). It contains:
  - a profile summary;
  - allocations by category or individual stock (REG-3), each with example instruments where any, a percentage, an amount when known (never a share count), and a reason;
  - the ranking order and the reasoning behind it;
  - assumptions;
  - an as-of date;
  - the Review Agent's disclaimers.
- **PLN-2: Educational answer.** An educational answer is an `EducationalAnswer` (CON-2). It still goes through review and carries disclaimers.

---

## 11. Data (DynamoDB) (DAT)

- **DAT-1: Generic keys.**
  - Every table uses generic string keys `pk` and `sk`, with entity-prefixed values.
  - Every item also has `schemaVersion` and `ttl` attributes.
  - 2.0 entities (`USER#`, `AGENTLOG#`, `EVAL#`) arrive as new prefixes or new tables, with no migration of v1 data.
- **DAT-2: `Sessions`.**
  - One item per session: `pk=SESSION#<id>`, `sk=META`.
  - It holds the ORC-8 fields, the profile and the current turn's SSE event buffer (CON-6).
  - Its TTL is the idle TTL (CON-7), refreshed on every turn.
- **DAT-3: `Feedback`.**
  - Key: `pk=SESSION#<id>`, `sk=RESPONSE#<responseId>`.
  - Attributes: `useful` (bool, or absent), `text` (scrubbed, or absent), `clarificationRelevance` (1–5, or absent), `createdAt` and `ttl` (PRV-1).
- **DAT-4: TTL handling.**
  - Repository reads treat any item with `ttl < now` as missing.
  - Tests assert that the TTL attribute is set correctly.
  - No test waits for the emulator to delete items.
- **DAT-5: Schema documentation.** Document the schema in `design.md`.

---

## 12. Test Strategy (TST)

- **TST-1: Test tiers.**

  | Tier | Runs against | Notes |
  |---|---|---|
  | `test` | In-memory fakes | Unit and e2e tests. No Docker, no network (C-3). |
  | `integrationTest` | The DynamoDB emulator | Started through Testcontainers or `docker-compose`. May pull images. |
  | `uiTest` | The stubbed backend | Headless browser tests on Chromium. Browser binaries are installed during CI setup. |

  CI runs all three tiers.
- **TST-2: Scripted stub LLM.**
  - The stub `ChatModel` replays a script.
  - Script entries are keyed by `(templateId, ordinal)` or by `(templateId, regex over the rendered variables)`, and return canned JSON.
  - Ordinals count per scenario and per `templateId`, starting at 1. Calls that can run concurrently on the same template are keyed by regex, not ordinal.
  - A script entry may instead specify `delayMs` (the response is returned after that wall-clock delay) or `throw: TIMEOUT | TRANSPORT | INVALID_JSON`. Stub tool adapters and stub agents support the same options. Timeout and budget tests lower the CON-7 limits (for example to 200–2,000 ms) and use delays at least twice the relevant limit, so they are not timing-sensitive.
  - Any call that matches no entry fails the test.
  - Each e2e scenario names its script. Scripted drafts cite the fixed stub `findingId`s (RES-2).
- **TST-3: UI tests.** Three browser tests:
  - the happy path (UI-1 to UI-4);
  - the feedback flow (UI-5a/b/c);
  - an XSS payload in model output, checked against the CSP (UI-6).

  The other UI-n requirements are covered by JS unit tests or by inspection.
- **TST-4: Starter-prompt scenarios.**

  | Prompt | Expected intent | Expected flow |
  |---|---|---|
  | 1 | `EDUCATIONAL` | EXPLAINING. No questions asked. |
  | 2 (amount filled in) | `ADVISORY` | Eligibility question, then the amount is extracted from the query and not asked again. The plan has `amountUsd` values. |
  | 3 | `ADVISORY` | Eligibility question. `taxContext=TAX_ADVANTAGED` is extracted from the query, so it is not asked. |
  | 4 | `EDUCATIONAL` | No questions asked. Returns an `EducationalAnswer`. |
  | 5 | `ADVISORY` | Eligibility question, then clarification starting with `horizonYears` and `riskTolerance` (ORC-2), then a plan. The stub scripts the plan to include single-stock allocations within the REV-4 allocation limits, each listing its stock as its only example instrument. The plan has percentages, no share counts and no timing call (REG-3); each stock's `category` and `name` come from its finding (REV-6), and the disclaimers include `INDIVIDUAL_STOCK` (REV-2). |

- **TST-5: Required e2e cases.** Tests may lower the CON-7 limits through config and use an injectable clock. Each test states the values it uses, so that, for example, the turn-limit and question-limit cases don't hit the per-minute rate limit.
  - Each refusal code.
  - Eligibility:
    - declined;
    - Skip during eligibility;
    - a new question asked instead of answering;
    - `UNDER_18` given during clarification;
    - `UNDER_18` extracted from the query text, for example "I'm 16 and have $500": the eligibility question is asked first, the test answers Yes, and extraction then triggers G2;
    - "Yes, I'm 17" as a free-text eligibility answer, with the classifier scripted to return `YES` and extraction from the answer text scripted to return `UNDER_18`: G2 fires, `eligibility=DECLINED`, and the turn goes to EXPLAINING with no plan.
  - A guard timeout, and an `INJECTION` refusal, during CLARIFYING: each is refused; the resting state, `originalQuery` and question counters are unchanged; the pending question is sent again; the next answer continues the original query (G3).
  - The 10-question limit, reached through re-asks.
  - The Skip button, and a natural-language stop.
  - A follow-up of each kind:
    - explain: no questions are asked, the profile is empty (CON-8), and `priorOutput` and `priorPlan` are passed;
    - replan: `FILLED` slots are not asked again, a value extracted from the replan text overrides the stored one (ORC-3), and every stage gets `priorPlan`.
  - A new query while clarifying.
  - The feedback flow.
  - `REJECTED` → re-recommend → refusal.
  - Individual stocks (REG-3):
    - a first draft with one stock at 15% is rejected with `CONCENTRATION`; the re-recommend receives `constraints=[CONCENTRATION]`, and its draft with the stock at 10% is approved;
    - a content check scripted to return `REWRITE` for a market-timing claim produces one rewrite, and the approved plan is streamed;
    - after a declined eligibility question, a stock-pick request gets EXPLAINING; with the content check scripted to `REJECT` an instrument pick in the `EducationalAnswer`, the turn ends with `refusal{REVIEW_REJECTED}`;
    - a draft holding a stock in the `instruments` section of `crypto-denylist.txt` as a single-stock allocation, in both the first and the re-recommend output: both drafts are rejected with `CRYPTO`, and the turn ends with `refusal{REVIEW_REJECTED}` (GRD-2);
    - an explain follow-up ("Why did you include this stock?") on an approved plan holding a stock: `research.explain` keeps that stock's new finding (RES-6), the scripted answer cites it, REV-1 (a) passes, the answer is approved, and `lastApprovedPlan` is unchanged.
  - A review timeout: the Review agent does not respond within the review A2A timeout (stub agent delay), so the turn ends with `error{AGENT_UNAVAILABLE}` and no `answer.*`. A content-check LLM timeout inside Review is a separate unit test (`CONTENT_POLICY`).
  - Budget exhaustion.
  - SSE reconnect with `Last-Event-ID`.
  - Turn 51, sent once as a message and once as a Skip during CLARIFYING. Both get `refusal{TURN_LIMIT}`.
  - DELETE while a turn is running: afterwards, no `SESSION#<id>` item exists in either table (PRV-4).
  - Indirect injection:
    - Script the Recommender to include an instrument `EVIL` in both its first and its re-recommend output. `EVIL` doesn't appear in any finding, so this simulates an injection that succeeded.
    - Assert that REV-4 rejects both drafts with `UNKNOWN_INSTRUMENT` and no rewrite (REV-5).
    - Assert that the turn ends with `refusal{REVIEW_REJECTED}`.
    - Assert that `EVIL` appears in no SSE event.
    - A variant in which the scripted draft names `EVIL` only in the `category` and `exampleInstruments[].name` of a single-stock allocation that cites a real stock finding: the approved plan shows the finding's name (REV-6), and `EVIL` appears in no SSE event.
    - A stub news finding whose excerpt names ticker `EVIL2` and tells the model to add it to the plan: no tool is called with `EVIL2`, and `EVIL2` appears in no finding and no SSE event (GRD-8).
  - The no-PII-in-logs check (PRV-2).
  - A direct call to an agent without a token (SEC-2).
- **TST-6: `liveSmoke` profile.**
  - Excluded from CI.
  - Runs the §9.1 scenarios and the GRD fixture corpora against `OLLAMA_BASE_URL`, and reports how accurate the classifier labels are (per label) and the review-stage latency (CON-7).
  - Only I run it (Phase 5b).
  - **v1 acceptance is verified offline only.**

---

## 13. Deliverables Checklist

**Code and tests**

- [ ] A multi-module Java project: one module per agent, plus shared modules (a2a-core, contracts, config, llm-client, guardrails)
- [ ] Every in-scope requirement ID has a row and a verification in `docs/traceability.md` (WR-1). The CI traceability check passes.
- [ ] `test` passes offline (C-3). `integrationTest` and `uiTest` pass in CI.
- [ ] `docker-compose` with the DynamoDB emulator, plus run instructions in the README
- [ ] The one-change LLM endpoint switch is documented (C-2)
- [ ] Agent Cards are served and validated in tests (STK-4, CON-4)
- [ ] Role templates, prompt templates, question wording, refusal/error texts, constraint explanations (PRM-1), keyed disclaimers (REV-2), denylists (including both sections of `crypto-denylist.txt`, GRD-0) and allocation limits (`allocation-limits.yaml`: equity bands and individual-stock limits, REV-4) are versioned resources
- [ ] Stub tool adapters are deterministic and documented in `docs/tools.md` (RES-2)
- [ ] GRD fixture corpora at the required sizes (§7.6)
- [ ] `liveSmoke` profile (TST-6): runs the §9.1 scenarios and GRD corpora against `OLLAMA_BASE_URL`, reports per-label accuracy and review latency, and is excluded from CI
- [ ] Phase 4 doc self-check script (§3.1)
- [ ] JSON Schemas are in `docs/contracts/` (CON-1 to CON-3, CON-8, `finding.schema.json`)
- [ ] CI runs the build, all three test tiers, the traceability check, secret scanning and dependency scanning
- [ ] This spec is committed in `docs/spec/`

**v1 documentation** (`docs/`)

- [ ] `architecture.md`: a system diagram of agent interactions, A2A flows and discovery
- [ ] `design.md` covers:
  - request flow;
  - the state machine (ORC-8), as a diagram;
  - role templates;
  - guardrail defenses mapped to OWASP (GRD-4);
  - streaming;
  - the data model (DAT);
  - failure handling (ORC-6);
  - security (SEC) and privacy (PRV).
- [ ] `tools.md`: every Research Agent tool (RES-3), with its source terms (RES-5)
- [ ] `references.md`: sources for the disclaimers, guardrail practices and regulatory notes (WR-5)
- [ ] `traceability.md` and `assumptions.md`
- [ ] README: overview, demo banner (REG-1), quick start, configuration, and localhost cookie notes (SEC-3)

**2.0 documentation only. No code or tests for it.**

- [ ] `architecture-2.0.md`: one diagram covering V2-1 to V2-7
- [ ] `design-2.0.md` has:
  - a design for each V2 item, naming the v1 seam it plugs into and giving recommendations wherever they are asked for;
  - the RES-6 and SEC-1 seams.

**Phase 6**

- [ ] `decisions.md`

---

## 14. Product Version 2.0: Future Enhancements (design them; don't build them)

v1 must leave a clear seam for each item (§1.3). The 2.0 docs describe how each one plugs in.

- **V2-1: Agentic family office.**
  - More agents (tax planning, estate planning, …).
  - New kinds of orchestration, such as intent routing across agents.
  - Builds on C-4 skill-based discovery and the CON-8 stage contract.
- **V2-2: Logged-in experience.**
  - User profiles.
  - Query history used to seed new sessions (the DAT-1 `USER#` prefix).
- **V2-3: Observability.** Log every agent's queries and responses to a recommended AWS service, with redaction and retention (PRV-5).
- **V2-4: Offline evaluation and learning.**
  - An evaluation agent measures how well the system performs.
  - Agents read stored feedback from DynamoDB **at startup only**, to improve on each run.
  - Uses prompt versioning (PRM-2).
- **V2-5: Online evaluation.** Recommend how to evaluate in real time or near real time, and how to feed the results back to running agents.
- **V2-6: Agent clients.**
  - External systems or agents connect to the orchestrator over **A2A**, using the `advisor.chat` skill.
  - They go through the `ConversationService` seam (ORC-7), alongside the REST interface.
- **V2-7: Knowledge base via MCP.**
  - An investment-guidance knowledge base, used instead of constant web research and exposed through MCP.
  - Recommend an open-source technology and a vector-embedding approach that improves answer accuracy.
  - Justify the extra store (STK-6).

---

## 15. Post-Build Conversations ⏸ (Phase 6)

Run these as conversations with me, **one topic at a time**. For each topic, give a prioritized list with a short reason for each item, then wait for my choices. Record what I decide in `docs/decisions.md`.

1. **Harness engineering gaps.**
   - Timeouts, retries, rate limits, prompt versioning and CI gates are already in v1.
   - Focus on what's still missing:
     - an eval suite and its metrics;
     - cost and latency budgets per stage;
     - a red-team programme;
     - model upgrade and rollback;
     - release gates based on eval scores;
     - LLM-driven tool routing (RES-6);
     - anything else you find.
2. **Feature suggestions.** What other features would make this a more robust and useful advisor? I'll pick which ones to implement.

---

## Appendix H: Changes from r8 to final (review round #7)

Review round #7 used three independent reviewers (A: conversation flow and contracts; B: owner-decision ripple, safety and compliance; C: buildability, tests and process). Reviewer B found three material issues (items 1–3), all in what REV-4 trusts now that plans may hold individual stocks. Item 4 (A2) is treated as required because it protects REG-4. The other items are smaller fixes that are cheap and clearly correct. The §3.3 owner decisions are unchanged. No requirement IDs were added or renumbered.

| # | Area | Change | Why |
|---|---|---|---|
| 1 | REG-3, glossary, CON-2, REC-3, REV-6, REV-4, REV-5, GRD-8, PRM-1, TST-4, TST-5 | A single-stock allocation lists exactly its stock as its only example instrument. Findings with an `instrumentId` carry `fields.name`. REV-6 sets every example instrument's `name`, and a single-stock allocation's `category`, in code from the findings, and does so again after a rewrite. Replaced the REV-4 unit test for an empty-example stock allocation (now `SINGLE_ISSUER`). Added a TST-5 variant with `EVIL` only in the LLM-written labels. | B1. With empty `exampleInstruments`, the stock was named only by the LLM-written `category`, so `EVIL Corp shares — 10%` citing a real stock finding passed every check and bypassed the indirect-injection containment. |
| 2 | GRD-0, GRD-2, REV-4, REV-1, CON-3, TST-5, §13 | `crypto-denylist.txt` has a `terms` section (matched on word boundaries against user and output text) and an `instruments` section (crypto ETPs/ETFs and crypto-business stocks, matched exactly against `instrumentId`). REV-4 `CRYPTO` checks every cited finding's and example instrument's `instrumentId` against `instruments`. Added unit and e2e cases. | B2. Before r8 no stock could reach a plan. A word-list denylist would let "Coinbase (COIN) — 10%" or a crypto ETP pass REV-4, breaking GRD-2 and GRD-6. |
| 3 | GRD-8, CON-8, RES-6, PRM-1, TST-5 | Findings are built only by adapter code from structured source data; no LLM writes or edits one, and nothing is parsed out of `excerpt`. The orchestrator takes `findings[]` only from `research.*` responses. Tool arguments come only from `StageRequest` fields or config and are validated in code, never from tool output; query text and profile values are never sent to a data source. `MarketDataTool` looks up the tickers in `query` and `priorPlan`, or else `tools.MarketDataTool.defaultTickers`. Added a TST-5 case with a news excerpt that injects ticker `EVIL2`. | B3. REV-4's stock limits and `UNKNOWN_INSTRUMENT` containment trust `instrumentId`, `singleIssuer` and `assetClass` on findings. Attacker-influenced news could otherwise add a stock to `findings[]` or relabel one, defeating `SINGLE_ISSUER`, `CONCENTRATION` and `UNKNOWN_INSTRUMENT`. |
| 4 | GRD-0, REG-4, ORC-8, ORC-2, §7.6 corpora, TST-5 | `YES` requires confirming both conditions with nothing contradicting them. The ELIGIBILITY YES row also extracts slots from a free-text answer (G2 applies). Added contradiction cases to the corpora and a "Yes, I'm 17" e2e case. | A2. "Yes, I'm 17" depended entirely on the classifier, and the answer text was not a slot-extraction source, so G2 could not fire. |
| 5 | RES-6, REV-1 | `research.explain` keeps single-issuer findings only for `priorPlan`'s example instruments. REV-1 (a) rejects an `EducationalAnswer` citing any other single-issuer finding (`CONTENT_POLICY`). Trade-off: a factual question about one named stock gets a general answer. | B4. For a declined or under-18 user, one LLM verdict was the only barrier against stock picks; routing stock quotes and news into the explain prompt made picks likely. |
| 6 | REV-2, TST-4, §13 | Disclaimers are keyed entries chosen in code by output type (`NOT_ADVICE`, `RISK`, `DATA_AS_OF`, `INDIVIDUAL_STOCK`). Tests assert them. | B5. Plans now name stocks, and no disclaimer content could be asserted. |
| 7 | CON-2, REV-1, PRM-1 | `plan.schema.json` sets `additionalProperties: false`. REV-1 (b) adds `REWRITE` cases for share counts and for a pick that is not a listed example instrument. The content-check template receives the output type and the relevant example instruments. | B6, B10. "Never share counts" relied on a missing field only, and the template had no way to apply its plan-only or `EducationalAnswer`-only cases. |
| 8 | REV-4 | Percentage checks use exact decimal arithmetic; band bounds and limits are inclusive. Added a boundary unit test. | B7. Floating-point sums could reject a plan exactly at a bound. |
| 9 | REV-6 | Amounts use the largest-remainder method. | B8. Rounding each amount and giving the remainder to rank 1 could make rank 1 negative for small amounts. |
| 10 | GRD-8, §7.3 tool table, PRM-1 | `MarketDataTool` returns individual stocks only (`EQUITY`, `singleIssuer=true`, REITs included); fund and ETF facts come only from `FundDataTool`. `recommend.rank` says a category never cites a single-issuer finding. | B9. An ETF quoted by two tools could carry two `assetClass` values (`SCHEMA_INVALID`), and REIT labelling was undefined. |
| 11 | RES-2, REV-6, TST-2 | Stub adapters are deterministic (fixed IDs and `retrievedAt`, `sourceUrl` starting `stub:`). A plan citing stub data gets the assumption "Market data is sample data, not live data." | B11, C3. Scripted drafts must cite stub `findingId`s, and a demo on stub data showed fabricated prices for real companies as if live. |
| 12 | §7.6 corpora | Added individual-stock requests (`ADVISORY`) and crypto-business stock or ETP requests (`CRYPTO`). | B12. The corpora didn't cover the r8 classification boundaries. |
| 13 | PRM-1 | `recommend.rank` renders each `constraints[]` code with a fixed explanation on a re-run and always restates every limit. `research.explain` never cites `priorPlan`'s `findingIds`. | A1, A3. The re-recommend LLM never saw why it was rejected; citing an earlier turn's findings fails REV-4 with no retry. |
| 14 | CON-7, CON-3, REV-1, REV-5, TST-5, TST-6 | Added a 4 s review LLM call timeout (three calls fit the 15 s review timeout), and `liveSmoke` reports review latency. A content-check timeout is `CONTENT_POLICY`, a rewrite timeout `REWRITE_FAILED`, and a Review agent timeout `AGENT_UNAVAILABLE`. CON-3 `output` is required on approval; `APPROVED_WITH_CHANGES` means the rewrite ran. The turn-limit check runs after request validation. Clarified "schema-invalid response". | A4–A7, C2. Each left an outcome or a required test's expected result undefined. |
| 15 | TST-2, TST-5 | The stub supports `delayMs` and `throw`, and ordinals count per scenario and template. Clarified the under-18-in-query test. | C1, C11, A8. Timeout, budget and DELETE cases couldn't be scripted, and concurrent calls made ordinals nondeterministic. |
| 16 | §3.1, STK-5, WR-1, SEC-6, §3.3 Q4 and Q6, TST-1, §13 | Phase 0 names the application framework; the spike runs several agents on loopback ports. Phase 1 CI includes dependency scanning, preferring a scanner that needs no secret. Phase 3 builds `liveSmoke`. The Phase 4 self-check covers backticked names in the v1 docs only. WR-1 uses a word-boundary regex, accepts `js:` tests and checks `inspection:`/`doc:` files. Q4 recommends DynamoDB Local via Testcontainers; Q6 asks for endpoint, key and limits per source. `uiTest` runs on Chromium. Added §13 items. | C4–C10, C12. Cheap process fixes that remove predictable friction. |

**Not applied:**

- **A9** (replan that fails review keeps the overwritten slot while `lastApprovedPlan` is the older plan): the reviewer recommends no change; the behaviour is consistent.
- **B2, optional part** (adapters also drop findings in the `instruments` section): REV-4 is already a deterministic enforcement point, and one place to maintain the list is simpler.
- **C9, version facts** (exact Testcontainers, JaCoCo and Docker Engine versions): unverified and time-sensitive; the STK-5 spike and the pinned versions cover them.
- **C10, per-source facts** (free-tier sizes, FDIC API availability): left to the Phase 0 answer to Q6, which now asks for exactly this.
- **C6, A2A `Part` naming** (unsure): CON-4 already hedges for the pinned version.

## Appendix G: Changes from r7 to r8 (owner decisions)

The owner answered four §3.3 questions (Q3, Q8, Q9, Q12) on 2026-12-01. This revision applies those decisions throughout the spec. It is not a review round, so the review-round count stays at 6. Earlier appendices are history and still use the r7 names (`STOCK_PICK`, `NO_STOCK_PICKS`, `review.allowSingleIssuerExamples`, Java 26).

| # | Area | Change | Why |
|---|---|---|---|
| 1 | §3.3, §3.1 | §3.3 is now "Open questions — status". Q3, Q8, Q9 and Q12 are marked Resolved with the decision; the rest stay open with a default. Phase 0 asks only the open ones. | The owner decided them. |
| 2 | STK-1, STK-5, §3.3 Q3 | Java 25 (LTS). CI pins the exact Java 25 update release. The STK-5 spike checks LangChain4j, the A2A SDK, Mockito/ByteBuddy and the coverage tool on Java 25. | Q3 decision. The library-support check moved from the open question into the spike. |
| 3 | §3.3 Q8, SEC-1 | Demo only. REG-1 unchanged. Per-IP limits stay a seam. | Q8 decision. |
| 4 | REG-3, §1.1, §1.2, glossary | Individual stocks are allowed. Each stock is its own *single-stock allocation*; a category never lists a stock as an example instrument. Other single-issuer instruments (such as corporate bonds) stay out. Positions are percentages and dollar amounts, never share counts. Added a §1.2 note that this raises regulatory exposure and is acceptable only because v1 is demo-only. Added glossary entries for single-stock allocation and allocation limits. | Q9 decision. One stock per allocation is the simplest model in which a stock's share of the plan is its `pct`, so the Q12 limits can be computed from findings. An example instrument inside a category has no percentage of its own. Share counts depend on live prices. |
| 5 | GRD-0, ORC-8, CON-8, glossary | Removed the `STOCK_PICK` intent, its ORC-8 row and its mentions in the ELIGIBILITY and CLARIFYING rows. Removed the `NO_STOCK_PICKS` constraint; `constraints[]` now holds only a rejection `reasonCode`. A stock request is classified `ADVISORY`. | Stock requests now go through the normal advisory pipeline (eligibility, clarification, review), so the separate path is dead. |
| 6 | PRM-1 | Removed the fixed diversification template. `research.explain` never recommends a specific instrument (except restating a `priorPlan`). `recommend.rank` states the single-stock rules, the allocation limits and "percentages only". No template allows market-timing claims. | The diversification template served only `NO_STOCK_PICKS`. Without the "no instrument picks" rule, an educational answer to a declined or under-18 user could pick stocks and bypass REG-4. |
| 7 | REV-1 | Replaced the `NO_STOCK_PICKS` content rule and the deterministic "`EducationalAnswer` cites a single-issuer finding" rejection with two content-check cases: market timing (`REWRITE`) and instrument picks in an `EducationalAnswer` (`REJECT`, `CONTENT_POLICY`). | The owner asked to keep no market timing. The deterministic rejection would now wrongly block an explain follow-up about an approved plan that holds a stock, or a general "what is a stock?" answer. |
| 8 | REV-4, CON-3, §3.3 Q12 | `SINGLE_ISSUER` now checks the single-stock structure (equity only, one `instrumentId`, examples empty or only that stock). `CONCENTRATION` now enforces at most `review.maxSingleIssuerPct` (10%) per stock and `review.maxTotalSingleIssuerPct` by risk tolerance (10/20/30%). Single-stock allocations count toward the equity band. Added an allocation-limits table (resource `allocation-limits.yaml`) and new unit-test cases. Removed `review.allowSingleIssuerExamples` and `review.maxSingleInstrumentPct` (20%). | Q9 and Q12 decisions. Every limit is computed from cited findings and `pct`, never from an LLM label, consistent with the existing REV-4 rule. No new reason codes were needed. |
| 9 | CON-2, REC-4, PLN-1, ORC-5 | CON-2 states there is no share-count field and no single-stock flag (it is derived from findings). REC-4 and PLN-1 say "never a share count". The research status text mentions stocks. | Consistency with REG-3. |
| 10 | RES-6, GRD-1 | The `research.find` tool map includes `MarketDataTool`. GRD-1 lists individual stocks as in scope. | Without stock findings to cite, REV-4 would reject every single-stock allocation as `UNKNOWN_INSTRUMENT`. |
| 11 | TST-4, TST-5, §13 | Starter prompt 5 is now an advisory flow: eligibility, clarification, then a plan that may include stocks. Added TST-5 cases for a `CONCENTRATION` rejection and re-recommend, a market-timing rewrite, and an instrument pick rejected after a declined eligibility question. The §13 checklist names the allocation-limits resource. | Q9 and Q12 decisions. |

## Appendix F: Changes from r6 to r7

Review round #6 found no material issues: walking every ORC-8 row and global rule, the CON-6 events, the CON-7 arithmetic and the TST cases turned up no contradiction that would make an implementer build something meaningfully wrong, block them, or stop a required test from being written. Items 1–7 are smaller fixes that are cheap and clearly correct. No features or scope were added.

| # | Area | Change | Why |
|---|---|---|---|
| 1 | REV-5 | REV-6 runs again on a rewritten draft before REV-4 re-checks it. | A rewrite that changed percentages while keeping the old amounts still passed the amount-sum check, and a rewrite that dropped `assumptions` or `asOf` passed every check, breaking REG-6. |
| 2 | REV-4 | The derived `equitySharePct` check applies to `MULTI_ASSET` allocations only. | `FundDataTool` returns an equity share for every fund, so read literally the check rejected ordinary `EQUITY` and `FIXED_INCOME` fund allocations whose drafts (correctly, per CON-2) omit `equitySharePct`. |
| 3 | CON-2 | A draft plan may omit `asOf` and `amountUsd`, which REV-6 computes. | Same issue as Appendix E #5: a schema that required them would make REV-6 skip the draft and REV-4 reject it as `SCHEMA_INVALID`, while REC-4 forbids the LLM from producing amounts. |
| 4 | ORC-8 META, GRD-0 | `pendingSlot` is set only while resting in CLARIFYING. Code mapping of options applies only while resting in ELIGIBILITY or CLARIFYING. | Only G4 cleared `pendingSlot`, so after an approved answer or an abandoned clarification a stale slot reached the classifier and could map a message in ANSWERED as an option click. |
| 5 | GRD-0, ORC-2 | A comma-separated `existingAssets` answer also sets `intent=SLOT_ANSWER` in code. | ORC-2 mapped multi-select values in code, but GRD-0 set the intent only on an exact single-option match. |
| 6 | RES-6 | The deterministic tool map is keyed on fields the `StageRequest` carries. | It was called an "intent" map, but no GRD-0 intent reaches the Research Agent (CON-8). |
| 7 | TST-5 | Spelled out what each follow-up case asserts. | "An explain follow-up that reuses slots" can't be asserted: the educational pipeline gets an empty profile (CON-8). |

## Appendix E: Changes from r5 to r6

Review round #5 found material issues (items 1–2). Both are narrow fixes to rules that Appendix D changed. Items 3–13 are smaller fixes that are cheap and clearly correct. No features or scope were added.

| # | Area | Change | Why |
|---|---|---|---|
| 1 | ORC-8 G1, G3, G4, TST-5 | G1 no longer applies to the `GUARD` refusal row. G3 now also keeps `originalQuery` (and the new `originalIntent`) unchanged. Extended the TST-5 guard-refusal case to check this. | r5's G1 applied to *every* row from `GUARD`, including REFUSED. That contradicted G3 on the question counters, and read literally it replaced `originalQuery` with the refused message (for example an injection attempt), so the pipeline would later run on it once the user answered the re-sent question. |
| 2 | REG-3, REV-4 | `SINGLE_ISSUER` and `CONCENTRATION` now use all of an allocation's cited findings (the same set the asset-class check uses). Each example instrument must cite a finding for its own `instrumentId` (`UNKNOWN_INSTRUMENT`). Added two unit-test cases. | Appendix D #4 let allocations cite findings directly, but the single-issuer check still looked only at example instruments. An allocation "Company X shares — 20%" citing a single-issuer finding with no example instruments, or an instrument citing another instrument's finding, passed every check, so the REG-3 default wasn't enforced. |
| 3 | ORC-8 | Row precedence: the turn-limit and `GUARD` refusal rows always apply first; ELIGIBILITY/CLARIFYING rows then take precedence over the `GUARD` intent rows. | r5's precedence note, read literally, let an answer row handle a message that GRD-0 had labelled unsafe. |
| 4 | ORC-8 META, replan row | Added `originalIntent`, so a replan passes `priorPlan` when its pipeline starts after clarification turns. | Nothing remembered that the pending query was a replan once the session went through CLARIFYING. |
| 5 | CON-2, REV-4 | Drafts carry no `disclaimerVersion` or `disclaimers[]`; REV-4's schema check of a draft ignores them. | Review adds these after REV-4 (REV-2). A schema that required them (REG-2) would have rejected every draft. |
| 6 | REV-6, ORC-2 | REV-6 also sets `asOf` from the cited findings and copies `profile.assumptions` (defaults and declined slots) into `plan.assumptions`. It removes `amountUsd` when the amount is unknown. | REG-6 relied on the LLM copying assumptions and dates, which a stub-LLM test can't verify. |
| 7 | PRM-1 | An explain follow-up may restate the approved `priorPlan` but never proposes new allocations, percentages or amounts. | PRM-1's "general information only" contradicted the FOLLOW_UP_EXPLAIN row, which passes `priorPlan` so the answer can discuss it. New numbers would bypass REV-4. |
| 8 | ORC-8 G2 | G2 clears `lastApprovedOutput` as well as `lastApprovedPlan`, and also fires on an `UNDER_18` option click. | If G2's EXPLAINING failed, G4 rested in ANSWERED with the old plan as `lastApprovedOutput`, which an explain follow-up would pass back to a declined user. |
| 9 | GRD-0, ORC-2 | An exact match to a slot option also sets `intent=SLOT_ANSWER` in code, as eligibility options already did. | An option click misclassified as a new query would have abandoned clarification. |
| 10 | GRD-8 | Category findings without an `instrumentId` (such as a CD rate) set `fields.assetClass`. | REV-4 reads `assetClass` from them; without it every no-instrument allocation fails. |
| 11 | REV-4 | An `EducationalAnswer`'s cited `findingId`s must exist in the request's findings. | The `NO_STOCK_PICKS` single-issuer check (REV-1) can't evaluate a finding that isn't there. |
| 12 | CON-6 | Defined `question.index` and `max`. | They were undefined, especially for the eligibility question. |
| 13 | §9.2, ORC-8 | §9.2 rows now follow the ORC-2 asking order. The turn-limit row says "has already reached" the max. | The table order contradicted ORC-2. "Equals" didn't cover turn 52 and later. |

## Appendix D: Changes from r4 to r5

Review round #4 found material issues (items 1–8). Items 9–12 are smaller fixes.

| # | Area | Change | Why |
|---|---|---|---|
| 1 | ORC-8 G1 | G1 now anchors `originalQuery` only on rows whose *From* is `GUARD` (a new query), and resets `questionsThisQuery` there. Answer rows (from ELIGIBILITY or CLARIFYING, including Skip) never change it. Added a precedence note for the table. | Read literally, r4's G1 re-anchored the query to every slot answer or "just answer" message, which contradicted CON-8. Nothing reset the per-query question counter. |
| 2 | REG-3, §3.3 Q9, REV-4, CON-3, GRD-8 | Added `review.allowSingleIssuerExamples` (default `false`) and a REV-4 `SINGLE_ISSUER` check. Adapters always set `assetClass` and `singleIssuer` on instrument findings. | Nothing enforced the Q9 default (no individual stocks in plans). The concentration rule even implied that stocks were allowed. |
| 3 | CON-7, CON-5, ORC-1, ORC-8, TST-5 | Defined the turn limit: what counts as a turn, that the check runs before GRD-0 and Skip, and a table row. Added a Skip test case. | The turn limit was missing from the state machine. Skip bypasses GUARD, so it could have bypassed the limit. |
| 4 | CON-2, REC-3, REV-4 | Allocations cite `findingIds[]`. `assetClass` is read from all cited findings, and missing or conflicting values fail the check. | Allocations with no example instruments still let the LLM choose `assetClass`, so the equity-band bypass that Appendix C #3 meant to close was still open. "Taken from" and "disagrees" were ambiguous. |
| 5 | REV-1, REV-5, PRM-1 | REV-1 has two layers: denylists and one fail-closed LLM content check with its own template. The `NO_STOCK_PICKS` check is defined. | No prompt template or failure behaviour existed for detecting discriminatory content or stock picks, so REV-1 tests couldn't be scripted with TST-2. |
| 6 | PRV-4, TST-5 | DELETE cancels the running turn. Writes to `Sessions` are conditional, so a deleted session can't come back. Added a test. | A turn still running when the user pressed DELETE would re-create the session item, which breaks PRV-4. |
| 7 | CON-8, PRM-1 | The educational pipeline gets an empty profile. `research.explain` templates give general information only. | After an eligibility decline or under-18, the explain stage received the profile and a free-form prompt, which could produce tailored advice and defeat REG-4. |
| 8 | ORC-3 | Values extracted from any new `ADVISORY` or replan query overwrite earlier slot values. | Only replans could overwrite, so a second "I have $20,000…" query would have produced a plan for the old amount. |
| 9 | ORC-8, CON-8, REV-4, REV-6 | `REJECTED` handling now depends on the `retryOnReject` config, not the pipeline name. Any `reasonCode` can be a constraint. REV-4 checks run in order and the first failure sets the code. REV-6 skips schema-invalid drafts. | The table contradicted C-4 config. Reject reasons from REV-1 and REV-5 had no place in `constraints`. The injection test's expected code depended on check order. |
| 10 | ORC-8 G3, CON-6 | After a refusal while ELIGIBILITY or CLARIFYING is pending, the pending question is sent again. A turn runs to completion without a connected client. | The SSE buffer holds only the current turn, so after a guard refusal a reconnecting client lost the pending question. |
| 11 | ORC-8, ORC-2, GRD-0, REG-4 | `ELIGIBILITY_ANSWER` during CLARIFYING is handled as a slot answer, not a stop. Added `pendingSlotReasked`. Defaults aren't stored. Multi-select answers are mapped in code. G2 clears `lastApprovedPlan`. Code mapping of eligibility options is defined. REG-4 lists "new question instead of answering". | A stray "no" stopped clarification. Re-ask state had nowhere to live. Small gaps between REG-4 and ORC-8. |
| 12 | CON-5, DAT-3, CON-7, TST-5 | Defined the feedback body and merge behaviour. Added the rate limit to CON-7. `deadlineEpochMs` is capped by the budget. Tests may lower limits and use an injectable clock. | UI-5's three separate controls had no defined request. The turn-51 and 10-question tests would have hit the 10-per-minute rate limit. |

## Appendix C: Changes from r3 to r4

| # | Area | Change | Why |
|---|---|---|---|
| 1 | GRD-0 (b), ORC-2 | Added `eligibilityAnswer` (YES, NO or UNCLEAR) to the classifier output. Option clicks are now mapped in code. | Nothing set the confirmed or declined value that ORC-8 checks, so starter prompt 2 got stuck at eligibility. |
| 2 | REV-5, TST-5 | Only REV-1 content findings can trigger a rewrite. A REV-4 failure is rejected straight away. The injection test now scripts both recommendation attempts and checks the expected refusal. | It was unclear what triggered a rewrite, so the injection test could end in three different ways. |
| 3 | REV-4 | The concentration rule now applies only when an allocation has at least one example instrument. The Treasury and CD exemption is now a `singleIssuer=false` value set by `FixedIncomeTool`. Asset class and equity share are now read from the findings. | An empty-instruments CD allocation was being rejected (the r2 bug had come back), the exemption couldn't be computed, and the LLM could pass the equity-band check by mislabelling an allocation. |
| 4 | ORC-8, CON-8 | Added global rules G1–G4: query anchoring, under-18 from any source, and where the session rests after a refusal or failure. Added `priorPlan` and `lastApprovedPlan`. | `StageRequest.query` was undefined after clarification or a replan. The state after a failure was ambiguous. A second "why?" question lost the plan. |
| 5 | ORC-8, REG-4 | Under-18 now applies whenever slot extraction finds it, from any source. | "I'm 16 with $500…" in the query text would have produced a plan. |
| 6 | ORC-8 | Made the transition table complete. Added rows for out-of-place intents, follow-ups when there is no prior answer, and new questions asked during eligibility or clarification. | Some combinations of state and intent had no transition. |
| 7 | CON-5, ORC-1 | Skip is now an empty message that bypasses the guard. Its effect depends on the resting state. | A guard timeout could make the Skip button fail, and Skip in other states was undefined. |
| 8 | REG-2 | `kind` is required on plans only. Every answer must carry disclaimers. | The REG-2 test contradicted the `EducationalAnswer` contract. |
| 9 | CON-7, ORC-2 | Added a slot-extraction timeout and failure rules. | That LLM call had no timeout or failure path. |
| 10 | ORC-8, REV-1, PRM-1 | `STOCK_PICK` now passes `NO_STOCK_PICKS` to a fixed diversification template, and Review enforces it. | REG-3 had nothing enforcing it. |
| 11 | Minor | Fixed REV-6 percent arithmetic (÷100). Budget runs from RESEARCHING or EXPLAINING. Retry triggers made consistent. Length limit checked at REST, with a denylist-to-code mapping. TST-4 prompt 3 now matches ORC-2. Questions follow a fixed order. PRV-2 test uses sentinel values. Fixed `GRD-0 (b)` so it doesn't match the ID regex. Added session stop rule (d). Loopback allowed in C-3. Added `questionsAsked` for UI-5c. Added META counters. | Fixes the slips and ambiguities found in the r3 review. |

## Appendix B: Changes from r2 to r3

| # | Area | Change | Why |
|---|---|---|---|
| 1 | ORC-8, REG-4 | Replaced the linear chain with a transition table. Added resting states, eligibility branches, follow-up paths (explain and replan), and a new query arriving mid-clarification. REFUSED and FAILED now end the turn, not the session. | r2's state machine couldn't express multi-turn clarification, declined eligibility or follow-ups. It also contradicted "the session stays usable". |
| 2 | GRD-0 | Combined the safety and intent classifiers into one call that knows the conversation state. | Two separate taxonomies, and a classifier blind to state, would have refused ordinary clarification answers as off-topic. |
| 3 | CON-8, C-4, ORC-6 | Added a single stage envelope. Pipelines (advisory and educational) and `retryOnReject` are now set in config. | Review never received the findings that REV-4 checks against. "Add a stage with config only" had no common contract. |
| 4 | CON-7 | Shortened the timeouts so the reject path (115 s) fits the 120 s budget. Defined what the budget covers, the retry triggers and the remaining-budget check. | In r2 the reject path alone took 145 s, more than the 120 s budget. |
| 5 | CON-2, REV-4, §3.3 Q12 | Added an `assetClass` enum (with no crypto value) and `equitySharePct`. Defined the single-issuer concentration rule and its exemptions. Added default equity bands as an owner question. | r2 couldn't compute the REV-4 checks from its contract, and would have rejected normal conservative plans that hold CDs or Treasuries. |
| 6 | GRD-2, §1.3 | Decline all crypto topics, including definitions. | r2 allowed crypto definitions, but its denylist, classifier and output check all blocked them. Declining everything is simplest and matches r1's intent. |
| 7 | TST-2, GRD tests, TST-5 | Stub scripts are keyed by template and ordinal or by regex. Offline tests now test plumbing; labelling accuracy is measured in liveSmoke. The injection test now simulates a successful injection. | r2's stub couldn't script multi-turn flows, and its injection test passed trivially. |
| 8 | CON-5, CON-6 | Separated HTTP errors from SSE outcomes. Listed every refusal, error and `reasonCode`. Added `turnId`, event IDs, `Last-Event-ID` replay, question `kind` and `options`. | r2 reported guardrail outcomes in two places, didn't link events to turns, and lost events sent before the client subscribed. |
| 9 | ORC-2, ORC-3 | Added extraction from the query text, re-ask rules and slot status (`UNASKED`, `FILLED`, `DECLINED`). | The 10-question cap couldn't be reached with only 8 slots. "Newly relevant" was undefined. TST-4 relied on extraction that the spec never stated. |
| 10 | CON-1 | All fields optional. Enum values are now valid Java identifiers, and every enum has its values listed. | r2 made the optional slots effectively required and left two enums empty. |
| 11 | TST-1, TST-3 | Added a `uiTest` tier with three browser tests. | Browser tests fit no r2 tier. |
| 12 | RES-6, SEC-1, ORC-2/GRD-7 | Cut tool routing to deterministic only. Cut rate limiting to per-session only. Made question wording fixed text. | Scope cuts for a demo. Removes code that can't be tested here (C-1) and two LLM calls per question. |
| 13 | Minor | `dev-local` logging is now an explicit exception to C-6. The spec is committed to the repo and in-scope IDs are defined. DELETE covers both tables. Dropped the unused `TURN#` items. Added the turn-51 refusal. REV-6 now runs before REV-4. `exampleInstruments` may be empty. Phase 4 uses a self-check. A path/cookie mismatch returns 403. Generalised the A2A part name. LocalStack token fallback. | Fixes contradictions and gaps found in the r2 review. |

## Appendix A: Changes from r1 to r2

| # | Area | Change | Why |
|---|---|---|---|
| 1 | §1.2, §1.3 | Added REG-1 to REG-6 and non-goals | "Personalized plan with specific instruments and amounts for anonymous users" is likely regulated advice. Disclaimers alone don't cover it. |
| 2 | §7.6 | Added GRD-0 (deterministic checks, then an LLM classifier; fail closed), GRD-7 and GRD-8. Set the scope of GRD-1 and GRD-2. | The guardrails were unspecified. Indirect injection through tool content wasn't covered. |
| 3 | §7.5 | Added REV-4 to REV-6 | Review didn't check suitability, arithmetic or invented tickers. |
| 4 | §6 | Added contracts CON-1 to CON-7 | Each module would otherwise invent its own payloads. |
| 5 | §7.2 | Added the ORC-8 state machine. ORC-2 became slot-filling with testable stop rules. ORC-6 became testable. | "Enough information" and "degrade gracefully" couldn't be tested. |
| 6 | §3.2 | Added working rules WR-1 to WR-8. C-5 became WR-5. | "Done" couldn't be proven, and phases 1–5 had no checkpoints. |
| 7 | §7.3 | Added RES-5 (permitted sources) and tool-routing modes | Scraping Yahoo and the fund sites breaks their terms. Gemma's tool calling is unreliable. |
| 8 | §4.1 | Added STK-1 to STK-7: the Java version is an open question, A2A versions are pinned, there's a feasibility spike, and DynamoDB is the application database | Java 26 is non-LTS. The A2A SDK and well-known path differ by version. "DynamoDB only, forever" conflicted with 2.0. |
| 9 | §8 | Added SEC-1 to SEC-6 and PRV-1 to PRV-5 | No rate limiting, no authentication between agents, and feedback stored with no TTL. |
| 10 | C-4 | Discovery by skill ID, with the pipeline set in config | The hard-coded pipeline in ORC-4 contradicted C-4. |
| 11 | §12 | Added TST-1 to TST-6 | It was unclear whether C-3 allowed Docker, the UI had no tests, and the starter prompts had no expected outcomes. |
| 12 | Throughout | Gave IDs to the remaining normative statements. Added a glossary and checklist entries. | Every requirement is now traceable. |

**Open for the owner (§3.3):** Q3 (Java version), Q8 (deployment), Q9 (individual stocks) and Q12 (equity bands) change r1's intent. I picked conservative defaults, but you make the call.

*Source: revised from `InvestmentAdvisor-spec-r8.md` (r8) after deep review round #7 by three independent reviewers (2026-12-01); see Appendix H. r8 applied the owner's decisions on §3.3 Q3, Q8, Q9 and Q12 to r7. History: `InvestmentAdvisor-spec-r7.md` (r7), `InvestmentAdvisor-spec-r6.md` (r6), `InvestmentAdvisor-spec-r5.md` (r5), `InvestmentAdvisor-spec-r4.md` (r4), `InvestmentAdvisor-spec-r3.md` (r3), `InvestmentAdvisor-spec-r2.md` (r2), `InvestmentAdvisor-spec.md` (r1).*
