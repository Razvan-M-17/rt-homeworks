package ssatr.tracker;

import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import ssatr.tracker.Models.TrackSnapshot;

/**
 * MQTT spre placă:
 *   commands  Java → ESP32   UPDATE;linie;statie;metri;nivel
 *   events    ESP32 → Java   BOARD  (confirmare urcare)
 */
public final class MqttBridge implements AutoCloseable {

    private final MqttClient client;
    private volatile String lastPayload = "";

    public MqttBridge(Consumer<String> onBoardEvent) throws Exception {
        String clientId = Config.STUDENT + "-tracker-java-" + System.currentTimeMillis();
        client = new MqttClient(Config.MQTT_BROKER, clientId, new MemoryPersistence());
        client.setCallback(new MqttCallback() {
            @Override
            public void connectionLost(Throwable cause) {
                System.out.println("[mqtt] conexiune pierdută: " + cause.getMessage());
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                String text = new String(message.getPayload(), StandardCharsets.UTF_8).trim();
                System.out.println("[mqtt] eveniment de pe placă: " + text);
                if (text.startsWith("BOARD") || text.contains(";BOARD")) {
                    onBoardEvent.accept(text);
                }
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {}
        });

        MqttConnectOptions opts = new MqttConnectOptions();
        opts.setCleanSession(true);
        opts.setAutomaticReconnect(true);
        client.connect(opts);
        client.subscribe(Config.eventsTopic(), 1);
        System.out.println("[mqtt] conectat, abonat la " + Config.eventsTopic());
    }

    /** Publică starea către placă doar dacă s-a schimbat (evită spam). */
    public synchronized void publishSnapshot(TrackSnapshot snap) throws Exception {
        String line = snap.target() == null ? "-" : snap.target().line().line();
        String stop = snap.target() == null ? "-" : snap.target().stop().name().replace(';', ',');
        String meters = snap.distanceM() == null ? "-" : String.valueOf(Math.round(snap.distanceM()));
        String level = snap.proximity().name();

        // UPDATE;linie;statie;metri;nivel
        String payload = "UPDATE;" + line + ";" + stop + ";" + meters + ";" + level;
        if (payload.equals(lastPayload)) {
            return;
        }
        lastPayload = payload;

        MqttMessage msg = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
        msg.setQos(1);
        client.publish(Config.commandsTopic(), msg);
        System.out.printf("[mqtt] → placă  %s  (vehicul %s)%n",
                payload,
                snap.nearest() == null ? "-" : snap.nearest().label());
    }

    public void publishIdle() throws Exception {
        lastPayload = "";
        MqttMessage msg = new MqttMessage("UPDATE;-;-;-;NONE".getBytes(StandardCharsets.UTF_8));
        msg.setQos(1);
        client.publish(Config.commandsTopic(), msg);
    }

    @Override
    public void close() {
        try {
            if (client != null && client.isConnected()) {
                client.disconnect();
            }
            if (client != null) {
                client.close();
            }
        } catch (Exception ignored) {}
    }
}
