package com.investmentadvisor.a2a;

import java.util.Map;

/**
 * What an agent implements: one structured JSON request in, one structured JSON response out.
 *
 * <p>The A2A SDK stays behind {@code a2a-core} (STK-4), so agent code never sees SDK types. The typed contract
 * records (StageRequest, StageResponse) arrive with the contracts module; until then the payloads are plain maps.
 */
@FunctionalInterface
public interface StageHandler {

    /**
     * Handles one stage call.
     *
     * @param skillId the skill the caller asked for; always one the agent's {@link AgentSpec} declares
     * @param request the request payload carried in the message's data part
     * @return the response payload, sent back as a data part; never {@code null}
     */
    Map<String, Object> handle(String skillId, Map<String, Object> request);
}
