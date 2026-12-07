package engine;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import model.ScheduleEntry;
import model.Station;
import model.TelemetryPacket;
import model.Train;
import model.TrainState;
import service.ForecastRepository;

import static engine.ForecastMath.minutesBetween;

/** FR-2 through FR-6: validates telemetry, serializes per-train updates and publishes committed forecasts. */
public final class ForecastEngine {
    public static final double DELAY_THRESHOLD_MINUTES = 5.0;
    public static final Duration TELEMETRY_TIMEOUT = Duration.ofMinutes(10);
    private static final double STATION_RADIUS_KM = 0.4;
    private static final System.Logger LOGGER = System.getLogger(ForecastEngine.class.getName());

    private final ConcurrentHashMap<String, TrainFeed> trains = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<DelayObserver> observers = new CopyOnWriteArrayList<>();
    private final ForecastRepository repository;
    private final ETAStrategy liveStrategy;
    private final ETAStrategy fallbackStrategy;

    public ForecastEngine(ForecastRepository repository) {
        this(repository, new PriorityRecoveryStrategy(), new DeadReckoningStrategy());
    }

    public ForecastEngine(ForecastRepository repository, ETAStrategy liveStrategy, ETAStrategy fallbackStrategy) {
        this.repository = Objects.requireNonNull(repository);
        this.liveStrategy = Objects.requireNonNull(liveStrategy);
        this.fallbackStrategy = Objects.requireNonNull(fallbackStrategy);
    }

    public void registerTrain(Train train) {
        if (trains.putIfAbsent(train.trainNumber(), new TrainFeed(train)) != null) {
            throw new IllegalArgumentException("Train is already registered: " + train.trainNumber());
        }
    }

    public void addObserver(DelayObserver observer) {
        observers.addIfAbsent(Objects.requireNonNull(observer));
    }

    public List<String> trainNumbers() {
        return trains.keySet().stream().sorted().toList();
    }

    /** FR-2 and SRS 5.3: equal timestamps are duplicates; rejected packets leave state and history intact. */
    public ForecastUpdate acceptTelemetry(TelemetryPacket packet) {
        validateFields(packet);
        TrainFeed feed = requireTrain(packet.trainNumber());
        Train train = feed.train;
        ForecastUpdate update;
        synchronized (train) {
            Train.Position previous = train.position();
            if (previous.packet() != null && !packet.timestamp().isAfter(previous.packet().timestamp())) {
                throw new IllegalArgumentException("Telemetry timestamp must strictly increase.");
            }
            if (train.currentStatus() == TrainState.COMPLETED) {
                throw new IllegalArgumentException("Train has already completed its route.");
            }

            List<ScheduleEntry> stops = train.schedule();
            int index = findCrossedStop(stops, previous.lastCrossedIndex(), packet.lastCrossedStationCode());
            ScheduleEntry stop = stops.get(index);
            boolean nearStation = distanceToStation(packet, stop.station()) <= STATION_RADIUS_KM;
            boolean finalStop = index == stops.size() - 1;
            if (finalStop && !nearStation) {
                throw new IllegalArgumentException("Final-stop telemetry must be within the station radius.");
            }
            boolean atStation = nearStation && packet.instantSpeed() == 0;
            double progress = nearStation || finalStop ? 0 : projectProgress(packet, stop.station(),
                    stops.get(index + 1).station());
            if (index == previous.lastCrossedIndex() && !nearStation) {
                progress = Math.max(progress, previous.sectionProgress());
            }

            boolean crossedNewStop = index != previous.lastCrossedIndex();
            if (nearStation && crossedNewStop) {
                stop.recordArrival(packet.timestamp());
            }
            if (!atStation && !finalStop && (nearStation && crossedNewStop || previous.atStation() && !crossedNewStop)) {
                stop.recordDeparture(packet.timestamp());
            }

            double delay = runningDelay(packet, stop, stops, index, finalStop, atStation, progress);
            TrainState state;
            if (finalStop) {
                state = TrainState.COMPLETED;
            } else if (!atStation && packet.instantSpeed() == 0) {
                state = TrainState.HALTED;
            } else {
                state = delay > DELAY_THRESHOLD_MINUTES ? TrainState.DELAYED : TrainState.ON_TIME;
            }
            train.applyTelemetry(packet, index, progress, atStation, delay, state);
            update = calculateAndSave(feed, monotonicTime(train, packet.timestamp()));
        }
        publishPending(feed);
        return update;
    }

