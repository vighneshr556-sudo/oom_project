# Chapter 1: Problem Statement
A train timetable gives a scheduled arrival time (STA) and scheduled departure time (STD) for each stop. These values provide a stable reference for passengers and for railway planning. They cannot reflect where a particular train is now or how conditions have changed since it departed. A late departure, extended station dwell, lower running speed, congestion or a temporary speed restriction can produce different delays at successive stations. Some lateness can be recovered on sections where the timetable allows more running time than the active speed limit requires.
An arrival estimate therefore needs to be recalculated for the remaining route. Carrying the current delay forward unchanged cannot account for section mileage, observed running speed or recovery allowance. Substituting an average speed for every section can also miss the effect of an active restriction. The forecast must preserve the timetable as a comparison baseline and distinguish predicted arrivals from observed station crossings.
Another difficulty is intermittent telemetry. While a fix is fresh, the engine can estimate remaining distance from the last confirmed position. Once that fix becomes stale, the system must continue providing an estimate from weaker evidence and show the change in operating state to the user. Historical section speeds provide a basis for extrapolation. Only a valid station observation can populate the actual-arrival column.
## 1.1 Project objectives
- Use an ordered timetable, track-section conditions and the latest accepted fix to compute station-level ETAs.
- Preserve a schedule baseline and display the current estimate, recorded arrival and corresponding delay in IST.
- Continue forecasting through a simulated feed interruption and return to current-fix forecasting when valid updates resume.
- Let an authenticated administrator apply shared section conditions and examine prediction error against observed arrivals.
## 1.2 Scope and practical relevance
The project demonstrates the workflow on a six-station Chennai–Bengaluru corridor with three trains. The input data, speed history and telemetry are generated inside the application. The demonstration allows a reviewer to observe the same forecasts before and after a restriction, follow a feed interruption, and audit forecasts after a station crossing. The scope is a desktop simulation of train ETA behavior. Forecast accuracy measured in this environment applies to the simulated runs and their assumptions.

# Chapter 2: Software Requirement Specification
## 2.1 Introduction
### 2.1.1 Purpose of this Document
This specification describes the observable behavior and implementation boundaries of Team 14’s ETA application. It defines the inputs, outputs, validations and acceptance evidence for a reproducible academic demonstration. The intended readers are project evaluators, developers maintaining the application and users of the passenger and administrator screens.
### 2.1.2 Scope of this Document
The specification covers startup, the corridor model, telemetry acceptance, forecast calculation, the passenger interface, administrator actions, alert publication and the in-memory audit. Design targets and one local test run are identified explicitly below. The demonstration timetable, coordinates, historical averages, delays and disruptions are built into the simulator.
### 2.1.3 Overview
The simulator models MGR Chennai Central (MAS), Arakkonam Junction (AJJ), Katpadi Junction (KPD), Jolarpettai Junction (JTJ), Kuppam (KPN) and KSR Bengaluru (SBC). The five directed sections total 356 km in the model. Train 12027 is the Superfast service, 12609 is the Express service and 56001 is the Passenger service. Each uses the same corridor with class-specific running and dwell settings.
## 2.2 General Description
The passenger searches by train number and reads the route from origin to destination. The administrator signs in locally to inspect or change track conditions and view aggregate prediction error. The simulator is an internal driver. It constructs the route and sends position and speed packets to the same forecasting interface exercised by the tests.
The system advances in one-minute event steps, scheduled at three simulated minutes per wall-clock second in the dashboard. The three runs start with different departure offsets. The Superfast train’s initial departure delay parameter is 23 minutes. The Express run intentionally suppresses telemetry for a 15-minute interval after departure from Arakkonam, allowing the fallback strategy to become visible.
The forecast engine accepts and orders updates per train. It derives position and operating state, selects an ETA strategy, saves a complete forecast snapshot and publishes an observer notification. The Swing controller refreshes the currently displayed train on the event dispatch thread. The alert observer forwards threshold exceedances to the console and the dashboard’s delay feed.

