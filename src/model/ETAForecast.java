package model;

import java.time.LocalDateTime;

/** FR-3 and FR-6: one immutable prediction; delay is signed and measured in minutes. */
public record ETAForecast(String forecastId, String trainNumber, String stationCode, LocalDateTime sta,
                          LocalDateTime predictedEta, double delayMinutes, LocalDateTime generatedAt) {}
