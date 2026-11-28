package ssatr.tracker;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import ssatr.tracker.Models.TrackSnapshot;
import ssatr.tracker.Models.Vehicle;
import ssatr.tracker.Models.WatchTarget;

/**
 * Ține ultima poziție a fiecărui vehicul (cheie = id) și calculează
 * vehiculul cel mai apropiat de stația urmărită.
 */
public final class VehicleTracker {

    private final Map<Integer, Vehicle> byId = new ConcurrentHashMap<>();
    private volatile WatchTarget target;
    private volatile TrackSnapshot lastSnapshot =
            new TrackSnapshot(null, null, null, Proximity.NONE);

    public void setTarget(WatchTarget target) {
        this.target = target;
        recompute();
    }

    public WatchTarget getTarget() {
        return target;
    }

    public TrackSnapshot getSnapshot() {
        return lastSnapshot;
    }

    /** Actualizează flota cu un mesaj RabbitMQ (un vehicul). */
    public void onVehicle(Vehicle v) {
        byId.put(v.id(), v);
        WatchTarget t = target;
        if (t != null && v.routeId() != null && v.routeId() == t.line().routeId()) {
            recompute();
        }
    }

    private synchronized void recompute() {
        WatchTarget t = target;
        if (t == null) {
            lastSnapshot = new TrackSnapshot(null, null, null, Proximity.NONE);
            return;
        }

        Vehicle best = null;
        double bestDist = Double.POSITIVE_INFINITY;

        for (Vehicle v : byId.values()) {
            if (v.routeId() == null || v.routeId() != t.line().routeId()) {
                continue;
            }
            // preferă sensul ales când trip_id e disponibil
            String wantTrip = t.direction().tripId();
            if (wantTrip != null && !wantTrip.isBlank()
                    && v.tripId() != null && !v.tripId().isBlank()
                    && !wantTrip.equals(v.tripId())) {
                continue;
            }
            // ignoră poziții prea vechi (> 3 min)
            if (v.age() > 180) {
                continue;
            }
            double d = Geo.meters(v.lat(), v.lon(), t.stop().lat(), t.stop().lon());
            if (d < bestDist) {
                bestDist = d;
                best = v;
            }
        }

        Double meters = best == null ? null : bestDist;
        lastSnapshot = new TrackSnapshot(t, best, meters, Proximity.fromMeters(meters));
    }
}
