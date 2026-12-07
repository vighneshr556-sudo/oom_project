package tests;

import engine.ForecastEngine;
import engine.ForecastUpdate;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import model.ETAForecast;
import model.ExpressTrain;
import model.PassengerTrain;
import model.ScheduleEntry;
import model.Station;
import model.SuperfastTrain;
import model.TelemetryPacket;
import model.TrackSection;
import model.Train;
import model.TrainState;
import service.AdminAuthenticator;
import service.AlertNotificationManager;
import service.DisruptionService;
import service.ForecastRepository;
import simulation.TelemetrySimulator;

/** Dependency-free regression suite for the SRS, run with build.ps1 -Task test. */
public final class AllTests {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 2, 7, 0);

    private AllTests() {}

    public static void main(String[] args) throws Exception {
        formulaAndPriorities();
        remainingSection();
        validationAndStates();
        timeoutAndResumption();
        meanAbsoluteError();
        disruptionsAndAlerts();
        observerOrder();
        fullCorridor();
        performance();
        System.out.println("PASS: 9 test groups");
    }

    private static void formulaAndPriorities() {
        for (int priority = 1; priority <= 3; priority++) {
            Train train = route("formula-" + priority, 3, priority);
            ForecastEngine engine = register(train, new ForecastRepository());
            train.sections().get(1).updateConditions(1.5, 90.0);
            closeTo(60, train.sections().get(1).getEffectiveTravelTimeMinutes(), "Effective section time");
            LocalDateTime fix = START.plusMinutes(10);
            ForecastUpdate forecast = engine.acceptTelemetry(at(train, 0, fix, 0));
            double factor = new double[] {0, 0.05, 0.15, 0.25}[priority];

            // First run: 60 base - 30 * factor. Second: 60 base - 20 * factor + 30 congestion.
            equal(TrainState.DELAYED, forecast.state(), "Train is currently delayed");
            equal(2, forecast.forecasts().size(), "Visited station excluded");
            minutesFrom(fix, forecast.forecasts().get(0).predictedEta(), 60 - 30 * factor);
            minutesFrom(fix, forecast.forecasts().get(1).predictedEta(), 154 - 50 * factor);
            closeTo(10 - 30 * factor, forecast.forecasts().get(0).delayMinutes(), "ETA vs. STA");

            train.sections().get(0).updateConditions(1.0, 40.0);
            minutesFrom(fix, engine.recalculate(train.trainNumber(), fix).forecasts().get(0).predictedEta(), 90);
        }

        Train onTime = route("exact-five", 3, 3);
        ForecastUpdate update = register(onTime, new ForecastRepository())
                .acceptTelemetry(at(onTime, 0, START.plusMinutes(5), 0));
        equal(TrainState.ON_TIME, update.state(), "Five-minute state boundary");
        minutesFrom(START.plusMinutes(5), update.forecasts().get(0).predictedEta(), 60);

        Train early = route("early", 3, 3);
        LocalDateTime earlyArrival = START.plusMinutes(55);
        ForecastUpdate earlyUpdate = register(early, new ForecastRepository())
                .acceptTelemetry(at(early, 1, earlyArrival, 0));
        minutesFrom(earlyArrival, earlyUpdate.forecasts().get(0).predictedEta(), 64);
        closeTo(-5, earlyUpdate.forecasts().get(0).delayMinutes(), "Signed early arrival delay");
    }

    private static void remainingSection() {
        Train train = route("partial", 3, 3);
        ForecastEngine engine = register(train, new ForecastRepository());
        LocalDateTime fix = START.plusMinutes(45);
        ForecastUpdate update = engine.acceptTelemetry(onFirstSection(train, fix, 0.5, 80));
        equal(TrainState.DELAYED, update.state(), "Delay compared to scheduled progress");
        minutesFrom(fix, update.forecasts().get(0).predictedEta(), 20.625);
        minutesFrom(fix, update.forecasts().get(1).predictedEta(), 77.125);
    }

    private static void validationAndStates() {
        ForecastRepository repository = new ForecastRepository();
        Train train = route("validation", 3, 2);
        ForecastEngine engine = register(train, repository);
        equal(TrainState.SCHEDULED, engine.recalculate(train.trainNumber(), START).state(), "Initial state");
        equal(TrainState.ON_TIME, engine.acceptTelemetry(at(train, 0, START, 0)).state(), "Stopped at origin");

        for (double invalid : new double[] {-1, 200.01, Double.NaN, Double.POSITIVE_INFINITY}) {
            rejects(IllegalArgumentException.class,
                    () -> engine.acceptTelemetry(at(train, 0, START.plusMinutes(1), invalid)));
        }
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(at(train, 0, START.minusNanos(1), 100)));
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(at(train, 0, START, 100)));
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(null));
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(new TelemetryPacket("bad",
                train.trainNumber(), START.plusMinutes(1), 100, 0, 10, "S0")));
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(new TelemetryPacket("bad",
                train.trainNumber(), START.plusMinutes(1), 12, 78, 10, "ZZZ")));
        equal(2, repository.history(train.trainNumber()).size(), "Rejections do not write audit history");
        equal(START, train.lastUpdated(), "Rejections do not move last fix");

        engine.acceptTelemetry(at(train, 0, START.plusMinutes(1), 200));
        equal(START.plusMinutes(1), train.schedule().get(0).actualDeparture(), "Departure timestamp");
        ForecastUpdate halted = engine.acceptTelemetry(onFirstSection(train, START.plusMinutes(32), 0.5, 0));
        equal(TrainState.HALTED, halted.state(), "Stationary between stations");
        equal(TrainState.DELAYED, engine.acceptTelemetry(at(train, 1, START.plusMinutes(67), 0)).state(),
                "Late arrival at intermediate stop");
        equal(START.plusMinutes(67), train.schedule().get(1).actualArrival(), "Observed arrival");
        rejects(IllegalArgumentException.class, () -> engine.acceptTelemetry(at(train, 0, START.plusMinutes(70), 70)));
        ForecastUpdate complete = engine.acceptTelemetry(at(train, 2, START.plusMinutes(130), 0));
        equal(TrainState.COMPLETED, complete.state(), "Terminal arrival");
        equal(List.of(), complete.forecasts(), "No forecasts after completion");
    }

    private static void timeoutAndResumption() {
        Train train = route("timeout", 3, 1);
        ForecastRepository repository = new ForecastRepository();
        ForecastEngine engine = register(train, repository);
        engine.acceptTelemetry(at(train, 0, START, 60));
        engine.checkTelemetryTimeouts(START.plusMinutes(10));
        equal(TrainState.ON_TIME, train.currentStatus(), "Exactly ten minutes is still live");
        LocalDateTime timeout = START.plusMinutes(10).plusNanos(1);
        engine.checkTelemetryTimeouts(timeout);
        ForecastUpdate fallback = repository.latest(train.trainNumber()).orElseThrow();
        equal(TrainState.DEAD_RECKONING, fallback.state(), "Strict timeout");
        minutesFrom(START, fallback.forecasts().get(0).predictedEta(), 40);
        minutesFrom(START, fallback.forecasts().get(1).predictedEta(), 84);
        ForecastUpdate overdue = engine.recalculate(train.trainNumber(), START.plusMinutes(41));
        equal(START.plusMinutes(41), overdue.forecasts().get(0).predictedEta(), "Past inferred arrival clamped");
        equal(null, train.schedule().get(1).actualArrival(), "Fallback leaves observed arrivals untouched");
        ForecastUpdate live = engine.acceptTelemetry(onFirstSection(train, START.plusMinutes(42), 0.5, 60));
        equal(TrainState.DELAYED, live.state(), "Fresh telemetry restores live forecasting");
        minutesFrom(START.plusMinutes(42), live.forecasts().get(0).predictedEta(), 29.25);

        Train missing = route("never-reported", 3, 1);
        engine.registerTrain(missing);
        engine.checkTelemetryTimeouts(START.plusMinutes(11));
        equal(TrainState.DEAD_RECKONING, missing.currentStatus(), "Timeout also covers a missing first fix");
    }

    private static void meanAbsoluteError() {
        Train train = route("audit", 3, 2);
        ForecastRepository repository = new ForecastRepository();
        ForecastEngine engine = register(train, repository);
        ForecastUpdate scheduled = engine.recalculate(train.trainNumber(), START);
        equal(0L, engine.computeMAE().matchedPredictions(), "No actuals yet");
        check(engine.computeMAE().meanAbsoluteErrorMinutes().isEmpty(), "Unavailable MAE is represented explicitly");
        engine.acceptTelemetry(at(train, 0, START, 0));
        engine.acceptTelemetry(at(train, 1, START.plusMinutes(66).plusSeconds(30), 0));
        var accuracy = engine.computeMAE();
        equal(3L, accuracy.matchedPredictions(), "One origin prediction and two intermediate predictions matched");
        closeTo(13.0 / 3, accuracy.meanAbsoluteErrorMinutes().orElseThrow(), "Absolute error includes half minutes");
        equal(3, scheduled.forecasts().size(), "Historical snapshot is retained");
        rejects(UnsupportedOperationException.class, () -> scheduled.forecasts().clear());

        ForecastRepository earlyRepo = new ForecastRepository();
        Train earlyTrain = route("early-audit", 2, 1);
        ForecastEngine earlyEngine = register(earlyTrain, earlyRepo);
        earlyEngine.recalculate("early-audit", START);
        earlyEngine.acceptTelemetry(at(earlyTrain, 0, START.plusMinutes(1), 0));
        earlyEngine.acceptTelemetry(at(earlyTrain, 1, START.plusMinutes(57), 0));
        closeTo(8.0 / 3, earlyEngine.computeMAE().meanAbsoluteErrorMinutes().orElseThrow(),
                "Early and late signed errors do not cancel");
    }

    private static void disruptionsAndAlerts() {
        Train train = route("admin", 3, 3);
        TrackSection affected = train.sections().get(1);
        ForecastRepository repository = new ForecastRepository();
        ForecastEngine engine = register(train, repository);
        engine.recalculate(train.trainNumber(), START);
        Train sharing = new PassengerTrain("shared", "Shared section", stops("shared", stations(train)), train.sections());
        engine.registerTrain(sharing);
        Train other = route("independent", 3, 2);
        engine.registerTrain(other);
        AdminAuthenticator auth = new AdminAuthenticator("secret".toCharArray());
        DisruptionService service = new DisruptionService(engine, auth, train.sections());

        rejects(SecurityException.class, () -> service.applyDisruption(null, affected.sectionId(), 1.5, null, START));
        check(auth.login("guest", "secret".toCharArray()).isEmpty(), "Passenger cannot use the admin password");
        check(auth.login("admin", "wrong".toCharArray()).isEmpty(), "Incorrect password rejected");
        var foreign = new AdminAuthenticator("secret".toCharArray()).login("admin", "secret".toCharArray()).orElseThrow();
        rejects(SecurityException.class, () -> service.accuracy(foreign));
        var admin = auth.login("admin", "secret".toCharArray()).orElseThrow();
        rejects(IllegalArgumentException.class,
                () -> service.applyDisruption(admin, affected.sectionId(), 0.9, null, START));
        rejects(IllegalArgumentException.class,
                () -> service.applyDisruption(admin, affected.sectionId(), 2, 121.0, START));
        closeTo(1, affected.congestionFactor(), "Rejected operations leave section conditions unchanged");

        List<String> alerts = new ArrayList<>();
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        engine.addObserver(new AlertNotificationManager(15, new PrintStream(console), alerts::add));
        equal(2, service.applyDisruption(admin, affected.sectionId(), 1.25, null, START), "Every affected train updated");
        equal(0, alerts.size(), "Equality at the alert threshold produces no alert");
        equal(2, repository.history(train.trainNumber()).size(), "Forecast updated synchronously");
        equal(1, repository.history(sharing.trainNumber()).size(), "Shared-section train recalculated");
        equal(0, repository.history(other.trainNumber()).size(), "Unrelated trains are untouched");

        service.applyDisruption(admin, affected.sectionId(), 1.5, 60.0, START);
        equal(2, alerts.size(), "Each newly calculated prediction above threshold alerts");
        check(console.toString().contains("30.0 min late"), "Console receives a formatted alert");
        int previousAlerts = alerts.size();
        service.applyDisruption(admin, affected.sectionId(), 1, null, START);
        equal(previousAlerts, alerts.size(), "Clearing the disruption restores timetable forecast");
        auth.logout(admin);
        rejects(SecurityException.class, () -> service.applyDisruption(admin, affected.sectionId(), 2, null, START));
    }

    private static void observerOrder() throws Exception {
        Train train = route("observer", 2, 1);
        ForecastEngine engine = register(train, new ForecastRepository());
        CountDownLatch firstObserverEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        List<LocalDateTime> seen = new ArrayList<>();
        engine.addObserver(update -> {
            if (update.generatedAt().equals(START)) {
                firstObserverEntered.countDown();
                await(releaseFirst);
            }
            seen.add(update.generatedAt());
        });
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = workers.submit(() -> engine.recalculate(train.trainNumber(), START));
            await(firstObserverEntered);
            Future<?> second = workers.submit(() -> engine.recalculate(train.trainNumber(), START.plusMinutes(1)));
            second.get(5, TimeUnit.SECONDS);
            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            equal(List.of(START, START.plusMinutes(1)), seen, "Observers see committed updates in train order");
        } finally {
            releaseFirst.countDown();
            workers.shutdownNow();
        }
    }

    private static void fullCorridor() {
        ForecastEngine engine = new ForecastEngine(new ForecastRepository());
        List<TrainState> states = new ArrayList<>();
        engine.addObserver(update -> states.add(update.state()));
        try (TelemetrySimulator simulator = new TelemetrySimulator(engine, START)) {
            equal(3, engine.trainNumbers().size(), "Three simulated coaching trains");
            var auth = new AdminAuthenticator("test".toCharArray());
            var session = auth.login("admin", "test".toCharArray()).orElseThrow();
            DisruptionService service = new DisruptionService(engine, auth, simulator.sections());
            engine.trainNumbers().forEach(number -> engine.recalculate(number, START));
            simulator.advance(30);
            List<ETAForecast> before = engine.view("12027").orElseThrow().update().forecasts();
            double destinationDelay = before.get(before.size() - 1).delayMinutes();
            check(destinationDelay > 0 && destinationDelay < 23, "Superfast recovers some of its 23-minute hold");
            equal(3, service.applyDisruption(session, simulator.sections().get(2).sectionId(), 1.4, 65.0,
                    simulator.now()), "Corridor disruption");
            List<ETAForecast> after = engine.view("12027").orElseThrow().update().forecasts();
            check(after.get(after.size() - 1).predictedEta().isAfter(before.get(before.size() - 1).predictedEta()),
                    "Disruption increases destination ETA");
            simulator.advance(500);
            check(states.contains(TrainState.DEAD_RECKONING), "Simulator demonstrates loss of telemetry");
            for (String number : engine.trainNumbers()) {
                var view = engine.view(number).orElseThrow();
                equal(6, view.stops().size(), "Six-stop corridor");
                equal(TrainState.COMPLETED, view.state(), "Train completes the corridor");
                check(view.stops().stream().allMatch(stop -> stop.actualArrival() != null), "All arrivals recorded");
            }
            check(service.accuracy(session).matchedPredictions() > 100, "Live MAE backed by observed arrivals");
        }
    }

    private static void performance() throws Exception {
        ForecastRepository repository = new ForecastRepository();
        ForecastEngine engine = new ForecastEngine(repository);
        Train warmup = route("warmup", 50, 3);
        engine.registerTrain(warmup);
        long maxSingle = 0;
        for (int i = 0; i < 30; i++) {
            long start = System.nanoTime();
            engine.recalculate(warmup.trainNumber(), START);
            maxSingle = Math.max(maxSingle, System.nanoTime() - start);
        }
        check(maxSingle < 200_000_000L, "A 50-stop forecast must finish in under 200 ms");

        ExecutorService workers = Executors.newFixedThreadPool(100);
        CountDownLatch ready = new CountDownLatch(100);
        CountDownLatch begin = new CountDownLatch(1);
        AtomicLong maxConcurrent = new AtomicLong();
        List<Future<?>> futures = new ArrayList<>();
        List<Train> fleet = new ArrayList<>();
        try {
            for (int i = 0; i < 100; i++) {
                Train train = route("fleet-" + i, 50, i % 3 + 1);
                fleet.add(train);
                engine.registerTrain(train);
                futures.add(workers.submit(() -> {
                    ready.countDown();
                    await(begin);
                    for (int tick = 1; tick <= 6; tick++) {
                        long start = System.nanoTime();
                        ForecastUpdate update = engine.acceptTelemetry(at(train, 0, START.plusMinutes(tick), 60));
                        maxConcurrent.accumulateAndGet(System.nanoTime() - start, Math::max);
                        equal(49, update.forecasts().size(), "All remaining stops forecast");
                    }
                }));
            }
            await(ready);
            begin.countDown();
            for (Future<?> future : futures) {
                future.get(15, TimeUnit.SECONDS);
            }
            for (Train train : fleet) {
                equal(6, repository.history(train.trainNumber()).size(), "Every accepted packet committed");
                equal(START.plusMinutes(6), train.lastUpdated(), "Each train retains its own newest fix");
            }
        } finally {
            begin.countDown();
            workers.shutdownNow();
        }
        System.out.printf(Locale.ROOT,
                "50-stop recalculation max %.2f ms; 100 active trains (600 packets, 100 workers), max %.2f ms%n",
                maxSingle / 1_000_000.0, maxConcurrent.get() / 1_000_000.0);
        check(maxConcurrent.get() < 200_000_000L, "A 50-stop forecast under load must finish in under 200 ms");
    }

    private static ForecastEngine register(Train train, ForecastRepository repository) {
        ForecastEngine engine = new ForecastEngine(repository);
        engine.registerTrain(train);
        return engine;
    }

    private static Train route(String number, int count, int priority) {
        List<Station> stations = new ArrayList<>();
        List<TrackSection> sections = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Station station = new Station("S" + i, "Station " + i, 12, 78 + i / 10.0);
            if (i > 0) {
                sections.add(new TrackSection(number + "-" + i, stations.get(i - 1), station, 60, 120, 90));
            }
            stations.add(station);
        }
        List<ScheduleEntry> stops = stops(number, stations);
        return switch (priority) {
            case 1 -> new PassengerTrain(number, number, stops, sections);
            case 2 -> new ExpressTrain(number, number, stops, sections);
            case 3 -> new SuperfastTrain(number, number, stops, sections);
            default -> throw new IllegalArgumentException("Unknown test priority");
        };
    }

    private static List<Station> stations(Train train) {
        return train.schedule().stream().map(ScheduleEntry::station).toList();
    }

    private static List<ScheduleEntry> stops(String number, List<Station> stations) {
        List<ScheduleEntry> result = new ArrayList<>();
        LocalDateTime arrival = START;
        for (int i = 0; i < stations.size(); i++) {
            int halt = i > 0 && i < stations.size() - 1 ? 4 : 0;
            LocalDateTime departure = arrival.plusMinutes(halt);
            result.add(new ScheduleEntry(number, stations.get(i), i + 1, arrival, departure, halt));
            arrival = departure.plusMinutes(60);
        }
        return result;
    }

    private static TelemetryPacket at(Train train, int stop, LocalDateTime time, double speed) {
        Station station = train.schedule().get(stop).station();
        return new TelemetryPacket(train.trainNumber() + "-" + time, train.trainNumber(), time, station.latitude(),
                station.longitude(), speed, station.stationCode());
    }

    private static TelemetryPacket onFirstSection(Train train, LocalDateTime time, double fraction, double speed) {
        Station from = train.schedule().get(0).station();
        Station to = train.schedule().get(1).station();
        return new TelemetryPacket(train.trainNumber() + "-" + time, train.trainNumber(), time, from.latitude(),
                from.longitude() + fraction * (to.longitude() - from.longitude()), speed, from.stationCode());
    }

    private static void await(CountDownLatch latch) {
        try {
            check(latch.await(10, TimeUnit.SECONDS), "Timed out waiting for concurrent test");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }

    private static void minutesFrom(LocalDateTime from, LocalDateTime actual, double expected) {
        closeTo(expected, Duration.between(from, actual).toNanos() / 60_000_000_000.0, "ETA offset");
    }

    private static void closeTo(double expected, double actual, String message) {
        check(Math.abs(expected - actual) < 1e-8, message + ": expected " + expected + ", got " + actual);
    }

    private static void equal(Object expected, Object actual, String message) {
        check(java.util.Objects.equals(expected, actual), message + ": expected " + expected + ", got " + actual);
    }

    private static void rejects(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            if (type.isInstance(error)) {
                return;
            }
            throw new AssertionError("Expected " + type.getSimpleName(), error);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
