import { airlineHeader } from "./airlines.js?v=emergency-banner-20261218";
import { clearPhoto, setPhoto } from "./city-photos.js?v=emergency-banner-20261218";
import { initializeHistory } from "./history.js?v=emergency-banner-20261218";
import { initializeLayout } from "./layout.js?v=emergency-banner-20261218";
import { initializeRadar, radar } from "./radar.js?v=emergency-banner-20261218";

("use strict");
const el = (id) => document.getElementById(id),
  params = new URLSearchParams(location.search),
  demo = params.has("demo"),
  scenario = params.get("scene");
const pageTitle = "St Marnock's Airspace";
document.title = pageTitle;
let selectedKey = "",
  lastSuccess = null;

initializeLayout(params);
initializeRadar(params);
initializeHistory(params);

const examples = [
  {
    flight: "DEMO123",
    airlineName: "Aer Lingus",
    airlineIcao: "EIN",
    reportedFlightNumber: "EI123",
    aircraftType: "Airbus A320",
    aircraftTypeCode: "A320",
    registration: "EI-DEMO",
    hex: "demo01",
    distanceKm: 1.2,
    isWithinRange: true,
    altitudeFeet: 2100,
    verticalRate: -640,
    groundSpeedKnots: 142,
    indicatedAirspeedKnots: 138,
    origin: "Helsinki (HEL)",
    destination: "Dublin (DUB)",
    originCode: "EFHK",
    destinationCode: "EIDW",
    routeStatus: "found",
    lat: 53.426,
    lon: -6.137,
    track: 250,
  },
  {
    flight: "DEMO 456",
    hex: "demo02",
    distanceKm: 6.7,
    isWithinRange: true,
    altitudeFeet: 3400,
    verticalRate: 800,
    groundSpeedKnots: 195,
    indicatedAirspeedKnots: 180,
    origin: "Dublin (DUB)",
    destination: "Paris (CDG)",
    originCode: "EIDW",
    destinationCode: "LFPG",
    routeStatus: "found",
    lat: 53.46,
    lon: -6.22,
    track: 310,
  },
  {
    flight: "DEMO 789",
    hex: "demo03",
    distanceKm: 8.4,
    isWithinRange: true,
    altitudeFeet: 35000,
    verticalRate: -400,
    groundSpeedKnots: 435,
    indicatedAirspeedKnots: 270,
    routeStatus: "not-found",
    lat: 53.36,
    lon: -6.22,
    track: 90,
  },
];
function clock() {
  el("clock").textContent = new Date().toLocaleTimeString("en-IE", {
    timeZone: "Europe/Dublin",
    hour: "2-digit",
    minute: "2-digit",
  });
}
clock();
setInterval(clock, 1000);
const cityName = (label) =>
  (label || "").replace(/\s*\([^)]*\)\s*$/, "").trim();