    public ForecastUpdate recalculate(String trainNumber, LocalDateTime currentTime) {
        Objects.requireNonNull(currentTime);
        TrainFeed feed = requireTrain(trainNumber);
        Train train = feed.train;
        ForecastUpdate update;
        synchronized (train) {
            update = calculateAndSave(feed, monotonicTime(train, currentTime));
        }
        publishPending(feed);
        return update;
    }

    /** NFR 7.2: switches on timeout without requiring an incoming packet and refreshes stale ETAs. */
    public void checkTelemetryTimeouts(LocalDateTime currentTime) {
        Objects.requireNonNull(currentTime);
        for (TrainFeed feed : trains.values()) {
            Train train = feed.train;
            synchronized (train) {
                LocalDateTime now = monotonicTime(train, currentTime);
                if (!isStale(train, now)) {
                    continue;
                }
                Optional<ForecastUpdate> latest = repository.latest(train.trainNumber());
                if (train.currentStatus() == TrainState.DEAD_RECKONING && latest.isPresent()
                        && now.isBefore(latest.get().generatedAt().plusMinutes(1))) {
                    continue;
                }
                calculateAndSave(feed, now);
            }
            publishPending(feed);
        }
    }

    /** FR-5: refreshes every registered train whose timetable includes the affected section. */
    public int recalculateForSection(String sectionId, LocalDateTime currentTime) {
        List<Train> affected = trains.values().stream().map(feed -> feed.train)
                .filter(train -> train.sections().stream().anyMatch(section -> section.sectionId().equals(sectionId)))
                .sorted(Comparator.comparing(Train::trainNumber))
                .toList();
        for (Train train : affected) {
            recalculate(train.trainNumber(), currentTime);
        }
        return affected.size();
    }

    /** FR-6: returns the MAE in minutes and the number of matched forecasts. */
    public ForecastRepository.Accuracy computeMAE() {
        return repository.accuracy();
    }

    /** Creates a consistent read-only view for the dashboard. */
    public Optional<TrainView> view(String trainNumber) {
        TrainFeed feed = trains.get(trainNumber);
        if (feed == null) {
            return Optional.empty();
        }
        Train train = feed.train;
        synchronized (train) {
            List<StopView> stops = new ArrayList<>(train.schedule().size());
            for (ScheduleEntry stop : train.schedule()) {
                stops.add(new StopView(stop.station().stationCode(), stop.station().stationName(), stop.sta(),
                        stop.actualArrival()));
            }
            return Optional.of(new TrainView(train.trainName(), train.currentStatus(), train.currentSpeed(),
                    train.lastUpdated(), List.copyOf(stops), repository.latest(trainNumber).orElse(null)));
        }
    }

    private ForecastUpdate calculateAndSave(TrainFeed feed, LocalDateTime time) {
        Train train = feed.train;
        ETAStrategy strategy = liveStrategy;
        if (isStale(train, time)) {
            train.setCurrentStatus(TrainState.DEAD_RECKONING);
            strategy = fallbackStrategy;
        }
        ForecastUpdate update = new ForecastUpdate(train.trainNumber(), train.currentStatus(), time,
                strategy.calculateETA(train, time));
        repository.save(update, train.schedule());
        feed.pending.addLast(update);
        return update;
    }

    private LocalDateTime monotonicTime(Train train, LocalDateTime candidate) {
        return repository.latest(train.trainNumber())
                .map(update -> ForecastMath.later(candidate, update.generatedAt())).orElse(candidate);
    }

    private static boolean isStale(Train train, LocalDateTime time) {
        if (train.currentStatus() == TrainState.COMPLETED) {
            return false;
        }
        LocalDateTime lastFix = train.lastUpdated();
        LocalDateTime reference = lastFix == null ? train.schedule().get(0).std() : lastFix;
        return Duration.between(reference, time).compareTo(TELEMETRY_TIMEOUT) > 0;
    }

    /** Drains in commit order, without invoking external code under a train monitor. */
    private void publishPending(TrainFeed feed) {
        synchronized (feed.train) {
            if (feed.publishing) {
                return;
            }
            feed.publishing = true;
        }
        while (true) {
            ForecastUpdate update;
            synchronized (feed.train) {
                update = feed.pending.pollFirst();
                if (update == null) {
                    feed.publishing = false;
                    return;
                }
            }
            notifyObservers(update);
        }
    }

