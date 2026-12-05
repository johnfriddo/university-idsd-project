package it.unict.isd.solar.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * Precomputed totals of one day with data.
 *
 * <p>The radiation of a day is the sum of the mean GHI of each of its hours: GHI is declared in W/m², so the
 * mean of an hour is the energy received in that hour in Wh/m², and the sum is the energy of the day in Wh/m².
 */
@Entity
@Table(name = "daily_production")
public class DailyProduction {

    @Id
    private LocalDate productionDate;

    private long energyWh;

    private double radiation;

    private int readings;

    protected DailyProduction() {
    }

    public DailyProduction(LocalDate productionDate, long energyWh, double radiation, int readings) {
        this.productionDate = productionDate;
        this.energyWh = energyWh;
        this.radiation = radiation;
        this.readings = readings;
    }

    public LocalDate getDate() {
        return productionDate;
    }

    public long getEnergyWh() {
        return energyWh;
    }

    public double getRadiation() {
        return radiation;
    }

    public int getReadings() {
        return readings;
    }

    @Override
    public String toString() {
        return "DailyProduction[" + productionDate + ", energyWh=" + energyWh + ", radiation=" + radiation
                + ", readings=" + readings + "]";
    }
}
