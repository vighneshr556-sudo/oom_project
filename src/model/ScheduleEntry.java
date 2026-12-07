package model;

import java.time.LocalDateTime;
import java.util.Objects;

/** FR-1 and FR-6: the timetable and independently observed station events for one stop. */
public final class ScheduleEntry {
    private final String trainNumber;
    private final Station station;
    private final int stopSequence;
    private final LocalDateTime sta;
    private final LocalDateTime std;
    private final int minHaltMinutes;
    private volatile LocalDateTime actualArrival;
    private volatile LocalDateTime actualDeparture;

    public ScheduleEntry(String trainNumber, Station station, int stopSequence,
                         LocalDateTime sta, LocalDateTime std, int minHaltMinutes) {
        this.trainNumber = Objects.requireNonNull(trainNumber);
        this.station = Objects.requireNonNull(station);
        this.sta = Objects.requireNonNull(sta);
        this.std = Objects.requireNonNull(std);
        if (trainNumber.isBlank() || stopSequence < 0 || std.isBefore(sta) || minHaltMinutes < 0) {
            throw new IllegalArgumentException("Invalid schedule entry.");
        }
        this.stopSequence = stopSequence;
        this.minHaltMinutes = minHaltMinutes;
    }

    public String trainNumber() { return trainNumber; }
    public Station station() { return station; }
    public int stopSequence() { return stopSequence; }
    public LocalDateTime sta() { return sta; }
    public LocalDateTime std() { return std; }
    public int minHaltMinutes() { return minHaltMinutes; }
    public LocalDateTime actualArrival() { return actualArrival; }
    public LocalDateTime actualDeparture() { return actualDeparture; }

    public synchronized void recordArrival(LocalDateTime time) {
        Objects.requireNonNull(time);
        if (actualArrival == null) {
            if (actualDeparture != null && time.isAfter(actualDeparture)) {
                throw new IllegalArgumentException("Arrival cannot follow departure.");
            }
            actualArrival = time;
        }
    }

    public synchronized void recordDeparture(LocalDateTime time) {
        Objects.requireNonNull(time);
        if (actualDeparture == null) {
            if (actualArrival != null && time.isBefore(actualArrival)) {
                throw new IllegalArgumentException("Departure cannot precede arrival.");
            }
            actualDeparture = time;
        }
    }
}
