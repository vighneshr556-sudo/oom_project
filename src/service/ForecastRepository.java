package service;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import engine.ForecastUpdate;
import model.ETAForecast;
import model.ScheduleEntry;

/** FR-6 and NFR 7.8: thread-safe in-memory audit history and aggregate prediction accuracy. */
public final class ForecastRepository {
    private final Map<String, List<ForecastUpdate>> histories = new HashMap<>();
    private final Map<StopKey, List<ETAForecast>> pending = new HashMap<>();
    private final Map<StopKey, LocalDateTime> actuals = new HashMap<>();
    private long matchedPredictions;
    private double totalAbsoluteErrorMinutes;

    /** Publishes the complete forecast and associated actuals under one monitor. */
    public synchronized void save(ForecastUpdate update, List<ScheduleEntry> stops) {
        for (ScheduleEntry stop : stops) {
            LocalDateTime arrival = stop.actualArrival();
            if (arrival == null) {
                continue;
            }
            StopKey key = new StopKey(stop.trainNumber(), stop.station().stationCode(), stop.sta());
            if (actuals.putIfAbsent(key, arrival) == null) {
                List<ETAForecast> previous = pending.remove(key);
                if (previous != null) {
                    for (ETAForecast forecast : previous) {
                        countError(forecast, arrival);
                    }
                }
            }
        }

        for (ETAForecast forecast : update.forecasts()) {
            StopKey key = new StopKey(forecast.trainNumber(), forecast.stationCode(), forecast.sta());
            LocalDateTime actual = actuals.get(key);
            if (actual == null) {
                pending.computeIfAbsent(key, unused -> new ArrayList<>()).add(forecast);
            } else {
                countError(forecast, actual);
            }
        }
        histories.computeIfAbsent(update.trainNumber(), unused -> new ArrayList<>()).add(update);
    }

    public synchronized List<ForecastUpdate> history(String trainNumber) {
        return List.copyOf(histories.getOrDefault(trainNumber, List.of()));
    }

    public synchronized Optional<ForecastUpdate> latest(String trainNumber) {
        List<ForecastUpdate> history = histories.getOrDefault(trainNumber, List.of());
        return history.isEmpty() ? Optional.empty() : Optional.of(history.get(history.size() - 1));
    }

    public synchronized Accuracy accuracy() {
        return new Accuracy(matchedPredictions, matchedPredictions == 0 ? OptionalDouble.empty()
                : OptionalDouble.of(totalAbsoluteErrorMinutes / matchedPredictions));
    }

    private void countError(ETAForecast forecast, LocalDateTime actual) {
        Duration error = Duration.between(forecast.predictedEta(), actual).abs();
        totalAbsoluteErrorMinutes += (error.getSeconds() + error.getNano() / 1_000_000_000.0) / 60.0;
        matchedPredictions++;
    }

    private record StopKey(String trainNumber, String stationCode, LocalDateTime sta) {}
    public record Accuracy(long matchedPredictions, OptionalDouble meanAbsoluteErrorMinutes) {}
}
