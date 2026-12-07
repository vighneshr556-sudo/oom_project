package simulation;

import engine.ForecastEngine;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import model.ExpressTrain;
import model.PassengerTrain;
import model.ScheduleEntry;
import model.Station;
import model.SuperfastTrain;
import model.TelemetryPacket;
import model.TrackSection;
import model.Train;

/** SRS 4.1: simulated Chennai–Bengaluru corridor. One wall-clock second advances three railway minutes. */
public final class TelemetrySimulator implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(TelemetrySimulator.class.getName());
    private final ForecastEngine engine;
    private final List<TrackSection> sections;
    private final List<Run> runs;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "telemetry-simulator");
        thread.setDaemon(true);
        return thread;
    });
    private volatile LocalDateTime now;
    private boolean started;
    private boolean closed;

    public TelemetrySimulator(ForecastEngine engine, LocalDateTime startTime) {
        this.engine = engine;
        now = startTime;
        List<Station> stations = List.of(
                new Station("MAS", "MGR Chennai Central", 13.0820, 80.2753),
                new Station("AJJ", "Arakkonam Junction", 13.0848, 79.6685),
                new Station("KPD", "Katpadi Junction", 12.9729, 79.1388),
                new Station("JTJ", "Jolarpettai Junction", 12.5728, 78.5737),
                new Station("KPN", "Kuppam", 12.7468, 78.3421),
                new Station("SBC", "KSR Bengaluru", 12.9782, 77.5699));
        sections = List.of(
                new TrackSection("MAS-AJJ", stations.get(0), stations.get(1), 69, 110, 86),
                new TrackSection("AJJ-KPD", stations.get(1), stations.get(2), 61, 110, 82),
                new TrackSection("KPD-JTJ", stations.get(2), stations.get(3), 84, 110, 84),
                new TrackSection("JTJ-KPN", stations.get(3), stations.get(4), 44, 100, 72),
                new TrackSection("KPN-SBC", stations.get(4), stations.get(5), 98, 110, 81));

        SuperfastTrain fast = new SuperfastTrain("12027", "Shatabdi Superfast",
                timetable("12027", stations, startTime, 2, new int[] {52, 43, 62, 34, 73}), sections);
        ExpressTrain express = new ExpressTrain("12609", "Intercity Express",
                timetable("12609", stations, startTime.plusMinutes(4), 3, new int[] {55, 47, 67, 37, 78}), sections);
        PassengerTrain local = new PassengerTrain("56001", "Local Passenger",
                timetable("56001", stations, startTime.plusMinutes(8), 4, new int[] {64, 57, 78, 44, 87}), sections);

        runs = List.of(new Run(fast, 23, false), new Run(express, 8, true), new Run(local, 2, false));
        for (Run run : runs) {
            engine.registerTrain(run.train);
        }
    }

    public List<TrackSection> sections() { return sections; }
    public LocalDateTime now() { return now; }

    public synchronized void start() {
        if (started || closed) {
            throw new IllegalStateException("The simulator has already been started or closed.");
        }
        started = true;
        executor.scheduleAtFixedRate(() -> {
            try {
                advance(3);
            } catch (RuntimeException error) {
                LOGGER.log(System.Logger.Level.ERROR, "Telemetry simulation failed.", error);
                throw error;
            }
        }, 0, 1, TimeUnit.SECONDS);
    }

    /** Advances the same driver used by the live dashboard, with a one-minute event resolution. */
    public synchronized void advance(int minutes) {
        if (closed || minutes < 0) {
            throw new IllegalArgumentException("Advance requires a running simulator and a nonnegative duration.");
        }
        for (int i = 0; i < minutes; i++) {
            LocalDateTime next = now.plusMinutes(1);
            for (Run run : runs) {
                step(run, next);
            }
            now = next;
            engine.checkTelemetryTimeouts(next);
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        executor.shutdownNow();
    }

    private static List<ScheduleEntry> timetable(String number, List<Station> stations, LocalDateTime origin,
                                                  int dwell, int[] runMinutes) {
        List<ScheduleEntry> result = new ArrayList<>();
        LocalDateTime arrival = origin;
        for (int i = 0; i < stations.size(); i++) {
            boolean last = i == stations.size() - 1;
            int halt = last ? 0 : dwell;
            LocalDateTime departure = arrival.plusMinutes(halt);
            result.add(new ScheduleEntry(number, stations.get(i), i + 1, arrival, departure, halt));
            if (!last) {
                arrival = departure.plusMinutes(runMinutes[i]);
            }
        }
        return List.copyOf(result);
    }

    private void step(Run run, LocalDateTime time) {
        ScheduleEntry origin = run.train.schedule().get(0);
        if (run.finished || time.isBefore(origin.sta())) {
            return;
        }
        if (run.readyAt == null) {
            run.readyAt = origin.std().plusMinutes(run.initialDelay);
            send(run, time, 0);
            return;
        }

        TrackSection section = sections.get(run.sectionIndex);
        TrackSection.Conditions conditions = section.conditions();
        ScheduleEntry from = run.train.schedule().get(run.sectionIndex);
        ScheduleEntry to = run.train.schedule().get(run.sectionIndex + 1);
        if (!run.moving) {
            if (time.isBefore(run.readyAt)) {
                send(run, time, 0);
                return;
            }
            run.moving = true;
            run.leftLate = Duration.between(from.std(), time).compareTo(Duration.ofMinutes(5)) > 0;
            if (run.demoBlackout && run.sectionIndex == 1) {
                run.blackoutUntil = time.plusMinutes(15);
            }
            send(run, time, sectionSpeed(run, section, conditions, from, to));
            return;
        }

        double speed = sectionSpeed(run, section, conditions, from, to);
        run.distanceKm += speed / 60 / conditions.congestionFactor();
        if (run.distanceKm < section.distanceKm()) {
            if (run.blackoutUntil == null || !time.isBefore(run.blackoutUntil)) {
                send(run, time, speed);
            }
            return;
        }
        run.sectionIndex++;
        run.distanceKm = 0;
        run.moving = false;
        run.finished = run.sectionIndex == sections.size();
        run.readyAt = time.plusMinutes(to.minHaltMinutes());
        send(run, time, 0);
    }

    private static double sectionSpeed(Run run, TrackSection section, TrackSection.Conditions conditions,
                                       ScheduleEntry from, ScheduleEntry to) {
        double scheduled = Duration.between(from.std(), to.sta()).toMinutes();
        double minimum = section.distanceKm() / section.speedLimit(conditions) * 60;
        double recovery = run.leftLate ? Math.max(0, scheduled - minimum) * run.train.getRecoveryFactor() : 0;
        return section.distanceKm() / Math.max(minimum, scheduled - recovery) * 60;
    }

    private void send(Run run, LocalDateTime time, double speed) {
        Station crossed = run.train.schedule().get(run.sectionIndex).station();
        double latitude = crossed.latitude();
        double longitude = crossed.longitude();
        if (run.moving) {
            TrackSection section = sections.get(run.sectionIndex);
            double fraction = run.distanceKm / section.distanceKm();
            latitude += (section.destinationStation().latitude() - latitude) * fraction;
            longitude += (section.destinationStation().longitude() - longitude) * fraction;
        }
        engine.acceptTelemetry(new TelemetryPacket(run.train.trainNumber() + "-" + time, run.train.trainNumber(),
                time, latitude, longitude, speed, crossed.stationCode()));
    }

    private static final class Run {
        private final Train train;
        private final int initialDelay;
        private final boolean demoBlackout;
        private int sectionIndex;
        private double distanceKm;
        private LocalDateTime readyAt;
        private LocalDateTime blackoutUntil;
        private boolean moving;
        private boolean leftLate;
        private boolean finished;

        private Run(Train train, int initialDelay, boolean demoBlackout) {
            this.train = train;
            this.initialDelay = initialDelay;
            this.demoBlackout = demoBlackout;
        }
    }
}
