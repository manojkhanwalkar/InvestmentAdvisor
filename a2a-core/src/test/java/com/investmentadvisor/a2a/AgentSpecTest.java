package com.investmentadvisor.a2a;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("REQ-CON-4")
class AgentSpecTest {

    private static final AgentSpec.Skill FIND = new AgentSpec.Skill("research.find", "Find", "Finds things");

    @Test
    void keepsAnImmutableCopyOfItsSkillsAndKnowsThem() {
        var skills = new ArrayList<>(List.of(FIND));
        var spec = new AgentSpec("research", "Research agent", "0.1.0", skills);
        skills.clear();
        assertThat(spec.skills()).containsExactly(FIND);
        assertThat(spec.hasSkill("research.find")).isTrue();
        assertThat(spec.hasSkill("other")).isFalse();
        assertThatThrownBy(() -> spec.skills().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rejectsAnIncompleteSpec() {
        assertThatThrownBy(() -> new AgentSpec(" ", "d", "1", List.of(FIND))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentSpec("n", null, "1", List.of(FIND))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AgentSpec("n", "d", "", List.of(FIND))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentSpec("n", "d", "1", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentSpec("n", "d", "1", List.of(FIND, FIND)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentSpec.Skill("", "n", "d")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentSpec.Skill("id", "n", null)).isInstanceOf(NullPointerException.class);
    }
}
