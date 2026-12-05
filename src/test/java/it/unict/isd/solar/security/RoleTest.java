package it.unict.isd.solar.security;

import static it.unict.isd.solar.security.Permission.READ_AGGREGATES;
import static it.unict.isd.solar.security.Permission.READ_READINGS;
import static it.unict.isd.solar.security.Permission.READ_WEATHER_ANALYSIS;
import static it.unict.isd.solar.security.Permission.VERIFY_ANCHORS;
import static it.unict.isd.solar.security.Permission.WRITE_READINGS;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The roles grant exactly the permissions of the table in docs/progetto.md, section 1.5. */
class RoleTest {

    @Test
    void userReadsOnlyTheAggregates() {
        assertThat(Role.USER.permissions()).containsExactly(READ_AGGREGATES);
    }

    @Test
    void analystAlsoReadsDetailsWeatherAndAnchors() {
        assertThat(Role.ANALYST.permissions())
                .containsExactly(READ_AGGREGATES, READ_WEATHER_ANALYSIS, READ_READINGS, VERIFY_ANCHORS);
    }

    @Test
    void adminHasEveryPermission() {
        assertThat(Role.ADMIN.permissions()).containsExactly(Permission.values());
    }

    @Test
    void eachRoleIncludesTheOneBelow() {
        assertThat(Role.ANALYST.permissions()).containsAll(Role.USER.permissions());
        assertThat(Role.ADMIN.permissions()).containsAll(Role.ANALYST.permissions());
        assertThat(Role.USER.hasPermission(WRITE_READINGS)).isFalse();
        assertThat(Role.ADMIN.hasPermission(WRITE_READINGS)).isTrue();
    }
}
