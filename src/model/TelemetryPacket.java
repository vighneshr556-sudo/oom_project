package model;

import java.time.LocalDateTime;

/** FR-2 and SRS 5.3: a received fix, validated before the engine applies it. */
public record TelemetryPacket(String packetId, String trainNumber, LocalDateTime timestamp, double latitude,
                              double longitude, double instantSpeed, String lastCrossedStationCode) {}
