package engine;

import java.time.LocalDateTime;
import java.util.List;
import model.ETAForecast;
import model.Train;

/** FR-3 and NFR 7.2: Strategy interface for interchangeable predictors. */
@FunctionalInterface
public interface ETAStrategy {
    List<ETAForecast> calculateETA(Train train, LocalDateTime currentTime);
}