function route(p) {
  el("direction").classList.remove("warning");
  if (p.routeStatus === "found") {
    const inbound = p.destinationCode === "EIDW",
      outbound = p.originCode === "EIDW",
      label = inbound ? p.origin : outbound ? p.destination : null;
    el("direction").textContent = inbound
      ? "Coming from"
      : outbound
      ? "Heading to"
      : "Reported route";
    el("city").textContent = label
      ? cityName(label)
      : `${cityName(p.origin)} → ${cityName(p.destination)}`;
    el("airport").textContent = `${p.origin || "Unknown"} → ${
      p.destination || "Unknown"
    }`;
    if (label) setPhoto(cityName(label));
    else clearPhoto();
  } else {
    clearPhoto();
    const uncertain = p.routeStatus === "uncertain";
    el("direction").textContent = uncertain
      ? "Route unavailable"
      : "Aircraft nearby";
    if (uncertain) el("direction").classList.add("warning");
    el("city").textContent = p.flight || p.hex;
    el("airport").textContent =
      {
        pending: "Finding its origin and destination…",
        "not-found": "Origin and destination not available",
        uncertain:
          "Origin and destination not confirmed",
        unavailable: "Route temporarily unavailable",
        "no-callsign": "Origin and destination not available",
      }[p.routeStatus] || "Route information unavailable";
  }
}
function show(planes) {
  document.title = demo ? pageTitle : `${pageTitle} - Live`;
  const receivedCount = planes.length;
  const watch = planes;
  planes = planes.filter(SkyTraffic.inRange).sort(SkyTraffic.order);
  lastSuccess = new Date();
  document.body.classList.remove("offline");
  el("status").textContent = demo ? "Demo · sample flights" : "Receiver live";
  el("mode").textContent = demo
    ? "DEMONSTRATION / SAMPLE DATA"
    : "PIAWARE / DUBLIN";
  el("updated").textContent =
    "Updated " +
    lastSuccess.toLocaleTimeString("en-IE", {
      hour: "2-digit",
      minute: "2-digit",
      second: "2-digit",
    });
  render(planes, watch);
  if (!demo) el("mode").textContent = `10 KM ZONE / ${receivedCount} RECEIVED`;
}
function showAircraftType(p) {
  const type = [p?.aircraftType?.trim() || p?.aircraftTypeCode?.trim(), p?.registration].filter(Boolean).join(" · ");
  el("live-aircraft-type").textContent = type;
  el("live-aircraft-type").hidden = !type;
}
const emergencyCodes = {"7700":"General emergency", "7600":"Radio-communication failure", "7500":"Unlawful interference"};
const emergencyStatuses = {general:"General emergency status", lifeguard:"Lifeguard / medical status", minfuel:"Minimum fuel status", nordo:"Radio-communication failure status", unlawful:"Unlawful interference status", downed:"Downed aircraft status", medical:"Medical status reported"};
function emergencyAlert(p) {
  if (!p) return null;
  const status = String(p.emergency || "").toLowerCase();
  const codes = [...new Set([...(p.signals?.codes || []), p.squawk].filter(code => Object.hasOwn(emergencyCodes, code)))];
  const statuses = [...new Set([...(p.signals?.statuses || []), status].filter(value => Object.hasOwn(emergencyStatuses, value)))];
  const event = p.events?.find(e => e.kind === "emergency");
  if (!codes.length && !statuses.length && !event) return null;
  const urgent = Boolean(codes.length || statuses.some(value => !["lifeguard", "minfuel"].includes(value)) || (event && !statuses.length));
  const active = Object.hasOwn(emergencyCodes, p.squawk) || (Object.hasOwn(emergencyStatuses, status) && (!urgent || !["lifeguard", "minfuel"].includes(status)));
  const heading = urgent ? "Emergency signal" : "Receiver advisory";
  const title = `${active ? heading : "Earlier " + heading.toLowerCase()} · ${codes.length ? "Squawk " + codes.join(" / ") : p.squawk ? "Current squawk " + p.squawk : "Squawk not reported"}`;
  const triggers = [...codes.map(code => `squawk ${code} (${emergencyCodes[code]})`), ...statuses.map(value => `status “${value}” (${emergencyStatuses[value]})`)];
  const trigger = triggers.length ? "Triggered by " + triggers.join("; ") + "." : event.detail;
  const lastAt = active ? (p.signals?.emergencyFirstAt || event?.firstAt) : (p.signals?.emergencyLastAt || event?.lastAt);
  const time = lastAt ? new Date(lastAt).toLocaleTimeString("en-IE", {timeZone:"Europe/Dublin",hour:"2-digit",minute:"2-digit",second:"2-digit"}) + " Dublin time" : "time not recorded";
  const state = active ? `Currently reported by receiver · first observed ${time}.` : `Last observed ${time}. Current squawk: ${p.squawk || "not reported"}; ${status === "none" ? "receiver reports no current emergency status" : "current emergency status not reported"}.`;
  return {title, trigger, state, active, urgent};
}
function showEmergency(p) {
  const alert = emergencyAlert(p);
  el("emergency-banner").hidden = !alert;
  el("emergency-banner").classList.toggle("emergency-advisory", Boolean(alert && !alert.urgent));
  const fields = {"emergency-title":alert?.title || "", "emergency-aircraft":alert ? [p.flight || p.hex, p.registration].filter(Boolean).join(" · ") : "", "emergency-trigger":alert?.trigger || "", "emergency-state":alert?.state || ""};
  for (const [id, text] of Object.entries(fields)) if (el(id).textContent !== text) el(id).textContent = text;
}
function showFlightEvents(p, watch = []) {
  const container = el("flight-events"); container.replaceChildren();
  showEmergency(p);
  const events = (p?.events || []).filter(e => e.kind !== "emergency");
  for (const event of events.filter(e => e.kind !== "possible-diversion" || !events.some(other => other.kind === "reported-diversion"))) {
    const badge = document.createElement("span"); badge.className = "flight-event " + (event.kind === "emergency" ? "event-emergency" : "event-notice");
    badge.textContent = event.label; container.append(badge);
  }
  container.hidden = !events.length;
  const others = watch.filter(a => a.hex !== p?.hex && a.distanceKm <= 30);
  const other = others.filter(a => emergencyAlert(a)).sort(SkyTraffic.order)[0] || others.filter(a => a.events?.length).sort(SkyTraffic.order)[0];
  const otherAlert = emergencyAlert(other);
  el("nearby-event").classList.toggle("nearby-emergency", Boolean(otherAlert?.urgent));
  el("nearby-event").hidden = !other;
  el("nearby-event").textContent = other ? `${other.flight || other.registration || other.hex} · ${other.distanceKm.toFixed(1)} km away: ${otherAlert ? `${otherAlert.title}. ${otherAlert.trigger} ${otherAlert.state}` : other.events[0].label}` : "";
}
async function refreshRunwayUse() {
  if (demo) { el("runway-live").textContent = "Departures: Unknown · Arrivals: Unknown"; return; }
  const controller = new AbortController(), timeout = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch("./api/data/runways?period=today", {cache:"no-store", signal:controller.signal});
    if (!response.ok) throw Error();
    const data = await response.json();
    const label = item => item?.runway || "Unknown";
    el("runway-live").textContent = `Departures: ${label(data.departures)} · Arrivals: ${label(data.arrivals)}`;
  } catch { el("runway-live").textContent = "Departures: Unknown · Arrivals: Unknown"; } finally { clearTimeout(timeout); }
}
if (typeof fetch === "function") { refreshRunwayUse(); setInterval(refreshRunwayUse, 60000); }
function render(planes, watch = planes) {
  const p = SkyTraffic.select(planes);
  showAircraftType(p);
  showFlightEvents(p, watch);
  el("focus-label").textContent = p ? "Current aircraft · closest to home" : "Current aircraft · none nearby";
  el("card").classList.toggle("empty", !p);
  if (p) {
    const key = p.hex + "|" + p.routeStatus;
    if (key !== selectedKey) {
      selectedKey = key;
      el("card").classList.remove("changed");
      void el("card").offsetWidth;
      el("card").classList.add("changed");
    }
    airlineHeader(p);
    const category = SkyTraffic.classify(p);
    el("card").dataset.kind = category.kind;
    el("badge").textContent = ({arrival:"Arriving", departure:"Departing", likely:"Likely Dublin traffic", other:"Nearby"})[category.kind] || "Nearby";
    el("badge").title = p.runway?.confidence === "position-supported" ? p.runway.basis : category.basis;
    el("distance").textContent = p.distanceKm.toFixed(1);
    el("altitude").textContent =
      p.altitudeFeet == null ? "—" : p.altitudeFeet.toLocaleString();
    const ias = Number.isFinite(p.indicatedAirspeedKnots) && p.indicatedAirspeedKnots >= 0 ? p.indicatedAirspeedKnots : null;
    el("ias").textContent = ias == null ? "—" : Math.round(ias).toLocaleString();
    el("ias-kmh").textContent = ias == null ? "" : "· " + Math.round(ias * 1.852).toLocaleString() + " km/h";
    el("ias").title = ias == null ? "Indicated airspeed not reported by the receiver" : "Reported indicated airspeed";
    el("movement").textContent =
      p.verticalRate == null
        ? "Unknown"
        : p.verticalRate > 200
        ? "↗ Climbing"
        : p.verticalRate < -200
        ? "↘ Descending"
        : "→ Level";
    route(category.kind === "likely" ? { ...p, routeStatus: "uncertain" } : p);
  } else {
    airlineHeader(null);
    el("card").dataset.kind = "other";
    selectedKey = "";
    clearPhoto();
    el("flight").textContent = "";
    el("badge").textContent = "ALL QUIET";
    el("direction").textContent = "Even the planes are on a tea break.";
    el("direction").classList.remove("warning");
    el("city").textContent = "The sky is yours.";
    el("airport").textContent =
      "No aircraft within 10 km of home. Watching for the next one.";
    el("distance").textContent = "—";
    el("altitude").textContent = "—";
    el("ias").textContent = "—";
    el("ias-kmh").textContent = "";
    el("ias").title = "";
    el("movement").textContent = "—";
  }
  radar(planes, p);
}
function offline() {
  document.title = pageTitle;
  showAircraftType(null);
  showFlightEvents(null);
  el("runway-live").textContent = "Departures: Unknown · Arrivals: Unknown";
  el("focus-label").textContent = "Live view paused · receiver unavailable";
  airlineHeader(null);
  document.body.classList.add("offline");
  clearPhoto();
  selectedKey = "";
  el("status").textContent = "Receiver offline";
  el("flight").textContent = "SIGNAL LOST";
  el("badge").textContent = "RECONNECTING";
  el("direction").textContent = "Back in a moment";
  el("direction").classList.remove("warning");
  el("city").textContent = "Watching for a signal.";
  el("airport").textContent =
    "The receiver is unavailable. Retrying automatically.";
  ["distance", "altitude", "movement", "ias"].forEach(
    (id) => (el(id).textContent = "—")
  );
  el("ias-kmh").textContent = "";
  el("ias").title = "";
  el("updated").textContent = lastSuccess
    ? "Last received " + lastSuccess.toLocaleTimeString()
    : "No connection to receiver";
  radar([], null);
}
async function refresh() {
  try {
    if (demo) {
      if (scenario === "offline") {
        offline();
        el("status").textContent = "Demo · offline preview";
        el("mode").textContent = "DEMONSTRATION / SAMPLE DATA";
        return;
      }
      const sample = examples.map((p) => ({ ...p }));
      if (scenario === "dubai") {
        sample[0].origin = "Dubai (DXB)";
        sample[0].originCode = "OMDB";
        sample[0].airlineName = "Emirates";
        sample[0].airlineIcao = "UAE";
        sample[0].reportedFlightNumber = "EK161";
      }
      if (scenario === "uncertain") sample[0].routeStatus = "uncertain";
      if (scenario === "departure") {
        sample[0].origin = "Dublin (DUB)";
        sample[0].destination = "Paris (CDG)";
        sample[0].originCode = "EIDW";
        sample[0].destinationCode = "LFPG";
        sample[0].verticalRate = 800;
      }
      show(scenario === "quiet" ? [] : sample);
      return;
    }
    const controller = new AbortController(),
      timer = setTimeout(() => controller.abort(), 10000);
    let response;
    try {
      response = await fetch("./api/data/aircraft", {
        cache: "no-store",
        signal: controller.signal,
      });
    } finally {
      clearTimeout(timer);
    }
    if (!response.ok) throw Error("Feed unavailable");
    const planes = await response.json();
    if (!Array.isArray(planes)) throw Error("Invalid feed");
    show(planes);
  } catch {
    offline();
  } finally {
    if (!demo) setTimeout(refresh, 5000);
  }
}
refresh();
