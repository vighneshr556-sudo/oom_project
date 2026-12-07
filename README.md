# Dynamic Forecast of Expected Time of Arrival for Coaching Trains

A Java 17 Swing dashboard and telemetry simulator for a six-station Chennai–Bengaluru corridor. The project uses the standard JDK and has no external dependencies. Timetables, running speeds, telemetry and disruptions are demonstration data.

## Run on Windows

From the project directory, use PowerShell with a JDK 17 or later on PATH or configured in `JAVA_HOME`.

```powershell
.\build.ps1 -Task run
.\build.ps1 -Task test
.\build.ps1 -Task demo
```

The `demo` command runs the whole corridor in the console, applies a disruption, and prints the destination ETA change, alerts, train completion states and final MAE. The default task `build` compiles the sources.

On macOS or Linux, use the equivalent JDK commands from the project directory.

```sh
mkdir -p build/classes
javac --release 17 -encoding UTF-8 -d build/classes $(find src tests -name '*.java')
java -cp build/classes Main
java -cp build/classes tests.AllTests
java -cp build/classes Main --demo
```

## Dashboard

1. Open **Passenger** and search for **12027** (Shatabdi Superfast), **12609** (Intercity Express), or **56001** (Local Passenger). The ordered stops show scheduled, predicted and observed arrival times in IST. The delay colors are green below 5 minutes, amber from 5 through 30 minutes, and red above 30 minutes.
2. Open **Admin disruptions** and sign in as `admin`. Set `COACHING_ADMIN_PASSWORD` before launch to use your own password. Otherwise, the app prints a generated password in the launch terminal. The same login grants access to the live MAE and its matched-prediction count.
3. Select a track section and set its congestion factor and optional speed restriction. The app refreshes every train scheduled on that section when you apply the change. Enter **1.0** and leave the speed field blank to restore normal conditions. For example, try **KPD-JTJ**, a congestion factor of **1.4**, and a **65 km/h** restriction.

The simulation advances three railway minutes per wall-clock second. Shatabdi leaves 23 minutes late and uses its priority recovery allowance. Intercity drops telemetry for 15 simulated minutes after departing Arakkonam, so its timeline briefly switches to dead reckoning. The default alert threshold is strictly greater than 15 minutes. Set `COACHING_ALERT_MINUTES` before launch to change the threshold.

## Forecast and audit model

- Timetabled running time is the time from the source STD to the destination STA. The live strategy derives planned speed from that duration, capped by the active speed limit. It uses the latest positive measured speed for the remainder of the current section, also capped. Coordinates are projected onto the line between section endpoints and scaled to route mileage.
- The usable section buffer is the lesser of the scheduled and predicted running time, minus the minimum time at the active limit, floored at zero. For the current section, these times are prorated to the remaining distance where applicable. If running delay exceeds five minutes, the strategy recovers 25% of this buffer for Superfast, 15% for Express, or 5% for Passenger. It adds congestion as `base × (factor − 1)` and adds minimum dwell at intervening stops.
- Running delay is measured against scheduled progress between stations. At an intermediate stop it uses observed arrival lateness and any accrued departure lateness. At the origin it uses departure lateness. A fresh zero-speed fix between stations produces `HALTED`. The ETA then assumes the train can resume at its planned speed because the packet supplies no restart time.
- After more than ten minutes without a fix, the fallback advances from the last confirmed position using historical section averages, active limits, congestion and minimum dwells. With no first fix, it measures the timeout from the origin STD. A predicted arrival that has already elapsed is shown as due now until telemetry confirms the crossing.
- Arrival observations are written from telemetry received in the station geofence. Forecasts and observed arrivals are linked by train number, station code and STA. MAE is the mean absolute timestamp difference in minutes across all matched predictions. The audit repository stores immutable recalculation snapshots in memory for the life of the process.

## SRS traceability

| Requirement | Implementation |
| --- | --- |
| FR-1 | `model` contains rolling-stock subclasses, stations, sections, schedules, state, packets and forecasts. |
| FR-2, SRS 5.3 | `ForecastEngine` validates identifiers, coordinates, route progress, timestamps and speed before applying telemetry. |
| FR-3 | `PriorityRecoveryStrategy` and `DeadReckoningStrategy` implement `ETAStrategy`. |
| FR-4 | `ForecastEngine` manages train states and publishes updates through `DelayObserver`. |
| FR-5 | `DisruptionService` updates shared track conditions and triggers recalculation. `AlertNotificationManager` publishes threshold alerts. |
| FR-6, NFR 7.8 | `ForecastRepository` commits complete snapshots atomically and computes audited MAE. |
| NFR 7.1 | `AdminAuthenticator` issues revocable sessions. The service checks the session on each protected call. |
| NFR 7.2 | The simulator's periodic watchdog triggers fallback after a telemetry timeout. |
| NFR 7.5, SRS 4.1 | `DashboardUIController` provides the passenger timeline and admin console. |
| SRS 5 | Per-train locking, immutable forecast snapshots, ordered observer delivery per train and a 50-stop/100-train regression benchmark. |

The supplied specification references NFR 7.1–7.8. It provides individual definitions for 7.1, 7.2, 7.5 and 7.8. The table maps those definitions and the other supplied requirements.

The test suite covers recovery priorities, restrictions, congestion, dwell, remaining distance, packet and state boundaries, fallback and live resumption, MAE, role protection, alert thresholds, observer ordering, the full corridor, and the 200 ms latency target.
