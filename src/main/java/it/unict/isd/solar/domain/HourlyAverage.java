package it.unict.isd.solar.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * Precomputed average production of one hour of the day (0-23) in a period: the energy produced in that hour,
 * averaged over the days of the period that have readings in that hour.
 */
@Entity
@Table(name = "hourly_average", indexes = @Index(columnList = "periodId"))
public class HourlyAverage {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    private String periodId;

    private int hourOfDay;

    private double averageEnergyWh;

    private int daysWithData;

    protected HourlyAverage() {
    }

    public HourlyAverage(String periodId, int hourOfDay, double averageEnergyWh, int daysWithData) {
        this.periodId = periodId;
        this.hourOfDay = hourOfDay;
        this.averageEnergyWh = averageEnergyWh;
        this.daysWithData = daysWithData;
    }

    public String getPeriodId() {
        return periodId;
    }

    public int getHourOfDay() {
        return hourOfDay;
    }

    public double getAverageEnergyWh() {
        return averageEnergyWh;
    }

    public int getDaysWithData() {
        return daysWithData;
    }

    @Override
    public String toString() {
        return "HourlyAverage[" + periodId + ", hour=" + hourOfDay + ", averageEnergyWh=" + averageEnergyWh
                + ", days=" + daysWithData + "]";
    }
}
