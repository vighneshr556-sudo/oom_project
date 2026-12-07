package model;

import java.util.List;

/** FR-1 and FR-3: priority 1 with a recovery factor of 0.05. */
public final class PassengerTrain extends Train {
    public PassengerTrain(String trainNumber, String trainName, List<ScheduleEntry> schedule, List<TrackSection> sections) {
        super(trainNumber, trainName, 1, schedule, sections);
    }

    @Override
    public double getRecoveryFactor() {
        return 0.05;
    }
}
