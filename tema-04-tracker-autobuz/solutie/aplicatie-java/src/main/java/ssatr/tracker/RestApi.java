package ssatr.tracker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.time.Duration;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import ssatr.tracker.Models.Direction;
import ssatr.tracker.Models.DirectionStops;
import ssatr.tracker.Models.LineDetail;
import ssatr.tracker.Models.LineInfo;
import ssatr.tracker.Models.Stop;

/** Client HTTP pentru API-ul CTP Cluj live (linii și stații). */
public final class RestApi {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final String base;
    private final String apiKey;

    public RestApi(String base, String apiKey) {
        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        this.apiKey = apiKey;
    }

    public List<LineInfo> fetchLines() throws Exception {
        JSONObject root = getJson("/api/lines");
        JSONArray lines = root.getJSONArray("lines");
        List<LineInfo> result = new ArrayList<>();
        for (int i = 0; i < lines.length(); i++) {
            JSONObject o = lines.getJSONObject(i);
            List<Direction> dirs = new ArrayList<>();
            JSONArray darr = o.optJSONArray("directions");
            if (darr != null) {
                for (int j = 0; j < darr.length(); j++) {
                    JSONObject d = darr.getJSONObject(j);
                    dirs.add(new Direction(
                            d.optString("trip_id", ""),
                            d.optInt("direction_id", j),
                            d.optString("headsign", "")));
                }
            }
            result.add(new LineInfo(
                    o.getInt("route_id"),
                    o.optString("line", "?"),
                    o.optString("name", ""),
                    o.optString("type", ""),
                    dirs));
        }
        return result;
    }

    public LineDetail fetchLine(int routeId) throws Exception {
        JSONObject root = getJson("/api/line?route_id=" + routeId);
        List<DirectionStops> dirs = new ArrayList<>();
        JSONArray darr = root.getJSONArray("directions");
        for (int i = 0; i < darr.length(); i++) {
            JSONObject d = darr.getJSONObject(i);
            Direction direction = new Direction(
                    d.optString("trip_id", ""),
                    d.optInt("direction_id", i),
                    d.optString("headsign", ""));
            List<Stop> stops = new ArrayList<>();
            JSONArray sarr = d.getJSONArray("stops");
            for (int j = 0; j < sarr.length(); j++) {
                JSONObject s = sarr.getJSONObject(j);
                stops.add(new Stop(
                        s.getInt("id"),
                        s.optString("name", "?"),
                        s.getDouble("lat"),
                        s.getDouble("lon")));
            }
            dirs.add(new DirectionStops(direction, stops));
        }
        return new LineDetail(root.getInt("route_id"), root.optString("line", "?"), dirs);
    }

    private JSONObject getJson(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                .header("X-API-Key", apiKey)
                .timeout(Duration.ofSeconds(15))  // nu aștepta la nesfârșit un server blocat
                .GET()
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("HTTP " + response.statusCode() + " la " + path + ": " + response.body());
        }
        return new JSONObject(response.body());
    }
}
