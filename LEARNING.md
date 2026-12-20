# Kotlin backend learning checklist

Start with the first unchecked item. For each component, explain its purpose,
design trade-offs, failure modes and alternatives, then demonstrate how to test
or change it independently. Mark progress with a date and a short piece of evidence.

## Long-term goal 1 — Independent ADS-B tracking

Build and maintain a Kotlin ADS-B tracking engine that works without PiAware,
SkyAware or a FlightAware connection. Keep dump1090 or readsb for radio reception
and demodulation. Kotlin will decode the individual messages, maintain aircraft
state and supply the existing tracker API, history recorder and display.

## 1. Trace a live request

- [ ] Follow GET /api/data/aircraft through Application.kt, AircraftRoutes.kt, ApplicationServices.kt and AircraftService.getAircraftData(). Draw the request and response path.
- [ ] Use PiAwareModels.kt and LatLng.kt to explain missing coordinates, stale observations, distance and sorting. Predict the result for observations aged 30 and 31 seconds.
- [ ] Trace one response through display/app.js. Explain how browser refreshes differ from background sampling.
- [ ] Interview exercise — explain what a user sees when the receiver stops responding and how to verify it locally.

## 2. Concurrency and resilience

- [ ] Trace a cache miss, pending lookup, hit and expiry in RouteLookupService.kt. Compare AircraftTypeLookup.kt.
- [ ] Explain which work runs under a lock, what the semaphore limits and how duplicate requests are handled.
- [ ] Follow coroutine ownership, cancellation and shutdown in ApplicationServices.kt and BackgroundFailureHandler.kt. Predict the effects of one failed child.
- [ ] Run a local fixture test from RouteLookupTest.kt. Explain expected behaviour during an upstream timeout before running it.
- [ ] Interview exercise — diagnose a slow route provider while local aircraft data remains available.

## 3. Flight history and persistence

- [ ] Follow a sequence of observations through LocalFlightObserver.kt, PassageHistory.kt and Logbook.kt. Identify where state lives.
- [ ] Explain how MovementAssessment.kt and RunwayUse.kt distinguish evidence from estimates. Find an ambiguous case in the tests.
- [ ] Trace retention, batching, atomic replacement and shutdown. Predict what survives a power cut or a full disk.
- [ ] Interview exercise — compare the existing file store with SQLite for this workload on a Pi.

## 4. Independent change

- [ ] Pick one real problem and define acceptance criteria. One option is moving observer coordinates into configuration.
- [ ] Write a failing test, implement the smallest change and review the diff. Explain compatibility and rollback.
- [ ] Run the relevant tests and the local suite. Record results and any unresolved risks.
- [ ] Interview exercise — defend the design, identify a bottleneck and propose a measurement before changing it.

## 5. Decode recorded ADS-B messages

- [ ] Trace a known Mode S frame from hexadecimal bytes to its downlink format, aircraft address and ADS-B type code.
- [ ] Decode callsign, altitude, velocity and emergency information from local fixtures. Test missing values, invalid frames and unsupported message types.

## 6. Receive a continuous message stream

- [ ] Identify the receiver's available output formats and explain which processing the receiver still performs.
- [ ] Build a Kotlin TCP reader for Beast frames. Test split frames, escaped bytes and multiple frames in one read using a local replay server.
- [ ] Demonstrate bounded buffering, cancellation and reconnection after a dropped connection.

## 7. Reconstruct positions and maintain aircraft state

- [ ] Combine messages by aircraft address. Track when each field was last updated and decide when to expire positions and aircraft.
- [ ] Reconstruct airborne positions from odd and even Compact Position Reporting (CPR) frames. Test stale pairs, reversed arrival order and missing frames.
- [ ] Explain how concurrent API requests and history sampling can read a consistent snapshot while messages arrive.

## 8. Compare both trackers

- [ ] Replay the same observation window through Kotlin and a reference decoder. Compare aircraft counts, callsigns, positions, altitudes, speeds and expiry times.
- [ ] Explain discrepancies, including network-derived multilateration (MLAT) positions unavailable from a single receiver. Set acceptance criteria before switching.
- [ ] Check CPU, memory and message backlog under sustained load and during recovery from an outage.

## 9. Remove the SkyAware JSON dependency

- [ ] Feed Kotlin snapshots into AircraftService and verify the existing API, history recorder and display against local fixtures.
- [ ] Demonstrate tracking with the PiAware feeder and SkyAware endpoint unavailable. Check which optional enrichment features still need internet access.
- [ ] Document a standalone receiver setup, cutover checks and rollback plan. Keep any Pi deployment separate and explicitly approved.

## 10. Optional exploration of direct SDR processing

Direct radio processing is outside the independence goal. If interested, use
recorded radio samples to explore pulse detection and demodulation, then compare
the recovered frames with dump1090 output.

## Long-term goal 2 — Match ATC radio calls to aircraft on the map

Select an aircraft on the map and hear its exchanges with Dublin air traffic
control as it passes overhead. Explore this independently of the ADS-B roadmap.
Use synthetic or authorised recordings for local tests. Check permissions for
live playback, transcription, storage and replay before using a real feed.

- [ ] **1. Listen alongside the map.** Play Dublin ATC audio while watching live traffic. Verify that a feed outage leaves the map running.
- [ ] **2. Synchronise audio and positions.** Measure the delay between feeds and align both on a common timeline. Test with a known offset.
- [ ] **3. Transcribe locally.** Produce timestamped transcripts and compare them with hand-labelled examples, including noisy or clipped calls.
- [ ] **4. Identify spoken callsigns.** Match “Shamrock one two three” to EIN123. Test similar callsigns and leave ambiguous calls unassigned.
- [ ] **5. Highlight the aircraft.** Use callsign, time, position and flight phase to assess each match. Check for false highlights when two similar flights are nearby.
- [ ] **6. Filter by selection.** Play both pilot and controller calls associated with the selected aircraft. Test switching aircraft mid-exchange.
- [ ] **7. Replay an approach.** Replay the flight path and matched audio together. Verify that pausing and seeking keep the map and audio aligned.

## Local verification

From the repository root, use Java 17 and the Gradle wrapper.
For a focused run use `./gradlew test --tests '*RouteLookupTest'`.
For the backend suite use `./gradlew test`. For frontend checks run
`node src/test/js/traffic.test.js`, `node src/test/js/layout.test.js` and
`node src/test/js/speeds.test.js`. No Pi deployment is required.

## Session log

Record date, evidence, remaining uncertainty and next exercise here.