@page
## 2.3 Functional Requirements
### FR-1  Model the corridor and rolling stock
The application shall model stations, connected track sections, timetable entries and three train types. Every train requires at least two ordered stops and one connecting section per adjacent pair. A timetable entry has a train number, station, stop sequence, STA, STD and minimum dwell. Route construction validates the station order and requires positive time between each source departure and next scheduled arrival.
### FR-2  Validate telemetry and track progress
A packet carries a packet identifier, train number, timestamp, latitude, longitude, instantaneous speed and last-crossed station code. The engine requires a registered train, finite coordinates in geographic bounds, speed from 0 through 200 km/h and a timestamp strictly later than the prior packet. The station code must identify a permissible stop in forward route order. The final stop requires a fix within 0.4 km of the station. Invalid input raises an exception before a new forecast is saved.
### FR-3  Forecast each remaining stop
The engine shall project the current position onto its section, calculate the remaining running time, then advance a time cursor through each later section and minimum dwell. The current section may use the most recent positive speed. The rest use timetable-derived planned speed, subject to the active limit. When telemetry is stale, the fallback uses supplied historical section averages and current conditions.
### FR-4  Report train state and publish the latest forecast
The dashboard shall display the selected train’s current status, last fix and speed, followed by ordered STA, ETA, actual time and delay columns. The train model includes SCHEDULED, ON_TIME, DELAYED, HALTED, DEAD_RECKONING and COMPLETED. The engine shall notify its in-process observers after a forecast update has been committed. An unknown train yields a message and an empty route table.
### FR-5  Control disruptions and publish delay alerts
An authenticated administrator can select a track section and change its congestion factor or temporary speed cap. The service validates the session and the requested values, applies both conditions together and refreshes registered trains that use the section. Restoring congestion to 1.0 and clearing the speed cap restores the unrestricted conditions. The default alert observer emits an entry for a forecast whose delay exceeds 15 minutes.
### FR-6  Audit the forecasts against observed arrivals
The repository shall retain immutable snapshots and associate predictions with observed arrivals by train number, station code and STA. It shall calculate mean absolute error (MAE) in minutes and a count of matched predictions. The administrator sees either MAE with its sample count or a pending status until a match exists.

@page
## 2.4 Interface Requirements
### 2.4.1 User and hardware interfaces
The Swing window provides Passenger and Admin disruptions tabs. The passenger can submit a train number by button or Enter. The route table displays station labels and timestamps in IST. Delay cells use green below five minutes, amber from five through thirty minutes and red above thirty minutes. Labels, timestamps and exact delay values accompany the color coding.
The administrator enters a username and password, selects from the list of track sections and supplies numeric controls. The operation confirms the number of affected trains or publishes a validation error. A graphical desktop with a keyboard and pointing device is sufficient for the dashboard. The same project also runs an automated corridor demonstration in a terminal.
### 2.4.2 Software interfaces and integrations
Java 17 and its standard library supply the application runtime. Java Swing handles the interface, java.time represents timestamps and elapsed durations, and java.util.concurrent provides the scheduler and background update utilities. The interfaces among simulator, engine, repository and dashboard are typed Java calls within one process. Source routes, historical speeds and the feed are generated locally. The application has no HTTP endpoints or external data provider. Storage uses Java collections.
## 2.5 Performance Requirements
The supplied regression target is a maximum of under 200 ms per 50-stop recalculation in the test’s single-run and concurrent workloads. The concurrent case uses 100 active trains, 100 workers and a total of 600 packets. The target measures engine timings in a synthetic workload. The dashboard’s simulation tick is separate from that timing target.
One local execution of the existing suite passed all nine groups. It measured maximum times of 1.23 ms for the single workload and 16.79 ms under the concurrent workload. These are observations for that local run. The console demonstration completed all three simulated routes and reported 5.35 minutes MAE across 3,130 matched predictions. Count and MAE are affected by the number and time of recalculations, the disruption and the simulated ground truth.
## 2.6 Design Constraints
The forecast assumes a directed, connected sequence of stops, positive section distances and valid planned running times. Geographic position is projected on the straight line between adjacent stations and scaled to modeled route mileage. Track geometry between the stations is abstracted by the section length and endpoints. The speed range and geofence constrain accepted inputs.
Forecasts, observations and administrator sessions are process-local. Restarting initializes a new corridor simulation and an empty audit. Historical averages are fixed simulation inputs. The desktop build needs a JDK with Swing support, and the demonstration can also run in console mode with the same engine.

