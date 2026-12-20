# Kotlin backend learning checklist

Start with the first unchecked item. For each component, explain its purpose,
design trade-offs, failure modes and alternatives, then demonstrate how to test
or change it independently. Mark progress with a date and a short piece of evidence.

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

## Local verification

From the repository root, use Java 17 and the Gradle wrapper.
For a focused run use `./gradlew test --tests '*RouteLookupTest'`.
For the backend suite use `./gradlew test`. For frontend checks run
`node src/test/js/traffic.test.js`, `node src/test/js/layout.test.js` and
`node src/test/js/speeds.test.js`. No Pi deployment is required.

## Session log

Record date, evidence, remaining uncertainty and next exercise here.
