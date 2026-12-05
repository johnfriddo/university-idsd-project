package it.unict.isd.solar.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;

/**
 * Precomputed overall results of one period: totals, daily average and the suggestions that need a single
 * value (best month, comparison with the same month of the previous year).
 */
@Entity
@Table(name = "period_summary")
public class PeriodSummary {

    @Id
    private String periodId;

    @Enumerated(EnumType.STRING)
    private PeriodType periodType;

    private LocalDate fromDate;

    private LocalDate toDate;

    private long totalEnergyWh;

    private int daysWithData;

    private double averageDailyEnergyWh;

    /** For a year or the whole dataset: the month with the highest production, as {@code 2019-06}. */
    private String bestMonth;

    private Long bestMonthEnergyWh;

    /** For a month: the total of the same month of the previous year, if it has data. */
    private Long previousYearEnergyWh;

    /** For a month: the change from the same month of the previous year, in percent. */
    private Double changePercent;

    protected PeriodSummary() {
    }

    public PeriodSummary(Period period, long totalEnergyWh, int daysWithData) {
        this.periodId = period.id();
        this.periodType = period.type();
        this.fromDate = period.from();
        this.toDate = period.to();
        this.totalEnergyWh = totalEnergyWh;
        this.daysWithData = daysWithData;
        this.averageDailyEnergyWh = daysWithData == 0 ? 0 : (double) totalEnergyWh / daysWithData;
    }

    public void setBestMonth(YearMonth month, long energyWh) {
        this.bestMonth = month.toString();
        this.bestMonthEnergyWh = energyWh;
    }

    /**
     * Records the comparison with the same month of the previous year. The change is not defined when the
     * previous total is zero.
     */
    public void setPreviousYear(long previousEnergyWh) {
        this.previousYearEnergyWh = previousEnergyWh;
        this.changePercent = previousEnergyWh == 0
                ? null
                : (totalEnergyWh - previousEnergyWh) * 100.0 / previousEnergyWh;
    }

    public Period getPeriod() {
        return new Period(periodId, periodType, fromDate, toDate);
    }

    public String getPeriodId() {
        return periodId;
    }

    public PeriodType getPeriodType() {
        return periodType;
    }

    public long getTotalEnergyWh() {
        return totalEnergyWh;
    }

    public int getDaysWithData() {
        return daysWithData;
    }

    /** Total energy divided by the days with data, so missing days do not count as zero. */
    public double getAverageDailyEnergyWh() {
        return averageDailyEnergyWh;
    }

    public Optional<YearMonth> getBestMonth() {
        return Optional.ofNullable(bestMonth).map(YearMonth::parse);
    }

    public Optional<Long> getBestMonthEnergyWh() {
        return Optional.ofNullable(bestMonthEnergyWh);
    }

    public Optional<Long> getPreviousYearEnergyWh() {
        return Optional.ofNullable(previousYearEnergyWh);
    }

    public Optional<Double> getChangePercent() {
        return Optional.ofNullable(changePercent);
    }

    @Override
    public String toString() {
        return "PeriodSummary[" + periodId + ", totalEnergyWh=" + totalEnergyWh + ", daysWithData="
                + daysWithData + "]";
    }
}
