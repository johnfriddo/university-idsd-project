package it.unict.isd.solar.domain;

/** The rankings stored for every period. */
public enum RankingKind {
    /** Days with the highest energy production. */
    PRODUCTION_DAY,
    /** Hours with the highest energy production. */
    PRODUCTION_HOUR,
    /** Days with the highest solar radiation. */
    RADIATION_DAY,
    /** Hours with the highest solar radiation. */
    RADIATION_HOUR;

    /** Whether the entries of this ranking are whole days rather than single hours. */
    public boolean isDaily() {
        return this == PRODUCTION_DAY || this == RADIATION_DAY;
    }
}
