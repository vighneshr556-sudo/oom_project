package engine;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;
import model.ETAForecast;
import model.ScheduleEntry;
import model.Train;

/** FR-3: common time and route calculations for both forecasting strategies. */
final class ForecastMath {
    private static final AtomicLong NEXT_FORECAST_ID = new AtomicLong();

    private ForecastMath() {}

    static double minutesBetween(LocalDateTime from, LocalDateTime to) {
        Duration duration = Duration.between(from, to);
        return (duration.getSeconds() + duration.getNano() / 1_000_000_000.0) / 60.0;
    }

    static LocalDateTime plusMinutes(LocalDateTime time, double minutes) {
        double seconds = minutes * 60;
        long wholeSeconds = (long) seconds;
        return time.plusSeconds(wholeSeconds).plusNanos(Math.round((seconds - wholeSeconds) * 1_000_000_000));
    }

    static LocalDateTime later(LocalDateTime first, LocalDateTime second) {
        return first.isAfter(second) ? first : second;
    }

    static LocalDateTime readyToDepart(ScheduleEntry stop, int index, LocalDateTime time) {
        if (index == 0) {
            time = later(time, stop.std());
        }
        if (stop.actualArrival() != null) {
            time = later(time, stop.actualArrival().plusMinutes(stop.minHaltMinutes()));
        }
        return time;
    }

    static ETAForecast prediction(Train train, ScheduleEntry stop, LocalDateTime eta, LocalDateTime generatedAt) {
        return new ETAForecast("ETA-" + NEXT_FORECAST_ID.incrementAndGet(), train.trainNumber(), stop.station().stationCode(),
                stop.sta(), eta, minutesBetween(stop.sta(), eta), generatedAt);
    }
}