    private void notifyObservers(ForecastUpdate update) {
        for (DelayObserver observer : observers) {
            try {
                observer.onForecastUpdated(update);
            } catch (RuntimeException error) {
                LOGGER.log(System.Logger.Level.WARNING, "A forecast observer failed for " + update.trainNumber(),
                        error);
            }
        }
    }

    private TrainFeed requireTrain(String trainNumber) {
        TrainFeed feed = trainNumber == null ? null : trains.get(trainNumber);
        if (feed == null) {
            throw new IllegalArgumentException("Unknown train: " + trainNumber);
        }
        return feed;
    }

    private static void validateFields(TelemetryPacket packet) {
        if (packet == null || packet.packetId() == null || packet.packetId().isBlank()
                || packet.trainNumber() == null || packet.trainNumber().isBlank() || packet.timestamp() == null
                || packet.lastCrossedStationCode() == null || packet.lastCrossedStationCode().isBlank()
                || !Station.validCoordinates(packet.latitude(), packet.longitude())
                || !Double.isFinite(packet.instantSpeed()) || packet.instantSpeed() < 0
                || packet.instantSpeed() > 200) {
            throw new IllegalArgumentException("Telemetry requires valid identifiers, timestamp, coordinates and speed (0–200 km/h).");
        }
    }

    private static int findCrossedStop(List<ScheduleEntry> stops, int previous, String stationCode) {
        for (int i = Math.max(0, previous); i < stops.size(); i++) {
            if (stops.get(i).station().stationCode().equals(stationCode)) {
                return i;
            }
        }
        throw new IllegalArgumentException("Last crossed station is outside the remaining route: " + stationCode);
    }

    private static double runningDelay(TelemetryPacket packet, ScheduleEntry stop, List<ScheduleEntry> stops,
                                       int index, boolean finalStop, boolean atStation, double progress) {
        if (finalStop) {
            return minutesBetween(stop.sta(), packet.timestamp());
        }
        if (atStation) {
            double arrivalDelay = stop.actualArrival() == null ? 0 : minutesBetween(stop.sta(), stop.actualArrival());
            if (index == 0) {
                return minutesBetween(stop.std(), packet.timestamp());
            }
            return Math.max(arrivalDelay, minutesBetween(stop.std(), packet.timestamp()));
        }
        double scheduledRun = minutesBetween(stop.std(), stops.get(index + 1).sta());
        LocalDateTime expected = ForecastMath.plusMinutes(stop.std(), scheduledRun * progress);
        return minutesBetween(expected, packet.timestamp());
    }

    private static double distanceToStation(TelemetryPacket packet, Station station) {
        double latitudeKm = (packet.latitude() - station.latitude()) * 111.2;
        double longitudeKm = longitudeDelta(packet.longitude(), station.longitude())
                * 111.2 * Math.cos(Math.toRadians(station.latitude()));
        return Math.hypot(latitudeKm, longitudeKm);
    }

    /** Projects coordinates onto the section chord; route mileage supplies the distance for the predictor. */
    private static double projectProgress(TelemetryPacket packet, Station from, Station to) {
        double longitudeScale = Math.cos(Math.toRadians((from.latitude() + to.latitude()) / 2));
        double east = longitudeDelta(to.longitude(), from.longitude()) * longitudeScale;
        double north = to.latitude() - from.latitude();
        double packetEast = longitudeDelta(packet.longitude(), from.longitude()) * longitudeScale;
        double packetNorth = packet.latitude() - from.latitude();
        double lengthSquared = east * east + north * north;
        return lengthSquared == 0 ? 0 : Math.max(0, Math.min(1, (packetEast * east + packetNorth * north) / lengthSquared));
    }

    private static double longitudeDelta(double to, double from) {
        return Math.IEEEremainder(to - from, 360);
    }

    private static final class TrainFeed {
        private final Train train;
        private final ArrayDeque<ForecastUpdate> pending = new ArrayDeque<>();
        private boolean publishing;

        private TrainFeed(Train train) {
            this.train = train;
        }
    }

    public record StopView(String stationCode, String stationName, LocalDateTime sta, LocalDateTime actualArrival) {}
    public record TrainView(String trainName, TrainState state, double speed, LocalDateTime lastTelemetry,
                            List<StopView> stops, ForecastUpdate update) {}
}
