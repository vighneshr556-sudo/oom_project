package service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import engine.ForecastEngine;
import model.TrackSection;
import service.AdminAuthenticator.AdminSession;

/** FR-5 and NFR 7.1: role-protected disruption updates and immediate route-wide recalculation. */
public final class DisruptionService {
    private final ForecastEngine engine;
    private final AdminAuthenticator authenticator;
    private final Map<String, TrackSection> sections;

    public DisruptionService(ForecastEngine engine, AdminAuthenticator authenticator, List<TrackSection> sections) {
        this.engine = engine;
        this.authenticator = authenticator;
        this.sections = sections.stream().collect(Collectors.toUnmodifiableMap(TrackSection::sectionId,
                Function.identity()));
    }

    /** Applies both values atomically. Use 1.0 and null to remove a disruption. */
    public synchronized int applyDisruption(AdminSession session, String sectionId, double congestionFactor,
                                            Double speedRestriction, LocalDateTime currentTime) {
        authenticator.requireAdmin(session);
        if (currentTime == null) {
            throw new IllegalArgumentException("The disruption requires a timestamp.");
        }
        TrackSection section = sections.get(sectionId);
        if (section == null) {
            throw new IllegalArgumentException("Unknown section: " + sectionId);
        }
        section.updateConditions(congestionFactor, speedRestriction);
        return engine.recalculateForSection(sectionId, currentTime);
    }

    public ForecastRepository.Accuracy accuracy(AdminSession session) {
        authenticator.requireAdmin(session);
        return engine.computeMAE();
    }
}
