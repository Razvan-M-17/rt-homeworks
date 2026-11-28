// Setările tracker-ului de autobuz.
// Wi-Fi: acasă puneți rețeaua voastră; înainte de commit reveniți la iot-demo.
// Secretele RabbitMQ / API NU sunt pe placă — doar pe aplicația Java.

#pragma once

#include <Arduino.h>

// Rețeaua personală se pune în config.local.h (ignorat de git), nu aici:
//   cp config.local.h.example config.local.h
#if __has_include("config.local.h")
#include "config.local.h"
#endif

#ifndef WIFI_SSID_VALUE
#define WIFI_SSID_VALUE "iot-demo"
#endif
#ifndef WIFI_PASSWORD_VALUE
#define WIFI_PASSWORD_VALUE "demo123!"
#endif

const char* const WIFI_SSID = WIFI_SSID_VALUE;
const char* const WIFI_PASSWORD = WIFI_PASSWORD_VALUE;

const char* const BROKER_URI = "mqtt://control.aut.utcluj.ro:11188";
const char* const NTP_SERVER = "pool.ntp.org";

// Identic cu STUDENT din secrets.properties al aplicației Java
const char* const STUDENT = "mitroescu-razvan-catalin";

extern const char* const DEVICE_ID;

const int BUTTON_PIN = 9;  // BOOT: LOW când e apăsat
const int LED_PIN = 8;     // LED albastru: aprins pe LOW

// perioadele taskurilor
const uint32_t LED_PERIOD_MS = 50;           // taskul LED: rezoluție fină pentru clipit
const uint32_t MIN_INTERARRIVAL_MS = 1000;   // task sporadic: debounce BOOT

inline void make_topic(char* buf, size_t size, const char* kind) {
    snprintf(buf, size, "ssatr/%s/devices/%s/%s", STUDENT, DEVICE_ID, kind);
}
