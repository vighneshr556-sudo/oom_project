package service;

import java.io.PrintStream;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import engine.DelayObserver;
import engine.ForecastUpdate;
import model.ETAForecast;

/** FR-5: notifies the configured channels for every prediction over the delay threshold. */
public final class AlertNotificationManager implements DelayObserver {
    public static final double DEFAULT_THRESHOLD_MINUTES = 15.0;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM HH:mm:ss", Locale.ENGLISH);
    private final double thresholdMinutes;
    private final PrintStream console;
    private final Consumer<String> uiSink;

    public AlertNotificationManager(double thresholdMinutes, PrintStream console, Consumer<String> uiSink) {
        if (!Double.isFinite(thresholdMinutes) || thresholdMinutes < 0) {
            throw new IllegalArgumentException("Alert threshold must be a finite, nonnegative number.");
        }
        this.thresholdMinutes = thresholdMinutes;
        this.console = Objects.requireNonNull(console);
        this.uiSink = Objects.requireNonNull(uiSink);
    }

    @Override
    public void onForecastUpdated(ForecastUpdate update) {
        for (ETAForecast forecast : update.forecasts()) {
            if (forecast.delayMinutes() > thresholdMinutes) {
                String message = String.format(Locale.ROOT, "[%s] Train %s at %s | ETA %s | %.1f min late",
                        TIME.format(update.generatedAt()), update.trainNumber(), forecast.stationCode(),
                        TIME.format(forecast.predictedEta()), forecast.delayMinutes());
                console.println(message);
                uiSink.accept(message);
            }
        }
    }
}
