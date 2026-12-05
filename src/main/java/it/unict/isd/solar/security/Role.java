package it.unict.isd.solar.security;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Role of the Role-Based Access Control pattern (slide L3). Each role grants the permissions needed by its job
 * (need-to-know) and includes those of the role below it: user ⊂ analyst ⊂ admin.
 *
 * <p>This enum is the only place that associates roles and permissions: it plays the SetOfAuthorizationRules of
 * the Reference Monitor (slide L2). The rest of the code checks permissions, never roles, so changing the rights
 * of a role means changing only this table.
 */
public enum Role {

    /** Sees the aggregated data and the suggestions. */
    USER(null, Permission.READ_AGGREGATES),

    /** Also sees the single readings, the weather analysis and the blockchain verification. */
    ANALYST(USER, Permission.READ_WEATHER_ANALYSIS, Permission.READ_READINGS, Permission.VERIFY_ANCHORS),

    /** Also inserts and corrects the readings. */
    ADMIN(ANALYST, Permission.WRITE_READINGS);

    private final Set<Permission> permissions;

    Role(Role includedRole, Permission... ownPermissions) {
        EnumSet<Permission> all = EnumSet.noneOf(Permission.class);
        if (includedRole != null) {
            all.addAll(includedRole.permissions);
        }
        all.addAll(Set.of(ownPermissions));
        this.permissions = Collections.unmodifiableSet(all);
    }

    public boolean hasPermission(Permission permission) {
        return permissions.contains(permission);
    }

    /** All the permissions of the role, in the order of {@link Permission}. */
    public Set<Permission> permissions() {
        return permissions;
    }
}
