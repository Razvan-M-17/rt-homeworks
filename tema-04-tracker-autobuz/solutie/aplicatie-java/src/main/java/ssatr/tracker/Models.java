package ssatr.tracker;

import java.util.ArrayList;
import java.util.List;

public final class Models {

    public record Direction(String tripId, int directionId, String headsign) {}

    public record LineInfo(int routeId, String line, String name, String type, List<Direction> directions) {
        @Override
        public String toString() {
            return line + " — " + name + " (" + type + ", route_id=" + routeId + ")";
        }
    }

    public record Stop(int id, String name, double lat, double lon) {
        @Override
        public String toString() {
            return id + "  " + name;
        }
    }

    public record DirectionStops(Direction direction, List<Stop> stops) {}

    public record LineDetail(int routeId, String line, List<DirectionStops> directions) {}

    public record Vehicle(
            int id,
            String label,
            Integer routeId,
            String tripId,
            String line,
            double lat,
            double lon,
            double speed,
            String timestamp,
            int age
    ) {}

    public record WatchTarget(LineInfo line, Direction direction, Stop stop) {}

    public record TrackSnapshot(
            WatchTarget target,
            Vehicle nearest,
            Double distanceM,
            Proximity proximity
    ) {}

    private Models() {}

    public static List<Stop> copyStops(List<Stop> stops) {
        return new ArrayList<>(stops);
    }
}