@page
## 2.7 Non-Functional Attributes
### Reliability and data integrity
Model constructors and the telemetry gate enforce route consistency, numeric bounds and timestamp order. A train monitor protects the state snapshot during calculation. ForecastRepository synchronizes audit operations. Saving a snapshot precedes its notification. The engine queues per-train notifications in commit order and isolates observer runtime exceptions from the other observers. The scheduled timeout check can switch to fallback even when no packet arrives.
### Usability and accessibility
The passenger searches by an identifier and reads an ordered list of stops. A missing field is displayed with a dash. A text status explains the operating mode, and a legend supports the delay colors. The administrator tab groups the controls for one section and displays feedback in the same window. The UI performs disruption processing through a SwingWorker so the calculation runs off the event dispatch thread.
### Security
AdminAuthenticator verifies the configured local credential using PBKDF2-HMAC-SHA256, a random salt and constant-time digest comparison. The session is issued and checked by the same authenticator. DisruptionService requires an active session for both condition updates and accuracy retrieval. Sign-out and closing the dashboard revoke its session. The local console may print a generated startup credential if none is supplied through the environment. This behavior serves local demonstration setup.
### Maintainability, scalability and portability
The two algorithms implement the same ETAStrategy contract, and observer publication decouples forecast calculation from display and alerting. The engine uses per-train locking and an ordered notification queue. The audit retains predictions for the life of the process, so memory grows with the count of recalculations. The Java 17 baseline and standard library make the core application portable across compatible desktop JDKs.
@page
## 2.8 Preliminary Schedule and Budget
The following estimates describe a feasible sequence within September–December 2026. They do not report actual expenditures or completed milestones.
@table Phase | Estimated period | Planned output
Requirements and modeling | September | Scope, corridor assumptions, timetable and domain model
Forecast engine and simulation | October | State detection, strategy implementations and telemetry driver
Interface and verification | November | Passenger view, administrator controls and built-in regression runs
Integration and report | December | Workflow captures, UML models and final report
@end
@table Cost item | Estimated direct cost | Basis
Java tooling and local data | INR 0 | Standard JDK and built-in simulation inputs
Workstation and document tools | INR 0 incremental | Existing hardware and installed software
Optional printing allowance | INR 200 | Illustrative allowance for submission copies
@end
The estimated incremental total is INR 200 if printing is required. Team effort and existing institutional resources are excluded from this estimate.

# Chapter 3: Class Diagram
@figure Diagrams/Class_Diagram.png | Figure 3.1  Core Java classes and their relationships
The class diagram shows the domain model and forecast pipeline. It selects members relevant to ETA calculation, route organization and notification. A minus sign marks private state and a plus sign marks public operations. The service-level authentication and disruption calls are described in Sections 3.3 and 5.1.

@page
## 3.1 Domain model and route constraints
Train is abstract. Its private trainNumber identifies the registered service, currentStatus expresses the current TrainState and sectionProgress records the remaining-section baseline as a fraction already traversed. Its public position() returns a consistent snapshot including the last packet, crossed-stop index, fractional progress, station flag and running delay. SuperfastTrain, ExpressTrain and PassengerTrain override getRecoveryFactor() with 0.25, 0.15 and 0.05 respectively. Their priority levels are 3, 2 and 1.
A Train has two or more ScheduleEntry objects and one or more TrackSection links. The section count is one less than the stop count. ScheduleEntry contains STA and STD as LocalDateTime values, the minimum halt in minutes and a nullable actual arrival. Its recordArrival() operation stores the observed time. It refers to one Station. Different schedule entries can refer to the same station. TrackSection has one source and one destination, with distinct station codes, and sections are shared by the trains that traverse them. A track section stores its modeled distance, historical average speed and a replaceable Conditions value. Its speedLimit() method gives the active speed ceiling for the supplied conditions snapshot.
Station is a Java record that stores a station code, name and geographic coordinates. The forecast engine uses coordinates in its station radius and progress calculations. The public TelemetryPacket record supplies packet ID, train number, time, coordinates, speed and last-crossed station code. Train and engine calculations depend on the newest validated packet. ForecastUpdate captures a train number, state, generation time and an immutable list of zero or more ETAForecast values. Each forecast holds the station code, scheduled baseline, predicted timestamp and its delay, along with identification fields. Completion yields an empty list of future predictions.
## 3.2 Forecast engine, strategies and publication
ForecastEngine is the calculation coordinator. Its acceptTelemetry() operation takes a TelemetryPacket and returns a committed ForecastUpdate. It holds liveStrategy and fallbackStrategy instances implementing ETAStrategy. The shared operation calculateETA(Train, LocalDateTime) returns a list of ETAForecast values. PriorityRecoveryStrategy estimates running times from the current fix and route schedule. DeadReckoningStrategy projects from the previous confirmed observation or the origin timetable with historical speeds. The engine selects between them according to fix age and completion status.
TelemetrySimulator drives the same engine in the console and graphical modes. Its advance() method propagates the demonstration clock, emits timestamped packets and invokes the watchdog. The UI depends on ForecastEngine.view() for a consistent route snapshot. ForecastRepository provides latest() for the most recent forecast and accuracy() for the aggregate audit. Immutable snapshots allow the presentation layer to read a completed calculation while subsequent updates continue.

