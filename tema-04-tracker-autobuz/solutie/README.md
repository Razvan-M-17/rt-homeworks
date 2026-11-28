# Soluție Tema 04 – Tracker personal de autobuz

## Ce face sistemul

1. În aplicația Java alegeți **linia**, **sensul** și **stația** din datele reale CTP Cluj.
2. Java consumă pozițiile din RabbitMQ (`cluj.vehicles`, coadă proprie) și calculează
   distanța Haversine până la cel mai apropiat vehicul de pe linie.
3. Pe MQTT trimite plăcii nivelul de proximitate; **LED-ul** clipeste mai rapid pe măsură
   ce autobuzul se apropie.
4. Când urcați, apăsați **BOOT**: placa publică `BOARD`, iar Java oprește urmărirea.

```mermaid
flowchart LR
  CTP["CTP Cluj live"] -->|REST linii/stații| JAVA["Aplicație Java"]
  CTP -->|fanout cluj.vehicles| RMQ(("RabbitMQ :11156"))
  RMQ --> JAVA
  JAVA <-->|MQTT commands / events| MQTT(("MQTT :11188"))
  MQTT <--> ESP["ESP32-C3 tracker"]
```

## Semnificația LED-ului și a butonului

| Nivel MQTT | Distanță | LED |
|------------|----------|-----|
| `NONE` | niciun vehicul | stins |
| `FAR` | > 800 m | clipit lent (1 s) |
| `MID` | 300–800 m | clipit mediu (0,4 s) |
| `NEAR` | 80–300 m | clipit rapid (0,15 s) |
| `HERE` | < 80 m | aprins continuu |

**BOOT:** confirmă „am urcat în autobuz”. Placa publică pe `events` mesajul
`deviceId;timestamp;BOARD`, stinge LED-ul și așteaptă un nou `UPDATE`.

## Mesaje MQTT

Topic-uri sub `ssatr/<STUDENT>/devices/<DEVICE_ID>/`:

| Topic | Direcție | Format |
|-------|----------|--------|
| `commands` | Java → placă | `UPDATE;linie;statie;metri;nivel` |
| `events` | placă → Java | `deviceId;timestamp;BOARD` |

Exemple:

```
UPDATE;24B;P-ta Mihai Viteazu;523;MID
esp32-a1b2c3;1731680000000;BOARD
```

## Taskurile FreeRTOS pe placă

| Task | Tip | Prioritate | Rol |
|------|-----|------------|-----|
| `led` | periodic 50 ms | 4 | clipitul LED după nivelul din stare |
| `buton` | sporadic | 5 | filtrează bounce-ul, publică `BOARD` |
| ISR BOOT | întrerupere | – | pune apăsarea în coadă (`xQueueSendFromISR`) |

Starea (`level`, `distance_m`, `boarded`) e protejată de un **mutex**. Comenzile MQTT
ajung în `command_received()` (taskul clientului MQTT) și actualizează starea.

## Structura folderului

```
solutie/
├── README.md
├── aplicatie-java/          # Maven, Java 17
│   ├── secrets.properties.example   # șablonul, urcat pe git
│   ├── secrets.properties           # LOCAL, completat de voi (în .gitignore)
│   └── src/main/java/ssatr/tracker/
└── esp32_tracker/           # schița Arduino
    ├── config.h
    ├── config.local.h.example # șablon pentru Wi-Fi personal (opțional)
    ├── connection.h/cpp     # Wi-Fi + MQTT (din temele 02/03)
    └── esp32_tracker.ino
```

## Cum rulați

### 1. Secrete (obligatoriu)

`secrets.properties` există deja (creat din `secrets.properties.example`).
Completați în el cele trei valori primite la laborator:

| Cheie | Ce puneți |
|-------|-----------|
| `CHEIE_API` | cheia API pentru `control.aut.utcluj.ro/publictransport` |
| `RABBIT_USER` | utilizatorul de RabbitMQ |
| `RABBIT_PASS` | parola de RabbitMQ |

Dacă lipsește fișierul: `cp secrets.properties.example secrets.properties`.
`DEVICE_ID` trebuie să coincidă cu cel afișat pe Serial de placă (`esp32-......`),
deci îl corectați după upload (pasul 2).
`secrets.properties` este în `.gitignore` — **nu** îl urcați pe GitHub.

Alternativ, aceleași valori pot veni din variabile de mediu (au prioritate):
`STUDENT`, `DEVICE_ID`, `URL_APLICATIE`, `CHEIE_API`, `RABBIT_HOST`, `RABBIT_PORT`,
`RABBIT_USER`, `RABBIT_PASS`, `MQTT_BROKER`.

### 2. Placa ESP32

1. Setați `STUDENT` în `esp32_tracker/config.h` (identic cu Java).
2. Wi-Fi: implicit `iot-demo` / `demo123!` (laborator). Acasă **nu** modificați `config.h`,
   ci creați `config.local.h` din șablon — `config.h` îl include automat, iar fișierul
   este ignorat de git:
   ```bash
   cd solutie/esp32_tracker
   cp config.local.h.example config.local.h
   ```
3. Arduino IDE: **ESP32C3 Dev Module**, **USB CDC On Boot: Enabled**.
4. Upload, Serial Monitor 115200. Notați `DEVICE_ID` și puneți-l în `secrets.properties`.

### 3. Aplicația Java

```bash
cd solutie/aplicatie-java
mvn -q compile exec:java
```

**Diacritice în consolă (Windows):** dacă vedeți `Am înc?rcat 168 linii` sau `sta?ia`,
nu e o problemă de cod — consola are un code page (cp437/cp1252) care nu conține
`ă`, `ș`, `ț`, iar JVM-ul scrie ieșirea cu code page-ul consolei. Înainte de `mvn`,
în aceeași fereastră PowerShell:

```powershell
chcp 65001 > $null
[Console]::OutputEncoding = [Text.Encoding]::UTF8
```

`chcp 65001` ține doar cât fereastra e deschisă: la fiecare sesiune nouă PowerShell,
rulați cele două comenzi din nou (sau folosiți Windows Terminal).
Sursele rămân UTF-8 — problema ține doar de consola în care rulați.

Alegeți linia, sensul și stația. Urmăriți pe consolă distanța și pe LED proximitatea.
Apăsați BOOT pe placă pentru confirmarea urcării.

## De ce aceste alegeri

- **Calculele pe Java**, pe placă doar afișare + confirmare: placa rămâne simplă,
  iar logica de flotă / distanță e ușor de depanat pe PC.
- **Coadă proprie pe fanout**, nu `ctp.cluj.vehicles`: vedeți toată flota.
- **Niveluri discrete pe MQTT**, nu coordonate: trafic mic, LED ușor de interpretat.
- **ISR + task sporadic**: același tipar ca în tema 03 (debounce în task, nu în ISR).

## Predare

Înainte de commit: Wi-Fi înapoi pe `iot-demo` / `demo123!`, fără `secrets.properties`.
Commit ID → comentariu pe Teams → Turn in.
