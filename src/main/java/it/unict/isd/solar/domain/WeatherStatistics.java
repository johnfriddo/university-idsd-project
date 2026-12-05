package it.unict.isd.solar.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/**
 * Precomputed averages of the daytime readings ({@code isSun}) of a period with one weather condition. Night
 * readings are excluded: they always have zero production, and their share differs between conditions, so they
 * would distort the comparison.
 */
@Entity
@Table(name = "weather_statistics", indexes = @Index(columnList = "periodId"))
public class WeatherStatistics {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    private String periodId;

    private int weatherType;

    private long readings;

    /** Average energy of a 15-minute reading, in Wh. */
    private double averageEnergyWh;

    private double averageGhi;

    protected WeatherStatistics() {
    }

    public WeatherStatistics(String periodId, int weatherType, long readings, double averageEnergyWh,
            double averageGhi) {
        this.periodId = periodId;
        this.weatherType = weatherType;
        this.readings = readings;
        this.averageEnergyWh = averageEnergyWh;
        this.averageGhi = averageGhi;
    }

    public String getPeriodId() {
        return periodId;
    }

    public int getWeatherType() {
        return weatherType;
    }

    public WeatherCondition getCondition() {
        return WeatherCondition.fromCode(weatherType);
    }

    public long getReadings() {
        return readings;
    }

    public double getAverageEnergyWh() {
        return averageEnergyWh;
    }

    public double getAverageGhi() {
        return averageGhi;
    }

    @Override
    public String toString() {
        return "WeatherStatistics[" + periodId + ", type=" + weatherType + ", readings=" + readings
                + ", averageEnergyWh=" + averageEnergyWh + "]";
    }
}
