# Assumptions (WR-4)

Where the spec does not settle something, the implementation takes the more conservative, privacy-preserving option and
records it here with the related requirement ID.

| ID | ReqID | Assumption | Why |
|---|---|---|---|
| A-1 | STK-4 | Every process runs on Spring Boot 4.1 (Spring MVC, virtual threads). A2A JSON-RPC and the Agent Card are served by a thin controller in `a2a-core` that wraps a2a-java-sdk 1.5.1.Final, not by the SDK's own reference server. | One web stack for the orchestrator and the agents; only `a2a-core` touches the SDK, so an SDK upgrade touches one module. |
| A-2 | SEC-2 | The service token is a static bearer token per agent, read from the environment and compared in constant time. The Agent Card declares an HTTP bearer `securityScheme`. | Simplest scheme that meets SEC-2 for a demo on an internal network. |
| A-3 | SEC-3 | CSRF protection uses the double-submit pattern: a `SameSite=Strict` CSRF cookie plus a matching request header on every state-changing request. | No server-side token store; works with anonymous sessions. |
| A-4 | CON-6 | The SSE replay buffer holds only the current turn's events, is stored in the `Sessions` item and is capped in size. | CON-6 needs replay of the current turn only; a cap keeps the item bounded. |
| A-5 | PRV-1 | Feedback free text is scrubbed with regular expressions for email addresses, phone numbers, SSN-like patterns and runs of 9 or more digits, each replaced with `[redacted]`. | Errs towards removing data; may over-redact numbers in feedback. |
