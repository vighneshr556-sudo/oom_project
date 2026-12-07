package model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** FR-1: a train and its route. The engine uses this train's monitor for each complete state update. */
public abstract class Train {
    private final String trainNumber;
    private final String trainName;
    private final int priorityLevel;
    private final List<ScheduleEntry> schedule;
    private final List<TrackSection> sections;
    private TrainState currentStatus = TrainState.SCHEDULED;
    private double currentSpeed;
    private LocalDateTime lastUpdated;
    private TelemetryPacket lastPacket;
    private int lastCrossedIndex = -1;
    private double sectionProgress;
    private boolean atStation;
    private double runningDelayMinutes;

    protected Train(String trainNumber, String trainName, int priorityLevel,
                    List<ScheduleEntry> schedule, List<TrackSection> sections) {
        this.trainNumber = Objects.requireNonNull(trainNumber);
        this.trainName = Objects.requireNonNull(trainName);
        this.priorityLevel = priorityLevel;
        this.schedule = List.copyOf(schedule);
        this.sections = List.copyOf(sections);
        if (trainNumber.isBlank() || trainName.isBlank() || this.schedule.size() < 2
                || this.sections.size() != this.schedule.size() - 1) {
            throw new IllegalArgumentException("A train requires a name, number and a connected route.");
        }
        for (int i = 0; i < this.schedule.size(); i++) {
            ScheduleEntry stop = this.schedule.get(i);
            if (!trainNumber.equals(stop.trainNumber())) {
                throw new IllegalArgumentException("Schedule belongs to a different train.");
            }
            if (i == 0) {
                continue;
            }
            ScheduleEntry previous = this.schedule.get(i - 1);
            TrackSection section = this.sections.get(i - 1);
            if (previous.stopSequence() >= stop.stopSequence() || !previous.std().isBefore(stop.sta())
                    || !previous.station().equals(section.sourceStation())
                    || !stop.station().equals(section.destinationStation())) {
                throw new IllegalArgumentException("Schedule and sections must form an ordered route.");
            }
        }
    }

    public String trainNumber() { return trainNumber; }
    public String trainName() { return trainName; }
    public int priorityLevel() { return priorityLevel; }
    public List<ScheduleEntry> schedule() { return schedule; }
    public List<TrackSection> sections() { return sections; }
    public abstract double getRecoveryFactor();

    public synchronized TrainState currentStatus() { return currentStatus; }
    public synchronized double currentSpeed() { return currentSpeed; }
    public synchronized LocalDateTime lastUpdated() { return lastUpdated; }

    public synchronized Position position() {
        return new Position(lastPacket, lastCrossedIndex, sectionProgress, atStation, runningDelayMinutes);
    }

    public synchronized void applyTelemetry(TelemetryPacket packet, int crossedIndex, double progress,
                                            boolean atStation, double delayMinutes, TrainState status) {
        lastPacket = packet;
        lastUpdated = packet.timestamp();
        currentSpeed = packet.instantSpeed();
        lastCrossedIndex = crossedIndex;
        sectionProgress = progress;
        this.atStation = atStation;
        runningDelayMinutes = delayMinutes;
        currentStatus = status;
    }

    public synchronized void setCurrentStatus(TrainState status) {
        currentStatus = Objects.requireNonNull(status);
    }

    /** A consistent read of the most recent confirmed fix and its route position. */
    public record Position(TelemetryPacket packet, int lastCrossedIndex, double sectionProgress,
                           boolean atStation, double runningDelayMinutes) {}
}
