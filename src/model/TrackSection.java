package model;

import java.util.Objects;

/** FR-1 and FR-5: a directed link with a replaceable, atomic set of operating conditions. */
public final class TrackSection {
    private final String sectionId;
    private final Station sourceStation;
    private final Station destinationStation;
    private final double distanceKm;
    private final double maxPermissibleSpeed;
    private final double historicalAverageSpeed;
    private volatile Conditions conditions = new Conditions(1.0, null);

    public TrackSection(String sectionId, Station sourceStation, Station destinationStation, double distanceKm,
                        double maxPermissibleSpeed, double historicalAverageSpeed) {
        this.sectionId = Objects.requireNonNull(sectionId);
        this.sourceStation = Objects.requireNonNull(sourceStation);
        this.destinationStation = Objects.requireNonNull(destinationStation);
        if (sectionId.isBlank() || sourceStation.stationCode().equals(destinationStation.stationCode())
                || !positive(distanceKm) || !positive(maxPermissibleSpeed) || maxPermissibleSpeed > 200
                || !positive(historicalAverageSpeed) || historicalAverageSpeed > maxPermissibleSpeed) {
            throw new IllegalArgumentException("Invalid section identifier, endpoints, distance or speed.");
        }
        this.distanceKm = distanceKm;
        this.maxPermissibleSpeed = maxPermissibleSpeed;
        this.historicalAverageSpeed = historicalAverageSpeed;
    }

    public String sectionId() { return sectionId; }
    public Station sourceStation() { return sourceStation; }
    public Station destinationStation() { return destinationStation; }
    public double distanceKm() { return distanceKm; }
    public double maxPermissibleSpeed() { return maxPermissibleSpeed; }
    public double historicalAverageSpeed() { return historicalAverageSpeed; }
    public Conditions conditions() { return conditions; }
    public double congestionFactor() { return conditions.congestionFactor(); }
    public Double tempSpeedRestriction() { return conditions.tempSpeedRestriction(); }

    public void updateConditions(double congestionFactor, Double tempSpeedRestriction) {
        if (!Double.isFinite(congestionFactor) || congestionFactor < 1.0) {
            throw new IllegalArgumentException("Congestion must be a finite factor of at least 1.0.");
        }
        if (tempSpeedRestriction != null
                && (!positive(tempSpeedRestriction) || tempSpeedRestriction > maxPermissibleSpeed)) {
            throw new IllegalArgumentException("The restriction must be positive and at most "
                    + maxPermissibleSpeed + " km/h.");
        }
        double speed = tempSpeedRestriction == null ? maxPermissibleSpeed : tempSpeedRestriction;
        if (!Double.isFinite(distanceKm / speed * 60 * congestionFactor)
                || distanceKm / speed * 60 * congestionFactor >= Long.MAX_VALUE / 60_000_000_000.0) {
            throw new IllegalArgumentException("Effective travel time is outside the supported range.");
        }
        conditions = new Conditions(congestionFactor, tempSpeedRestriction);
    }

    public double speedLimit(Conditions snapshot) {
        return snapshot.tempSpeedRestriction() == null ? maxPermissibleSpeed : snapshot.tempSpeedRestriction();
    }

    public double getEffectiveTravelTimeMinutes() {
        Conditions snapshot = conditions;
        return distanceKm / speedLimit(snapshot) * 60 * snapshot.congestionFactor();
    }

    private static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    public record Conditions(double congestionFactor, Double tempSpeedRestriction) {}
}
