package it.unict.isd.solar.security;

/**
 * Role of the Role-Based Access Control pattern (slide L3). Each role includes the rights of the roles before it
 * (user ⊂ analyst ⊂ admin), so the order of the constants is the hierarchy.
 */
public enum Role {

    /** Sees the aggregated analyses and the suggestions. */
    USER,

    /** Also sees the single readings, the analysis by weather and the blockchain verification. */
    ANALYST,

    /** Also inserts, corrects and restores the readings. */
    ADMIN;

    /** Whether this role has at least the rights of {@code required}. */
    public boolean includes(Role required) {
        return compareTo(required) >= 0;
    }
}
