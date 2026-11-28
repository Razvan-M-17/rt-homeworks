// Tracker personal de autobuz pe ESP32-C3 Super Mini.
//
//   ISR BOOT ----+
//                +--(coadă)--> task sporadic --> publică events: BOARD
//   MQTT UPDATE -+
//   (commands)   |
//                v
//         [ stare proximitate ] <-- mutex
//                |
//                v
//         task periodic LED (clipit după nivel)
//
// Mesaj de la Java (commands):
//   UPDATE;linie;statie;metri;nivel
//   nivel = NONE | FAR | MID | NEAR | HERE
//
// Mesaj spre Java (events):
//   BOARD   (utilizatorul a urcat; apăsare BOOT)
//
// Placa: ESP32C3 Dev Module, USB CDC On Boot: Enabled. Serial: 115200.

#include "config.h"
#include "connection.h"

#include <string.h>

enum Level { LVL_NONE, LVL_FAR, LVL_MID, LVL_NEAR, LVL_HERE };

struct TrackerState {
    Level level;
    int distance_m;     // -1 = necunoscut
    bool boarded;       // true după confirmarea BOOT
};

struct Press {
    uint32_t at_ms;
};

static TrackerState g_state = {LVL_NONE, -1, false};
static SemaphoreHandle_t g_mutex = NULL;
static QueueHandle_t g_button_queue = NULL;

static Level parse_level(const char* s) {
    if (strcmp(s, "FAR") == 0) return LVL_FAR;
    if (strcmp(s, "MID") == 0) return LVL_MID;
    if (strcmp(s, "NEAR") == 0) return LVL_NEAR;
    if (strcmp(s, "HERE") == 0) return LVL_HERE;
    return LVL_NONE;
}

// Perioada de clipit (ms) după nivel. 0 = stins, 0xFFFF = aprins continuu.
static uint32_t blink_period_ms(Level level) {
    switch (level) {
        case LVL_FAR:  return 1000;
        case LVL_MID:  return 400;
        case LVL_NEAR: return 150;
        case LVL_HERE: return 0xFFFF;  // solid ON
        default:       return 0;       // solid OFF
    }
}

// Task periodic: conduce LED-ul după nivelul de proximitate.
static void led_task(void* arg) {
    (void)arg;
    TickType_t last = xTaskGetTickCount();
    bool on = false;
    uint32_t phase_ms = 0;
    Level last_level = LVL_NONE;

    for (;;) {
        xSemaphoreTake(g_mutex, portMAX_DELAY);
        Level level = g_state.level;
        bool boarded = g_state.boarded;
        xSemaphoreGive(g_mutex);

        if (boarded) {
            // după urcare: LED stins
            digitalWrite(LED_PIN, HIGH);
            on = false;
            phase_ms = 0;
        } else {
            uint32_t period = blink_period_ms(level);
            if (period != blink_period_ms(last_level)) {
                // nivel nou: repornește imediat tiparul, nu aștepta perioada veche
                phase_ms = 0;
                on = !on;
                digitalWrite(LED_PIN, on ? LOW : HIGH);
            }
            if (period == 0) {
                digitalWrite(LED_PIN, HIGH);  // stins
                on = false;
                phase_ms = 0;
            } else if (period == 0xFFFF) {
                digitalWrite(LED_PIN, LOW);   // aprins
                on = true;
                phase_ms = 0;
            } else {
                digitalWrite(LED_PIN, on ? LOW : HIGH);
                phase_ms += LED_PERIOD_MS;
                if (phase_ms >= period) {
                    phase_ms = 0;
                    on = !on;
                }
            }
        }
        last_level = level;

        xTaskDelayUntil(&last, pdMS_TO_TICKS(LED_PERIOD_MS));
    }
}

