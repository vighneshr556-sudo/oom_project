package engine;

import java.time.LocalDateTime;
import java.util.List;
import model.ETAForecast;
import model.TrainState;

/** One recalculation published to the repository and observers as a complete snapshot. */
public record ForecastUpdate(String trainNumber, TrainState state, LocalDateTime generatedAt,
                             List<ETAForecast> forecasts) {
    public ForecastUpdate {
        forecasts = List.copyOf(forecasts);
    }
}
