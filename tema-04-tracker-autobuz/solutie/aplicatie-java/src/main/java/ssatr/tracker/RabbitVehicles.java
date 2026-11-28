package ssatr.tracker;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import ssatr.tracker.Models.Vehicle;

/** Consumator pe exchange-ul fanout cluj.vehicles, cu coadă proprie. */
public final class RabbitVehicles implements AutoCloseable {

    private final Connection connection;
    private final Channel channel;

    public RabbitVehicles(Consumer<Vehicle> onVehicle) throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(Config.RABBIT_HOST);
        factory.setPort(Config.RABBIT_PORT);
        factory.setUsername(Config.RABBIT_USER);
        factory.setPassword(Config.RABBIT_PASS);

        connection = factory.newConnection();
        channel = connection.createChannel();

        String exchange = Config.VEHICLES_EXCHANGE;
        channel.exchangeDeclare(exchange, "fanout"); // nedurabil, ca pe broker
        String queue = channel.queueDeclare().getQueue();
        channel.queueBind(queue, exchange, "");

        channel.basicConsume(queue, true, (tag, message) -> {
            try {
                String json = new String(message.getBody(), StandardCharsets.UTF_8);
                Vehicle v = parse(json);
                if (v != null) {
                    onVehicle.accept(v);
                }
            } catch (Exception e) {
                System.err.println("[rabbit] mesaj ignorat: " + e.getMessage());
            }
        }, tag -> { });

        System.out.println("[rabbit] coadă proprie legată de " + exchange);
    }

    static Vehicle parse(String json) {
        JSONObject o = new JSONObject(json);
        if (!o.has("id") || !o.has("lat") || !o.has("lon")) {
            return null;
        }
        Integer routeId = o.has("route_id") && !o.isNull("route_id") ? o.getInt("route_id") : null;
        String tripId = o.has("trip_id") && !o.isNull("trip_id") ? o.optString("trip_id", null) : null;
        return new Vehicle(
                o.getInt("id"),
                o.optString("label", "?"),
                routeId,
                tripId,
                o.optString("line", "?"),
                o.getDouble("lat"),
                o.getDouble("lon"),
                o.optDouble("speed", 0),
                o.optString("timestamp", ""),
                o.optInt("age", 0));
    }

    @Override
    public void close() {
        try {
            if (channel != null) channel.close();
        } catch (Exception ignored) {}
        try {
            if (connection != null) connection.close();
        } catch (Exception ignored) {}
    }
}
