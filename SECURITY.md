# Security policy

InvestmentAdvisor is a **demonstration system** (REG-1). It must not be deployed to a publicly reachable host.

## Reporting a vulnerability

Please do **not** open a public issue. Use GitHub's private vulnerability reporting instead
(*Security → Report a vulnerability* on this repository). You should get an acknowledgement within 3 working days.

## Handling data

* The system never asks for names, contact details, SSNs, account numbers or employer (REG-5).
* Tests, fixtures, docs and examples use synthetic profiles only (WR-7).
* Secrets come only from environment variables; `.env` is git-ignored (SEC-6).
* LLM request and response text is never logged outside the `dev-local` profile (PRV-2).
* The guardrail prompts and denylists are public in this repository. The guardrails are layered and fail closed,
  so they do not rely on keeping them secret (GRD-0).
