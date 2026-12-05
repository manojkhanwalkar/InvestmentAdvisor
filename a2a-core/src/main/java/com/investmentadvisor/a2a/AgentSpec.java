package com.investmentadvisor.a2a;

import java.util.List;
import java.util.Objects;

/**
 * Describes an agent for its Agent Card (CON-4): who it is and which skills it serves.
 *
 * @param name        the display name
 * @param description what the agent does
 * @param version     the agent's version string
 * @param skills      the skills it serves; at least one, ids unique
 */
public record AgentSpec(String name, String description, String version, List<Skill> skills) {

    /** One skill the agent serves, e.g. {@code research.find}. */
    public record Skill(String id, String name, String description) {

        /** Rejects a blank id or name, because the skill id is the routing key. */
        public Skill {
            requireText(id, "skill id");
            requireText(name, "skill name");
            Objects.requireNonNull(description, "skill description");
        }
    }

    /** Validates the spec and takes an immutable copy of the skills, so a card cannot change after startup. */
    public AgentSpec {
        requireText(name, "name");
        Objects.requireNonNull(description, "description");
        requireText(version, "version");
        skills = List.copyOf(skills);
        if (skills.isEmpty()) {
            throw new IllegalArgumentException("an agent needs at least one skill");
        }
        if (skills.stream().map(Skill::id).distinct().count() != skills.size()) {
            throw new IllegalArgumentException("skill ids must be unique");
        }
    }

    /** Whether the agent declares a skill with this id. */
    public boolean hasSkill(String skillId) {
        return skills.stream().anyMatch(skill -> skill.id().equals(skillId));
    }

    private static void requireText(String value, String what) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(what + " must not be blank");
        }
    }
}