@page
## 3.3 Observers and supporting services
DelayObserver defines onForecastUpdated(ForecastUpdate). DashboardUIController implements it by queuing a coalesced refresh on the Swing event dispatch thread. The displayedTrain field identifies the current route selection, and show() displays the dashboard and selects the first registered train. AlertNotificationManager implements the same observer interface. It compares every forecast against its configured thresholdMinutes and emits text to the console and the UI feed for exceedances.
Two supporting Java services implement administrator functions. AdminAuthenticator validates credentials and issues a revocable AdminSession. DisruptionService authorizes the session, looks up the section by identifier, installs validated operating conditions and asks ForecastEngine to recalculate the affected routes. It uses the same authorization check to return ForecastRepository.Accuracy. These service interactions supplement the forecast-focused class view.
## 3.4 Running time and recovery calculation
Let D denote the section distance in kilometres, f the remaining fraction, S the scheduled section running time in minutes and L the active speed limit in km/h. For later sections f is 1. The model derives planned speed as the lesser of L and 60D/S. A positive measured speed can replace planned speed for the current moving section, subject to L. Let v be the resulting speed. The calculation uses:
- Base running time B = 60Df/v, with a physical minimum M = 60Df/L.
- Usable buffer U = max(0, min(Sf, B) − M). Recovery R = U × train recovery factor when running delay exceeds five minutes. Otherwise R = 0.
- For congestion factor C, the section increment is B − R + B(C − 1). The arrival estimate is the time cursor after this increment. The cursor then advances by the destination’s minimum dwell before evaluating the next section.
For example, a full 84 km section with an assumed 60-minute timetable, 110 km/h cap and planned speed 84 km/h has 60 minutes of base running time and about 45.82 minutes of minimum time. For an already delayed Superfast train, the 25% recovery term is about 3.55 minutes. With congestion 1.0 the section increment is about 56.45 minutes. If a 65 km/h cap and factor 1.4 apply to the same example, the capped base and minimum are about 77.54 minutes. Usable buffer becomes zero, and the increment is about 108.55 minutes. This calculation illustrates the formula using assumed inputs.
## 3.5 Audit calculation
An observation is matched to forecasts issued for the same train, station code and scheduled arrival. ForecastRepository holds pending forecasts until it receives an observation and accumulates the absolute difference between ETA and actual arrival in minutes. MAE is the total absolute error divided by the count of matches. The metric weights each forecast record equally, so several predictions for one station may contribute to the same observed arrival.

# Chapter 4: State Diagram
@figure Diagrams/State_Diagram.png | Figure 4.1  Train status and telemetry-driven transitions
The states correspond to TrainState values. The choice after an accepted fix represents the ordered classification inside ForecastEngine. Each decision uses the validated location and current running delay. The terminal UML node marks the end of forecasting for a completed run.

