package it.unict.isd.solar.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.YearMonth;

/** Precomputed totals of one month with data. */
@Entity
@Table(name = "monthly_production")
public class MonthlyProduction {

    /** The month, as {@code 2019-06}. */
    @Id
    private String yearMonth;

    /** First day of the month, used to select the months of a period. */
    private LocalDate firstDay;

    private long totalEnergyWh;

    private int daysWithData;

    private double averageDailyEnergyWh;

    protected MonthlyProduction() {
    }

    public MonthlyProduction(YearMonth month, long totalEnergyWh, int daysWithData) {
        this.yearMonth = month.toString();
        this.firstDay = month.atDay(1);
        this.totalEnergyWh = totalEnergyWh;
        this.daysWithData = daysWithData;
        this.averageDailyEnergyWh = (double) totalEnergyWh / daysWithData;
    }

    public YearMonth getMonth() {
        return YearMonth.parse(yearMonth);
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

    @Override
    public String toString() {
        return "MonthlyProduction[" + yearMonth + ", totalEnergyWh=" + totalEnergyWh + ", daysWithData="
                + daysWithData + "]";
    }
}
