# Verification Report

## Document

- The editable DOCX uses a working copy of the 31-page institutional reference. It reuses the original college logos, Letter page geometry and margins, Times New Roman styles, section structure, chapter table of contents and page-number restart. Front matter was reflowed for Team 14, and the original project content and illustrations were replaced.
- Microsoft Word repaginated the 27-page report and generated the PDF. The four preliminary pages are unnumbered. Chapter numbering runs from 1 through 23. The six chapter ranges are 1, 2–6, 7–9, 10–11, 12–14 and 15–23.
- Checked the Word and PDF text for the project title, faculty, four student names and USNs, academic year and semester. Scanned the Word XML and PDF text for prior project terms and identifiers. Checked all 14 figure captions, page breaks and the rendered pages. Signature lines are blank.
- The reference copy and the original open file shared the SHA-256 fingerprint D02839911DF76B59E6F5E404F870BE255BAA79A3CAA5770AD601143802F56708.

## Implementation and test evidence

- Reviewed the Java source, build script, README and test harness. Compiled to a separate work directory with the Java 17 target and passed all nine existing test groups.
- The 50-stop regression reported maximum recalculation times of 1.23 ms for the single workload and 16.79 ms for 100 active trains. These are local observations for the built-in workload.
- The console simulation applied 1.4 congestion and a 65 km/h cap on KPD-JTJ. It refreshed all three trains and changed Shatabdi’s simulated destination ETA from 16:24:43 to 17:15:19 IST. All three routes completed. The final simulation MAE was 5.35 minutes over 3,130 matched predictions.
- Captured nine original Swing windows from the real desktop application. The captures show the passenger timeline, unknown train handling, sign-in, input validation, accepted disruption, refreshed ETAs and alerts, dead reckoning, administrator MAE and route completion. The capture harness used a temporary process-local credential and included no password in the screenshots. Disruptions were confined to the simulation process.
- The application source, tests, project configuration and original reference were left intact. The Git directory present at the beginning was left untouched. No repository was initialized, and no commit or push was performed.

## StarUML models and figures

- StarUML 7.1.1 loaded the combined project and rendered five native diagrams. The five individual projects each rendered one diagram via the same command-line exporter. Checked model IDs, references, ownership and the diagram counts. Individual and combined PNGs matched pixel-for-pixel.
- Inspected diagram exports for node layout, text and connectors, including the sequence diagram’s alternative paths and activity swimlanes. The state diagram uses notes for the shared reclassification and timeout behavior from operational states.
- The installed StarUML copy is unregistered, so it adds a watermark to the PNG exports embedded in the Word and PDF reports. The native MDJ files are editable.
- The timing and ETA figures refer to simulated data. The project includes no live railway feed or field accuracy measurements.
