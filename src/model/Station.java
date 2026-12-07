package model;

/** FR-1: a route station and its coordinates in decimal degrees. */
public record Station(String stationCode, String stationName, double latitude, double longitude) {
    public Station {
        if (stationCode == null || stationCode.isBlank() || stationName == null || stationName.isBlank()) {
            throw new IllegalArgumentException("Station code and name are required.");
        }
        if (!validCoordinates(latitude, longitude)) {
            throw new IllegalArgumentException("Invalid station coordinates.");
        }
    }

    public static boolean validCoordinates(double latitude, double longitude) {
        return Double.isFinite(latitude) && Math.abs(latitude) <= 90
                && Double.isFinite(longitude) && Math.abs(longitude) <= 180;
    }
}
