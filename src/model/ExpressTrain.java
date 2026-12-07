package model;

import java.util.List;

/** FR-1 and FR-3: priority 2 with a recovery factor of 0.15. */
public final class ExpressTrain extends Train {
    public ExpressTrain(String trainNumber, String trainName, List<ScheduleEntry> schedule, List<TrackSection> sections) {
        super(trainNumber, trainName, 2, schedule, sections);
    }

    @Override
    public double getRecoveryFactor() {
        return 0.15;
    }
}
