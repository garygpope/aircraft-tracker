const el = (id) => document.getElementById(id);
let cityKey = "",
  photoGeneration = 0;
const pictures = new Map();
export function clearPhoto() {
  photoGeneration++;
  cityKey = "";
  el("photo").classList.remove("loaded");
  el("credit").replaceChildren();
}
const plain = (html) =>
  new DOMParser()
    .parseFromString(html || "", "text/html")
    .body.textContent.trim();
// Accept photographic city scenes only. Missing evidence falls back to our labelled illustration.
const normalize = value => String(value || "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
const nonPhoto = /\b(flag(?:s)?|coat[ _-]of[ _-]arms|coats of arms|logo(?:s)?|emblem(?:s)?|insignia|locator|maps?|diagram(?:s)?|charts?|drawings?|illustration(?:s)?|paintings?|posters?|stamps?|banknotes?|screenshots?|collages?|montages?|renders?|renderings?|ai[ _-]generated|computer[ _-]generated)\b/i;
function cityPhotograph(page, city) {
  const info = page.imageinfo?.[0], m = info?.extmetadata;
  if (!info || !m || info.mediatype !== "BITMAP" || info.mime !== "image/jpeg" ||
      !/\.jpe?g$/i.test(page.title || "") || !Number.isFinite(info.width) || !Number.isFinite(info.height) || info.width < 640 || info.height < 360 || info.width < info.height) return false;
  const text = [page.title, plain(m.ObjectName?.value), plain(m.ImageDescription?.value), plain(m.Categories?.value)].join(" ").replace(/_/g, " ");
  if (nonPhoto.test(text) || !normalize(text).includes(normalize(city))) return false;
  if (!/\b(city|town|skyline|cityscape|panoram[a-z]*|aerial|urban|street|buildings?|architecture|bridges?|cathedral|castle|harbou?r|waterfront|downtown|city[ -]cent(?:er|re))\b/i.test(text)) return false;
  const camera = Array.isArray(info.metadata) && info.metadata.some(item => /^(Make|Model)$/i.test(item.name) && typeof item.value === "string" && item.value.trim());
  return Boolean(camera || /\bphotograph(?:s|y|ic)?\b/i.test(text));
}
const cityArticle = city => ({Luxembourg: "Luxembourg City", Kuwait: "Kuwait City", Panama: "Panama City", Guatemala: "Guatemala City", Mexico: "Mexico City"})[city] || city;
async function cityPhoto(city) {
  if (pictures.has(city) && pictures.get(city).expires > Date.now())
    return pictures.get(city).promise;
  const promise = (async () => {
    try {
      async function commons(extra) {
        const query = new URLSearchParams({
          origin: "*",
          action: "query",
          format: "json",
          prop: "imageinfo",
          iiprop: "url|extmetadata|metadata|mime|mediatype|size",
          iiurlwidth: "960",
          ...extra,
        });
        const response = await fetch(
          "https://commons.wikimedia.org/w/api.php?" + query,
          { signal: AbortSignal.timeout(7000) }
        );
        if (!response.ok) return null;
        const data = await response.json();
        for (const page of Object.values(data.query?.pages || {}).sort((a, b) => (a.index ?? Infinity) - (b.index ?? Infinity))) {
          const info = page.imageinfo?.[0],
            m = info?.extmetadata;
          if (!cityPhotograph(page, city)) continue;
          const license = plain(m.LicenseShortName?.value),
            artist = plain(m.Artist?.value);
          if (!artist || !license || !/^(CC|Public domain|PDM)/i.test(license))
            continue;
          const image = info.thumburl || info.url,
            source = info.descriptionurl;
          if (
            !/^https:\/\/[^/]*wikimedia\.org\//.test(image) ||
            !/^https:\/\/commons\.wikimedia\.org\//.test(source)
          )
            continue;
          return { image, source, artist, license };
        }
        return null;
      }
      try {
        const response = await fetch(
          "https://en.wikipedia.org/api/rest_v1/page/summary/" +
            encodeURIComponent(cityArticle(city)),
          { signal: AbortSignal.timeout(5000) }
        );
        if (response.ok) {
          const summary = await response.json();
          if (summary.type === "standard" && summary.originalimage) {
            const path = new URL(summary.originalimage.source).pathname;
            // Wikipedia-hosted images can be non-free; use Commons originals only.
            if (path.includes("/commons/")) {
              const pieces = path.split("/"),
                file = decodeURIComponent(
                  path.includes("/thumb/")
                    ? pieces[pieces.length - 2]
                    : pieces[pieces.length - 1]
                );
              // Do not request metadata for an obvious flag, vector, map or emblem.
              const match = /\.jpe?g$/i.test(file) && !nonPhoto.test(file.replace(/_/g, " "))
                ? await commons({ titles: "File:" + file }) : null;
              if (match) return match;
            }
          }
        }
      } catch {}
      return await commons({
        generator: "search",
        gsrsearch:
          '"' + city.replace(/["|]/g, "") + '" skyline filetype:bitmap -flag -logo -map -drawing -illustration',
        gsrnamespace: "6",
        gsrlimit: "5",
      });
    } catch {
      return null;
    }
  })();
  pictures.set(city, { promise, expires: Date.now() + 10 * 60 * 1000 });
  if (pictures.size > 40) pictures.delete(pictures.keys().next().value);
  return promise;
}
export async function setPhoto(city) {
  if (!city || city === cityKey) return;
  clearPhoto();
  cityKey = city;
  const generation = photoGeneration;
  // A neutral illustration stays visible if no properly credited city photo is available.
  el("photo").src = "./city-fallback.svg";
  el("photo").alt = "Generic city illustration";
  el("photo").classList.add("loaded");
  el("credit").textContent =
    "City illustration · finding a photograph of " + city;
  const result = await cityPhoto(city);
  if (generation !== photoGeneration) return;
  if (!result) {
    el("credit").textContent =
      "City illustration · no city photograph available";
    return;
  }
  const image = new Image();
  image.onload = () => {
    if (generation !== photoGeneration) return;
    el("photo").src = result.image;
    el("photo").alt = city + " city photograph";
    el("photo").classList.add("loaded");
    const a = document.createElement("a");
    a.href = result.source;
    a.target = "_blank";
    a.rel = "noopener noreferrer";
    a.textContent = `Photo: ${result.artist} · ${result.license} · Wikimedia Commons`;
    el("credit").replaceChildren(a);
  };
  image.onerror = () => {
    if (generation === photoGeneration)
      el("credit").textContent = "City illustration · photograph unavailable";
  };
  image.src = result.image;
}
