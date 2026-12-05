package com.investmentadvisor.a2a;

import java.net.URI;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The orchestrator's table of agent base URLs by skill id (SEC-5). It only knows configured URLs, never one taken
 * from a request, and refuses at construction any URL that is not http(s) or whose host is not on the allowlist,
 * so a mistyped or hostile configuration cannot send service tokens to an unexpected host.
 */
public final class AgentRegistry {

    private final Map<String, URI> urlBySkill;

    /**
     * Validates and stores the configured URLs.
     *
     * @param urlBySkill   skill id to agent base URL
     * @param allowedHosts the hosts agents may live on (case-insensitive), e.g. {@code localhost}
     * @throws IllegalArgumentException for a URL that is malformed, has user info, is not http or https, or has a
     *                                  host outside the allowlist
     */
    public AgentRegistry(Map<String, String> urlBySkill, Set<String> allowedHosts) {
        Set<String> hosts = allowedHosts.stream().map(h -> h.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, URI> checked = new HashMap<>();
        urlBySkill.forEach((skill, url) -> checked.put(skill, validate(skill, url, hosts)));
        this.urlBySkill = Map.copyOf(checked);
    }

    /** The base URL for a skill; throws {@link IllegalArgumentException} for a skill nobody serves. */
    public URI urlFor(String skillId) {
        URI uri = urlBySkill.get(skillId);
        if (uri == null) {
            throw new IllegalArgumentException("no agent configured for skill " + skillId);
        }
        return uri;
    }

    private static URI validate(String skill, String url, Set<String> hosts) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("agent URL for " + skill + " is malformed", e);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new IllegalArgumentException("agent URL for " + skill + " must be http or https");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("agent URL for " + skill + " must not carry user info");
        }
        if (uri.getHost() == null || !hosts.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("agent host for " + skill + " is not on the allowlist");
        }
        return uri;
    }
}
