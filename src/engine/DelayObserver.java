package engine;

/**
 * FR-4 and FR-5: Observer interface for immutable forecast updates.
 * Delivery follows commit order for a single train. Different trains can deliver concurrently.
 */
@FunctionalInterface
public interface DelayObserver {
    void onForecastUpdated(ForecastUpdate update);
}
