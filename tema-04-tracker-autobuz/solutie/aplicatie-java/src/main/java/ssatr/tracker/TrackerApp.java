package ssatr.tracker;

import java.util.List;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;

import ssatr.tracker.Models.DirectionStops;
import ssatr.tracker.Models.LineDetail;
import ssatr.tracker.Models.LineInfo;
import ssatr.tracker.Models.Stop;
import ssatr.tracker.Models.TrackSnapshot;
import ssatr.tracker.Models.WatchTarget;

/**
 * Tracker personal de autobuz: alege linia și stația, urmărește flota din RabbitMQ
 * și trimite proximitatea pe MQTT către ESP32. Confirmarea BOOT vine pe events.
 */
public final class TrackerApp {

    public static void main(String[] args) {
        try {
            run();
        } catch (Exception e) {
            System.err.println();
            System.err.println("Eroare: " + e.getMessage());
            System.err.println("Verificați valorile din secrets.properties (CHEIE_API, RABBIT_USER/PASS,\n"
                    + "MQTT_BROKER, DEVICE_ID) și că placa este pornită.\n"
                    + "Cheie API greșită → HTTP 401; cont RabbitMQ greșit → ACCESS_REFUSED.");
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        System.out.println("=== Tema 04 – Tracker personal de autobuz ===");
        System.out.println("STUDENT=" + Config.STUDENT + "  DEVICE_ID=" + Config.DEVICE_ID);

        RestApi api = new RestApi(Config.URL_APLICATIE, Config.CHEIE_API);
        VehicleTracker tracker = new VehicleTracker();
        AtomicBoolean boarded = new AtomicBoolean(false);

        try (RabbitVehicles rabbit = new RabbitVehicles(tracker::onVehicle);
             MqttBridge mqtt = new MqttBridge(text -> {
                 boarded.set(true);
                 System.out.println(">>> Confirmare urcare (BOOT) primită: " + text);
             });
             Scanner in = new Scanner(System.in)) {

            List<LineInfo> lines = api.fetchLines();
            System.out.println("Am încărcat " + lines.size() + " linii.");

            LineInfo line = pickLine(in, lines);
            LineDetail detail = api.fetchLine(line.routeId());
            DirectionStops dir = pickDirection(in, detail);
            Stop stop = pickStop(in, dir.stops());

            WatchTarget target = new WatchTarget(line, dir.direction(), stop);
            tracker.setTarget(target);
            boarded.set(false);

            System.out.println();
            System.out.println("Urmăresc linia " + line.line()
                    + " → " + dir.direction().headsign()
                    + ", stația \"" + stop.name() + "\".");
            System.out.println("LED-ul plăcii arată cât de aproape e autobuzul.");
            System.out.println("Apăsați BOOT pe placă când urcați. Ctrl+C pentru oprire.");
            System.out.println();

            Proximity lastPrinted = null;
            while (!boarded.get()) {
                TrackSnapshot snap = tracker.getSnapshot();
                mqtt.publishSnapshot(snap);

                if (snap.proximity() != lastPrinted) {
                    lastPrinted = snap.proximity();
                    if (snap.nearest() == null) {
                        System.out.println("[tracker] niciun vehicul pe linie încă (aștept RabbitMQ)...");
                    } else {
                        System.out.printf("[tracker] cel mai aproape: #%s  %.0f m  %s%n",
                                snap.nearest().label(),
                                snap.distanceM(),
                                snap.proximity());
                    }
                }
                Thread.sleep(1000);
            }

            System.out.println("Urcare confirmată. Opresc urmărirea.");
            mqtt.publishIdle();
        }
    }

    private static LineInfo pickLine(Scanner in, List<LineInfo> lines) {
        while (true) {
            System.out.print("Număr linie (ex. 24B) sau parte din nume: ");
            String q = in.nextLine().trim().toLowerCase();
            List<LineInfo> matches = lines.stream()
                    .filter(l -> l.line().toLowerCase().equals(q)
                            || l.name().toLowerCase().contains(q)
                            || l.line().toLowerCase().contains(q))
                    .toList();
            if (matches.isEmpty()) {
                System.out.println("Nicio linie găsită.");
                continue;
            }
            if (matches.size() == 1) {
                System.out.println("Ales: " + matches.get(0));
                return matches.get(0);
            }
            for (int i = 0; i < matches.size(); i++) {
                System.out.println("  " + (i + 1) + ") " + matches.get(i));
            }
            System.out.print("Alege index: ");
            int idx = parseIndex(in.nextLine(), matches.size());
            if (idx >= 0) return matches.get(idx);
        }
    }

    private static DirectionStops pickDirection(Scanner in, LineDetail detail) {
        List<DirectionStops> dirs = detail.directions();
        if (dirs.size() == 1) {
            System.out.println("Sens: " + dirs.get(0).direction().headsign());
            return dirs.get(0);
        }
        for (int i = 0; i < dirs.size(); i++) {
            System.out.println("  " + (i + 1) + ") " + dirs.get(i).direction().headsign()
                    + " (" + dirs.get(i).stops().size() + " stații)");
        }
        while (true) {
            System.out.print("Alege sensul: ");
            int idx = parseIndex(in.nextLine(), dirs.size());
            if (idx >= 0) return dirs.get(idx);
        }
    }

    private static Stop pickStop(Scanner in, List<Stop> stops) {
        for (int i = 0; i < stops.size(); i++) {
            System.out.println("  " + (i + 1) + ") " + stops.get(i).name());
        }
        while (true) {
            System.out.print("Alege stația (index sau nume): ");
            String raw = in.nextLine().trim();
            int idx = parseIndex(raw, stops.size());
            if (idx >= 0) return stops.get(idx);
            String q = raw.toLowerCase();
            List<Stop> matches = stops.stream()
                    .filter(s -> s.name().toLowerCase().contains(q))
                    .toList();
            if (matches.size() == 1) return matches.get(0);
            if (matches.isEmpty()) System.out.println("Nicio stație.");
            else System.out.println("Prea multe potriviri; folosiți indexul.");
        }
    }

    private static int parseIndex(String raw, int size) {
        try {
            int n = Integer.parseInt(raw.trim());
            if (n >= 1 && n <= size) return n - 1;
        } catch (NumberFormatException ignored) {}
        return -1;
    }
}