// Task sporadic: acceptă apăsări BOOT cu interval minim și publică BOARD.
static void button_task(void* arg) {
    (void)arg;
    bool any = false;
    uint32_t last_ms = 0;

    for (;;) {
        Press p;
        xQueueReceive(g_button_queue, &p, portMAX_DELAY);

        if (any && (p.at_ms - last_ms) < MIN_INTERARRIVAL_MS) {
            Serial.printf("[buton] RESPINSĂ (%lu ms)\n", (unsigned long)(p.at_ms - last_ms));
            continue;
        }
        any = true;
        last_ms = p.at_ms;

        xSemaphoreTake(g_mutex, portMAX_DELAY);
        g_state.boarded = true;
        g_state.level = LVL_NONE;
        xSemaphoreGive(g_mutex);

        // publică după eliberarea mutexului
        char msg[64];
        snprintf(msg, sizeof(msg), "%s;%lld;BOARD", DEVICE_ID, (long long)epoch_ms());
        mqtt_publish("events", msg);
        Serial.println("[buton] ACCEPTATĂ: BOARD publicat");
    }
}

void IRAM_ATTR button_isr(void) {
    Press press = {(uint32_t)(xTaskGetTickCountFromISR() * portTICK_PERIOD_MS)};
    BaseType_t woken = pdFALSE;
    xQueueSendFromISR(g_button_queue, &press, &woken);
    portYIELD_FROM_ISR(woken);
}

// MQTT commands: UPDATE;linie;statie;metri;nivel
void command_received(const char* text) {
    Serial.printf("[mqtt] comandă: %s\n", text);

    if (strncmp(text, "UPDATE;", 7) != 0) {
        return;
    }

    // PARSE: câmpuri separate prin ';'
    char buf[COMMAND_MAX_LEN];
    strncpy(buf, text, sizeof(buf) - 1);
    buf[sizeof(buf) - 1] = '\0';

    char* save = NULL;
    char* tok = strtok_r(buf, ";", &save);  // UPDATE
    tok = strtok_r(NULL, ";", &save);       // linie
    tok = strtok_r(NULL, ";", &save);       // stație
    char* meters_s = strtok_r(NULL, ";", &save);
    char* level_s = strtok_r(NULL, ";", &save);
    if (level_s == NULL) {
        Serial.println("[mqtt] UPDATE invalid");
        return;
    }

    int meters = -1;
    if (meters_s != NULL && strcmp(meters_s, "-") != 0) {
        meters = atoi(meters_s);
    }
    Level level = parse_level(level_s);

    xSemaphoreTake(g_mutex, portMAX_DELAY);
    // o nouă urmărire anulează starea „boarded”
    g_state.boarded = false;
    g_state.level = level;
    g_state.distance_m = meters;
    xSemaphoreGive(g_mutex);

    Serial.printf("[tracker] nivel=%s dist=%d m\n", level_s, meters);
}

void setup() {
    Serial.begin(115200);
    Serial.setTxTimeoutMs(0);
    uint32_t t = millis();
    while (!Serial && millis() - t < 3000) delay(10);
    delay(200);
    Serial.println();
    Serial.printf("=== tema 04 tracker: STUDENT %s, DEVICE_ID %s ===\n", STUDENT, DEVICE_ID);

    pinMode(LED_PIN, OUTPUT);
    digitalWrite(LED_PIN, HIGH);
    pinMode(BUTTON_PIN, INPUT_PULLUP);

    wifi_connect();
    time_sync();

    g_mutex = xSemaphoreCreateMutex();
    g_button_queue = xQueueCreate(10, sizeof(Press));

    mqtt_start();

    // Rate Monotonic: LED (50 ms) mai prioritar decât sporadicul pe eveniment
    xTaskCreate(led_task, "led", 4096, NULL, 4, NULL);
    xTaskCreate(button_task, "buton", 4096, NULL, 5, NULL);
    attachInterrupt(digitalPinToInterrupt(BUTTON_PIN), button_isr, FALLING);
}

void loop() {
    delay(1000);
}
