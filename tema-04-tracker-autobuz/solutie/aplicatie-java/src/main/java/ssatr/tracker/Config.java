package ssatr.tracker;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Setări publice + secrete citite din variabile de mediu sau din secrets.properties.
 * Nu puneți cheia API / parola RabbitMQ în acest fișier.
 */
public final class Config {

    public static final String STUDENT;
    public static final String DEVICE_ID;
    public static final String URL_APLICATIE;
    public static final String CHEIE_API;
    public static final String RABBIT_HOST;
    public static final int RABBIT_PORT;
    public static final String RABBIT_USER;
    public static final String RABBIT_PASS;
    public static final String MQTT_BROKER;
    public static final String VEHICLES_EXCHANGE = "cluj.vehicles";

    static {
        Properties p = loadSecrets();
        STUDENT = req(p, "STUDENT");
        DEVICE_ID = req(p, "DEVICE_ID");
        URL_APLICATIE = req(p, "URL_APLICATIE");
        CHEIE_API = req(p, "CHEIE_API");
        RABBIT_HOST = req(p, "RABBIT_HOST");
        RABBIT_PORT = Integer.parseInt(req(p, "RABBIT_PORT"));
        RABBIT_USER = req(p, "RABBIT_USER");
        RABBIT_PASS = req(p, "RABBIT_PASS");
        MQTT_BROKER = req(p, "MQTT_BROKER");
    }

    public static String commandsTopic() {
        return "ssatr/" + STUDENT + "/devices/" + DEVICE_ID + "/commands";
    }

    public static String eventsTopic() {
        return "ssatr/" + STUDENT + "/devices/" + DEVICE_ID + "/events";
    }

    private static Properties loadSecrets() {
        Properties p = new Properties();
        Path file = Path.of("secrets.properties");
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Nu pot citi secrets.properties: " + e.getMessage(), e);
            }
        }
        // variabilele de mediu au prioritate
        overlayEnv(p, "STUDENT", "DEVICE_ID", "URL_APLICATIE", "CHEIE_API",
                "RABBIT_HOST", "RABBIT_PORT", "RABBIT_USER", "RABBIT_PASS", "MQTT_BROKER");
        return p;
    }

    private static void overlayEnv(Properties p, String... keys) {
        for (String key : keys) {
            String v = System.getenv(key);
            if (v != null && !v.isBlank()) {
                p.setProperty(key, v);
            }
        }
    }

    private static String req(Properties p, String key) {
        String v = p.getProperty(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException(
                    "Lipsește " + key + ". Copiați secrets.properties.example ca secrets.properties "
                            + "sau setați variabila de mediu " + key + ".");
        }
        return v.trim();
    }

    private Config() {}
}
