package engine;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import model.ETAForecast;
import model.ScheduleEntry;
import model.TrackSection;
import model.Train;
import model.TrainState;

import static engine.ForecastMath.*;

/** FR-3: advances a time cursor through running time, priority recovery, congestion, and minimum halts. */
public final class PriorityRecoveryStrategy implements ETAStrategy {
    @Override
    public List<ETAForecast> calculateETA(Train train, LocalDateTime currentTime) {
        synchronized (train) {
            List<ScheduleEntry> stops = train.schedule();
            Train.Position position = train.position();
            if (train.currentStatus() == TrainState.COMPLETED) {
                return List.of();
            }

            int firstSection = Math.max(0, position.lastCrossedIndex());
            List<ETAForecast> forecasts = new ArrayList<>(stops.size());
            LocalDateTime cursor = currentTime;
            if (position.lastCrossedIndex() < 0) {
                ScheduleEntry origin = stops.get(0);
                cursor = later(cursor, origin.sta());
                forecasts.add(prediction(train, origin, cursor, currentTime));
                cursor = later(cursor.plusMinutes(origin.minHaltMinutes()), origin.std());
            } else if (position.atStation()) {
                cursor = readyToDepart(stops.get(firstSection), firstSection, currentTime);
            }

            for (int i = firstSection; i < train.sections().size(); i++) {
                TrackSection section = train.sections().get(i);
                TrackSection.Conditions conditions = section.conditions();
                ScheduleEntry destination = stops.get(i + 1);
                double scheduled = minutesBetween(stops.get(i).std(), destination.sta());
                double limit = section.speedLimit(conditions);
                double plannedSpeed = Math.min(limit, section.distanceKm() / scheduled * 60);
                double fraction = i == firstSection ? 1.0 - position.sectionProgress() : 1.0;
                double speed = plannedSpeed;
                if (i == firstSection && position.packet() != null && !position.atStation()
                        && position.packet().instantSpeed() > 0) {
                    speed = Math.min(limit, position.packet().instantSpeed());
                }
                double distance = section.distanceKm() * fraction;
                double base = distance / speed * 60;
                double minimum = distance / limit * 60;
                // Only timetable slack that remains usable at the current speed limit can be recovered.
                double buffer = Math.max(0, Math.min(scheduled * fraction, base) - minimum);
                double recovery = position.runningDelayMinutes() > ForecastEngine.DELAY_THRESHOLD_MINUTES
                        ? buffer * train.getRecoveryFactor() : 0;
                double congestion = base * (conditions.congestionFactor() - 1.0);
                cursor = plusMinutes(cursor, base - recovery + congestion);
                forecasts.add(prediction(train, destination, cursor, currentTime));
                cursor = cursor.plusMinutes(destination.minHaltMinutes());
            }
            return List.copyOf(forecasts);
        }
    }
}
