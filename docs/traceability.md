# Traceability matrix (WR-1)

Every in-scope requirement ID in `docs/spec/` has one row. *Verification* is a Java test (`FQN#method`), a JS test
(`js: <path>#<test name>`), `inspection: <file>` or `doc: <file>`; several are separated by `;`.
`scripts/trace_check.py` checks this file in CI. Rows stay `planned` until their component is built (Phase 2).

| ReqID | Implementation (class/file) | Verification | Status |
|---|---|---|---|
| REG-1 |  |  | planned |
| REG-2 |  |  | planned |
| REG-3 |  |  | planned |
| REG-4 |  |  | planned |
| REG-5 |  |  | planned |
| REG-6 |  |  | planned |
| STK-1 |  |  | planned |
| STK-2 |  |  | planned |
| STK-3 |  |  | planned |
| STK-4 | a2a-core: `A2aServerSupport`, `A2aJsonRpcController`, `StageClient`, `StageHandler` (the only module that uses the SDK; versions managed in the parent pom) | com.investmentadvisor.e2e.A2aRoundTripE2eTest#eachAgentServesItsCardWithSkillsAndABearerSecurityScheme; com.investmentadvisor.a2a.StageAgentExecutorTest#passesTheRequestMapToTheHandlerAndRepliesWithItsAnswerAsADataPart | partial |
| STK-5 | a2a-core; spike tests in e2e-tests, llm-client, orchestrator and a2a-core | com.investmentadvisor.e2e.A2aRoundTripE2eTest#aStageRequestRoundTripsAsAStructuredDataPartToEachAgent; com.investmentadvisor.llm.StubChatModelJsonTest#parsesTheStructuredReplyIntoARecord; com.investmentadvisor.orchestrator.DynamoDbLocalTtlTest#anItemWithATtlAttributeRoundTrips; com.investmentadvisor.a2a.StageAgentExecutorTest#passesTheRequestMapToTheHandlerAndRepliesWithItsAnswerAsADataPart; com.investmentadvisor.e2e.A2aRoundTripE2eTest#theAgentsRunOnSeparateLoopbackPorts | partial |
| STK-6 |  |  | planned |
| STK-7 |  |  | planned |
| C-1 |  |  | planned |
| C-2 |  |  | planned |
| C-3 | parent `pom.xml` test tiers (`test.excludedGroups`); e2e stub agents on loopback | com.investmentadvisor.e2e.A2aRoundTripE2eTest#theAgentsRunOnSeparateLoopbackPorts | partial |
| C-4 |  |  | planned |
| C-6 |  |  | planned |
| ARC-1 |  |  | planned |
| ARC-2 |  |  | planned |
| ARC-3 |  |  | planned |
| CON-1 |  |  | planned |
| CON-2 |  |  | planned |
| CON-3 |  |  | planned |
| CON-4 | a2a-core: `A2aServerSupport#agentCard`, `StageClient`, `StageAgentExecutor` | com.investmentadvisor.e2e.A2aRoundTripE2eTest#aStageRequestRoundTripsAsAStructuredDataPartToEachAgent; com.investmentadvisor.e2e.A2aRoundTripE2eTest#eachAgentServesItsCardWithSkillsAndABearerSecurityScheme; com.investmentadvisor.a2a.AgentSpecTest#keepsAnImmutableCopyOfItsSkillsAndKnowsThem; com.investmentadvisor.e2e.A2aHardeningE2eTest#numbersKeepTheirTypeAndValueBothWays | partial |
| CON-5 |  |  | planned |
| CON-6 |  |  | planned |
| CON-7 | a2a-core: `StageClient` (timeouts, no retries), `A2aRuntime` (per-call queue cleanup) | com.investmentadvisor.e2e.A2aRoundTripE2eTest#aSlowAgentEndsInAStageTimeoutAfterTheClientTimeout; com.investmentadvisor.e2e.A2aHardeningE2eTest#noEventQueueIsLeftBehindAfterSuccessErrorsAndAbandonedCalls; com.investmentadvisor.a2a.TrackingQueueManagerTest#closesExactlyTheQueuesTheCurrentCallCreatedAndCountsOnlyOpenOnes | partial |
| CON-8 |  |  | planned |
| UI-1 |  |  | planned |
| UI-2 |  |  | planned |
| UI-3 |  |  | planned |
| UI-4 |  |  | planned |
| UI-5 |  |  | planned |
| UI-5a |  |  | planned |
| UI-5b |  |  | planned |
| UI-5c |  |  | planned |
| UI-6 |  |  | planned |
| ORC-1 |  |  | planned |
| ORC-2 |  |  | planned |
| ORC-3 |  |  | planned |
| ORC-4 |  |  | planned |
| ORC-5 |  |  | planned |
| ORC-6 |  |  | planned |
| ORC-7 |  |  | planned |
| ORC-8 |  |  | planned |
| RES-1 |  |  | planned |
| RES-2 |  |  | planned |
| RES-3 |  |  | planned |
| RES-4 |  |  | planned |
| RES-5 |  |  | planned |
| RES-6 |  |  | planned |
| REC-1 |  |  | planned |
| REC-2 |  |  | planned |
| REC-3 |  |  | planned |
| REC-4 |  |  | planned |
| REV-1 |  |  | planned |
| REV-2 |  |  | planned |
| REV-3 |  |  | planned |
| REV-4 |  |  | planned |
| REV-5 |  |  | planned |
| REV-6 |  |  | planned |
| GRD-0 |  |  | planned |
| GRD-1 |  |  | planned |
| GRD-2 |  |  | planned |
| GRD-3 |  |  | planned |
| GRD-4 |  |  | planned |
| GRD-5 |  |  | planned |
| GRD-6 |  |  | planned |
| GRD-7 |  |  | planned |
| GRD-8 |  |  | planned |
| SEC-1 |  |  | planned |
| SEC-2 | a2a-core: `ServiceTokenFilter`, `RequestSizeLimitFilter`, `A2aServerSupport` | com.investmentadvisor.e2e.A2aRoundTripE2eTest#aDirectCallWithoutATokenOrWithTheWrongTokenGets401; com.investmentadvisor.a2a.ServiceTokenFilterTest#rejectsAMissingOrWrongTokenWithABareUnauthorized; com.investmentadvisor.a2a.ServiceTokenFilterTest#failsClosedWhenNoTokenIsConfigured; com.investmentadvisor.a2a.RequestSizeLimitFilterTest#refusesAnOversizedBodyWith413WithoutRunningTheApplication; com.investmentadvisor.e2e.A2aHardeningE2eTest#theRateLimitAnswers429WithRetryAfter; com.investmentadvisor.e2e.A2aHardeningE2eTest#theConcurrencyCapAnswers503WithRetryAfterWhileACallIsInFlight | partial |
| SEC-3 |  |  | planned |
| SEC-4 |  |  | planned |
| SEC-5 | a2a-core: `AgentRegistry` | com.investmentadvisor.a2a.AgentRegistryTest#rejectsAnyOtherUrlAtConstruction; com.investmentadvisor.a2a.AgentRegistryTest#servesConfiguredUrlsOnAllowedHosts | partial |
| SEC-6 |  |  | planned |
| PRV-1 |  |  | planned |
| PRV-2 | a2a-core: `StageClient`, `StageAgentExecutor`, `A2aJsonRpcController` log skill id, outcome and duration only | com.investmentadvisor.e2e.A2aHardeningE2eTest#noPayloadTextIsLoggedByEitherSide | partial |
| PRV-3 |  |  | planned |
| PRV-4 |  |  | planned |
| PRV-5 |  |  | planned |
| PRM-1 |  |  | planned |
| PRM-2 |  |  | planned |
| PLN-1 |  |  | planned |
| PLN-2 |  |  | planned |
| DAT-1 | (spike only) orchestrator test writes `pk`, `sk`, `schemaVersion`, `ttl` | com.investmentadvisor.orchestrator.DynamoDbLocalTtlTest#anItemWithATtlAttributeRoundTrips | partial |
| DAT-2 |  |  | planned |
| DAT-3 |  |  | planned |
| DAT-4 | (spike only) orchestrator test writes a numeric `ttl` and reads it back; no waiting for expiry | com.investmentadvisor.orchestrator.DynamoDbLocalTtlTest#anItemWithATtlAttributeRoundTrips | partial |
| DAT-5 |  |  | planned |
| TST-1 |  |  | planned |
| TST-2 | (spike only) stub `ChatModel` in the llm-client test | com.investmentadvisor.llm.StubChatModelJsonTest#parsesTheStructuredReplyIntoARecord; com.investmentadvisor.e2e.A2aRoundTripE2eTest#aSlowAgentEndsInAStageTimeoutAfterTheClientTimeout | partial |
| TST-3 |  |  | planned |
| TST-4 |  |  | planned |
| TST-5 |  |  | planned |
| TST-6 |  |  | planned |
| V2-1 |  |  | planned |
| V2-2 |  |  | planned |
| V2-3 |  |  | planned |
| V2-4 |  |  | planned |
| V2-5 |  |  | planned |
| V2-6 |  |  | planned |
| V2-7 |  |  | planned |