@page
## 4.1 Initial and telemetry-driven states
SCHEDULED is the default of a newly registered Train. Startup requests a first forecast for each train. The origin is included while no station has yet been confirmed. Once an accepted fix is received, the engine determines the last crossed stop, geofence status and remaining section fraction. It evaluates the terminating condition before the conditions for HALTED, DELAYED and ON_TIME.
ON_TIME and DELAYED use running delay at the current position, with a strict greater-than-five-minute guard for DELAYED. Between stations the engine compares the packet timestamp with the scheduled progress time. At the origin it uses departure lateness, and an intermediate stop can incorporate both arrival lateness and accrued departure lateness. A packet at a station with zero speed represents station dwell. A fresh zero-speed packet between stations yields HALTED. The priority forecast then assumes the train can resume at the planned speed because the packet carries no restart time.
## 4.2 Staleness, recovery and invalid input
DEAD_RECKONING applies when more than ten minutes have elapsed since the most recent fix. Before the first fix the reference is the origin STD. The watchdog checks the age even during silence. While a train remains in the fallback state, the engine avoids refreshing that fallback more than once per simulated minute through the watchdog. A fresh, accepted packet returns the train to the same classification logic used for other fixes.
Fallback calculation advances from the last confirmed position using a speed bounded by historical average and the current cap, with section congestion and minimum station dwells. The later of inferred arrival and the current forecast time is presented when an inferred crossing has already elapsed. That calculation leaves the actual arrival blank until the corresponding station is observed.
If the validation gate rejects a packet, it leaves the current status and committed snapshot intact. A subsequent valid packet can be processed without a dedicated retry operation. The simulator’s deliberate telemetry interruption demonstrates reclassification when the feed resumes.
## 4.3 Completion
An accepted final-stop fix within the destination geofence sets COMPLETED. The final crossing supplies the actual arrival. The engine saves and publishes a completion update with zero future ETAs. Further telemetry for a completed train is rejected and the timeout watchdog does not move it into fallback.

# Chapter 5: Interaction Diagrams
## 5.1 Use Case Diagram
@figure Diagrams/Use_Case_Diagram.png | Figure 5.1  Passenger and administrator use cases
The system boundary encloses the Swing dashboard’s supported interactions and the recalculation included by a successful disruption update. The Passenger and Administrator are the human actors. The simulator supplies input from inside the application boundary.
### 5.1.1 Passenger interactions
The Passenger can look up a train and view its station timeline, or read the delay alerts generated by the simulated feed. The station timeline shows values from the latest committed forecast and the observed stop history. Unknown train numbers result in a visible message and empty route rows.
### 5.1.2 Administrator interactions
The Administrator signs in, applies or clears restrictions, inspects MAE and signs out. A successful disruption includes recalculation for the registered trains whose routes contain the chosen section. The permission check is a precondition for each protected service call. An already signed-in administrator can use the controls repeatedly in the same session.

@page
## 5.2 Sequence Diagram
@figure Diagrams/Sequence_Diagram.png | Figure 5.2  Forecast publication and passenger lookup
The diagram first follows a telemetry update through the system and then shows a separate passenger lookup. The application generates forecasts in response to telemetry, the timeout watchdog or a disruption. A passenger lookup reads those existing results.
### 5.2.1 Telemetry acceptance and publication
1. The simulator calls acceptTelemetry(packet) with a generated timestamp, position, speed and station code.
2. For a valid packet, ForecastEngine applies position and status, selects the forecasting strategy and prepares the forecast snapshot. It calls save(update, schedule) on the repository before notifying the dashboard.
3. The repository finishes committing the snapshot and its observations. The forecast engine invokes onForecastUpdated(update), which posts a refresh to Swing, and returns the update to the calling simulator. A validation failure instead raises IllegalArgumentException and skips the save and observer notification.
### 5.2.2 Reading the result
4. The passenger initiates Search. The dashboard calls view(trainNumber), and the engine reads latest(trainNumber) when the number is registered.
5. The engine returns a TrainView or an empty Optional. The dashboard combines the forecast and observed values into route rows or displays Train not found. Later callbacks can refresh the same selection without another search.

@page
## 5.3 Activity Diagram
@figure Diagrams/Activity_Diagram.png | Figure 5.3  Forecast processing, audit and observer workflow
The activity represents one forecast attempt. The trigger lane identifies an incoming packet or a recalculation request. Engine actions apply or bypass packet validation according to the trigger. The audit and observers lane shows the commit and publication order.
### 5.3.1 Branches and termination
A packet is validated before its position and status are applied. An invalid packet ends that attempt with an exception and without saving the update. A recalculation uses the current known train position. Accepted telemetry and recalculation merge into strategy selection.
A stale and unfinished train enters the fallback branch. The priority strategy serves the other branch, and returns an empty forecast for a completed train. The branches converge at the same commit operation. The repository saves the forecast and associated observations before the engine publishes a complete update. The final node represents the end of this attempt. The simulator can trigger another attempt independently on a later step.

