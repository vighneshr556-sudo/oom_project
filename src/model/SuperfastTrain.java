package model;

import java.util.List;

/** FR-1 and FR-3: priority 3 with a recovery factor of 0.25. */
public final class SuperfastTrain extends Train {
    public SuperfastTrain(String trainNumber, String trainName, List<ScheduleEntry> schedule, List<TrackSection> sections) {
        super(trainNumber, trainName, 3, schedule, sections);
    }

    @Override
    public double getRecoveryFactor() {
        return 0.25;
    }
}
