package ssatr.tracker;

/**
 * Nivelul de proximitate trimis plăcii (câmpul din mesajul MQTT UPDATE).
 * Pragurile sunt alese pentru o stație urbană tipică.
 */
public enum Proximity {
    NONE,   // niciun vehicul pe linie
    FAR,    // > 800 m
    MID,    // 300–800 m
    NEAR,   // 80–300 m
    HERE;   // < 80 m

    public static Proximity fromMeters(Double meters) {
        if (meters == null) return NONE;
        if (meters < 80) return HERE;
        if (meters < 300) return NEAR;
        if (meters < 800) return MID;
        return FAR;
    }
}