# Chapter 6: UI Design with Screenshots
The following window captures were taken from the unmodified Swing application running the demonstration corridor. The screenshots follow an actual passenger lookup, administrator interaction, forecast change, telemetry interruption and route completion. All dates, speeds, alerts and prediction values shown on the dashboard belong to the simulated run.
## 6.1 Passenger search and forecast
@figure Screenshots/01_Passenger_Forecast.png | Figure 6.1  Shatabdi passenger timeline
The Passenger tab displays train 12027, the last fix, current speed and six route rows in order. The STA and ETA columns allow a direct comparison at each upcoming station. The Actual column is populated as station observations arrive. At this early stage the train can be in a delayed departure state while the remaining route shows limited lateness or earlier predicted arrivals under the initial section conditions.

@page
## 6.2 Unknown train number
@figure Screenshots/02_Unknown_Train.png | Figure 6.2  Unregistered train search
Entering 99999 and selecting Search produces Train not found. The interface shows the accepted demonstration identifiers in the search bar and clears the previously displayed route. The validation is a local lookup of registered trains. It does not send a query to a railway service.

@page
## 6.3 Administrator sign-in
@figure Screenshots/03_Admin_Sign_In.png | Figure 6.3  Administrator sign-in before credential entry
The Admin disruptions tab initially displays only sign-in controls. After successful authentication, the controls for track conditions and prediction accuracy become visible. DisruptionService checks authorization when those operations are requested. The capture was taken with the password field empty.

@page
## 6.4 Invalid disruption input
@figure Screenshots/04_Invalid_Disruption.png | Figure 6.4  Numeric validation in the disruption form
After signing in, the administrator selects KPD-JTJ, enters abc in the congestion field and submits the form. The dashboard displays a message asking for valid numbers. This attempt ends at UI parsing. Numeric inputs also pass through model validation, which requires a finite congestion factor of at least 1.0 and a positive optional cap within the permitted section maximum.

@page
## 6.5 Applying a track disruption
@figure Screenshots/05_Applied_Disruption.png | Figure 6.5  Confirmed congestion and speed restriction
For the same section, the administrator enters 1.4 for congestion and 65 km/h for the temporary restriction. The confirmation reports that KPD-JTJ was updated and three trains were recalculated. All three demonstration timetables include the section. The updated values remain visible in the form. The change applies only to the running simulation process.

@page
## 6.6 Passenger view after recalculation
@figure Screenshots/06_Updated_ETA.png | Figure 6.6  Updated ETAs and delay alerts
The passenger returns to train 12027 and sees later estimates downstream of the restricted section. The color-coded delay column highlights the stations with longer delays. The alert feed lists forecasted lateness above the configured threshold and can show entries for trains other than the one selected. The timestamps in Figures 6.1 and 6.6 were captured at different points in the running simulation. The console demo provides a same-step comparison around the disruption.

@page
## 6.7 Fallback during a simulated telemetry gap
@figure Screenshots/07_Dead_Reckoning.png | Figure 6.7  Intercity Express in DEAD RECKONING
The passenger looks up train 12609 during its scripted telemetry gap after Arakkonam. DEAD RECKONING appears in the status row, and the Last fix field retains the last confirmed packet time. The table continues displaying forecasts for downstream stops. Existing observations remain visible for stations reached before the gap. A valid new fix returns the train to telemetry-based state classification.

@page
## 6.8 Prediction error in the administrator view
@figure Screenshots/08_Prediction_Accuracy.png | Figure 6.8  Administrator MAE and matched forecast count
The authenticated administrator tab reports a running MAE and the count of matched predictions. The displayed value changes during the run as station observations become available and eligible predictions are paired with them. The screenshot is a point-in-time reading for the demonstration. The console figure reported earlier is a separate full run.

@page
## 6.9 Completed route
@figure Screenshots/09_Completed_Route.png | Figure 6.9  Shatabdi after the final observation
The passenger opens train 12027 after its final simulated station fix. The COMPLETED state and last observation are visible. The timetable and observed arrivals stay in the table, allowing the passenger to compare actual lateness across the route. Future ETA cells show dashes because no stops remain to be forecast.
