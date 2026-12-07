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

/** FR-3 and NFR 7.2: projects forward from the last fix using historical speeds and current conditions. */
public final class DeadReckoningStrategy implements ETAStrategy {
    @Override
    public List<ETAForecast> calculateETA(Train train, LocalDateTime currentTime) {
        synchronized (train) {
            if (train.currentStatus() == TrainState.COMPLETED) {
                return List.of();
            }
            Train.Position position = train.position();
            List<ScheduleEntry> stops = train.schedule();
            List<ETAForecast> forecasts = new ArrayList<>(stops.size());
            int firstSection = Math.max(0, position.lastCrossedIndex());
            LocalDateTime cursor;
            if (position.packet() == null) {
                ScheduleEntry origin = stops.get(0);
                forecasts.add(prediction(train, origin, later(currentTime, origin.sta()), currentTime));
                cursor = later(origin.sta().plusMinutes(origin.minHaltMinutes()), origin.std());
            } else {
                cursor = position.packet().timestamp();
                if (position.atStation()) {
                    cursor = readyToDepart(stops.get(firstSection), firstSection, cursor);
                }
            }

            for (int i = firstSection; i < train.sections().size(); i++) {
                TrackSection section = train.sections().get(i);
                TrackSection.Conditions conditions = section.conditions();
                double speed = Math.min(section.historicalAverageSpeed(), section.speedLimit(conditions));
                double fraction = i == firstSection ? 1.0 - position.sectionProgress() : 1.0;
                double minutes = section.distanceKm() * fraction / speed * 60 * conditions.congestionFactor();
                cursor = plusMinutes(cursor, minutes);
                ScheduleEntry destination = stops.get(i + 1);
                // An inferred crossing never becomes an observed arrival or a past ETA on the dashboard.
                forecasts.add(prediction(train, destination, later(cursor, currentTime), currentTime));
                cursor = cursor.plusMinutes(destination.minHaltMinutes());
            }
            return List.copyOf(forecasts);
        }
    }
}
