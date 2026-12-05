package it.unict.isd.solar.security;

/**
 * Permission of the Role-Based Access Control pattern (slide L3): a kind of access to a protected object. The
 * protected objects are the resources exposed by the methods of the Remote Facade (docs/progetto.md, 1.4).
 */
public enum Permission {

    /** Read the precomputed analyses of production and radiation, and the suggestions. */
    READ_AGGREGATES,

    /** Read the analysis of production by weather condition. */
    READ_WEATHER_ANALYSIS,

    /** Read the single readings and their correction history. */
    READ_READINGS,

    /** Read and verify the anchors of the days on the blockchain. */
    VERIFY_ANCHORS,

    /** Insert, correct and undo the correction of a reading. */
    WRITE_READINGS
}
