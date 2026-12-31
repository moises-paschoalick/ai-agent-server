"""Generate dedicated video pages and the public sitemap from the series catalog."""
import json
import re
import xml.etree.ElementTree as ET
from html import escape, unescape
from pathlib import Path
from urllib.parse import urlsplit

SITE_URL = "https://moises-paschoalick.github.io/ai-agent-server/"
SCHEMA = "https://schema.org"
SITEMAP = "http://www.sitemaps.org/schemas/sitemap/0.9"
VIDEO = "http://www.google.com/schemas/sitemap-video/1.1"
PAGES = (
    "", "docs/", "docs/quickstart.html", "docs/models.html", "docs/tools.html",
    "architecture.html", "run-lifecycle.html", "series/",
    "questions/", "questions/ai-tool-query-postgres/", "questions/ai-tool-wrong-data/",
    "pt-br/", "pt-br/inicio-rapido/", "pt-br/perguntas/",
    "pt-br/perguntas/tool-consulta-postgres/", "pt-br/perguntas/tool-retorna-dado-errado/",
)


def episode_content(series, key, duration):
    article = re.search(rf'<article\b[^>]* id="{re.escape(key)}"[^>]*>(.*?)</article>', series, re.S)
    if article is None:
        raise ValueError(f"Missing series entry for {key}")
    chapters = [
        (int(start), unescape(name))
        for start, name in re.findall(r'<button data-player="[^"]+" data-t="(\d+)">[^<]+</button> ([^<]+)</li>', article[1])
    ]
    if not chapters or sorted({start for start, _ in chapters}) != [start for start, _ in chapters] or chapters[-1][0] >= duration:
        raise ValueError(f"Invalid chapters for {key}")
    transcript = re.search(r'<details><summary>Transcript</summary>(.*?)</details>', article[1], re.S)
    if transcript is None:
        raise ValueError(f"Missing transcript for {key}")
    paragraphs = [unescape(p) for p in re.findall(r"<p>(.*?)</p>", transcript[1], re.S)]
    return chapters, paragraphs


def write_episode(path, video, key, chapters, transcript, duration):
    url = video["url"]
    name = escape(video["name"])
    description = escape(video["description"])
    poster = escape(video["thumbnailUrl"][0])
    content = escape(video["contentUrl"])
    title = f"{name} | Agent Server"
    clips = [
        {
            "@type": "Clip", "name": label, "startOffset": start,
            "endOffset": chapters[index + 1][0] if index + 1 < len(chapters) else duration,
            "url": f"{url}?t={start}",
        }
        for index, (start, label) in enumerate(chapters)
    ]
    structured = {
        "@context": SCHEMA,
        "@graph": [
            {
                "@type": "BreadcrumbList",
                "itemListElement": [
                    {"@type": "ListItem", "position": 1, "name": "Agent Server", "item": SITE_URL},
                    {"@type": "ListItem", "position": 2, "name": "Video series", "item": SITE_URL + "series/"},
                    {"@type": "ListItem", "position": 3, "name": video["name"], "item": url},
                ],
            },
            {**video, "isPartOf": {"@id": SITE_URL + "series/#page"}, "hasPart": clips},
        ],
    }
    data = json.dumps(structured, ensure_ascii=False, indent=2).replace("<", "\\u003c")
    chapter_list = "\n".join(
        f'      <li><a href="?t={start}#video" data-start="{start}">{start // 60}:{start % 60:02d}</a> {escape(label)}</li>'
        for start, label in chapters
    )
    transcript_html = "\n".join(f"    <p>{escape(paragraph)}</p>" for paragraph in transcript)
    path.write_text(f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
<meta name="description" content="{description}">
<link rel="canonical" href="{escape(url)}">
<meta property="og:type" content="video.other">
<meta property="og:site_name" content="Agent Server">
<meta property="og:url" content="{escape(url)}">
<meta property="og:title" content="{name}">
<meta property="og:description" content="{description}">
<meta property="og:image" content="{poster}">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="../../assets/agent-icon.svg" type="image/svg+xml">
<link rel="stylesheet" href="../../assets/site.css">
<script type="application/ld+json">
{data}
</script>
<script src="../../assets/watch.js" defer></script>
</head>
<body>
<header class="site-header">
  <div class="wrap site-bar">
    <a class="brand" href="../../"><img src="../../assets/agent-server.svg" width="187" height="32" alt="Agent Server"></a>
    <nav aria-label="Main navigation">
      <a href="../">Video series</a>
      <a href="../../docs/quickstart.html">Quickstart</a>
    </nav>
  </div>
</header>
<main class="wrap guide watch">
  <h1>{name}</h1>
  <video id="video" controls playsinline preload="metadata" width="960" height="540" poster="{poster}" aria-label="{name}">
    <source src="{content}" type="video/mp4">
    <track kind="captions" src="../videos/{key}.vtt" srclang="en" label="English" default>
  </video>
  <p>{description}</p>
  <section aria-labelledby="chapters">
    <h2 id="chapters">Chapters</h2>
    <ol class="watch-chapters">
{chapter_list}
    </ol>
  </section>
  <section aria-labelledby="transcript">
    <h2 id="transcript">Transcript</h2>
{transcript_html}
  </section>
</main>
</body>
</html>
""", encoding="utf-8")


def build_search(site):
    series = (site / "series/index.html").read_text(encoding="utf-8")
    schema = re.search(r'<script type="application/ld\+json">(.*?)</script>', series, re.S)
    videos = [entry for entry in json.loads(schema[1])["@graph"] if entry["@type"] == "VideoObject"]
    watch_dir = site / "series/watch"
    watch_dir.mkdir(exist_ok=True)

    ET.register_namespace("", SITEMAP)
    ET.register_namespace("video", VIDEO)
    urls = ET.Element(f"{{{SITEMAP}}}urlset")
    for page in PAGES:
        entry = ET.SubElement(urls, f"{{{SITEMAP}}}url")
        ET.SubElement(entry, f"{{{SITEMAP}}}loc").text = SITE_URL + page

    for video in videos:
        key = Path(urlsplit(video["contentUrl"]).path).stem
        time = re.fullmatch(r"PT(?:(\d+)M)?(\d+)S", video["duration"])
        duration = int(time[1] or 0) * 60 + int(time[2])
        filename = Path(urlsplit(video["url"]).path).name
        if f'href="watch/{filename}"' not in series:
            raise ValueError(f"Missing episode link for {filename}")
        chapters, transcript = episode_content(series, key, duration)
        write_episode(watch_dir / filename, video, key, chapters, transcript, duration)

        entry = ET.SubElement(urls, f"{{{SITEMAP}}}url")
        ET.SubElement(entry, f"{{{SITEMAP}}}loc").text = video["url"]
        media = ET.SubElement(entry, f"{{{VIDEO}}}video")
        for tag, value in (
            ("thumbnail_loc", video["thumbnailUrl"][0]), ("title", video["name"]),
            ("description", video["description"]), ("content_loc", video["contentUrl"]),
            ("duration", str(duration)), ("publication_date", video["uploadDate"]),
        ):
            ET.SubElement(media, f"{{{VIDEO}}}{tag}").text = value

    ET.ElementTree(urls).write(site / "sitemap.xml", encoding="utf-8", xml_declaration=True)
    print(f"site/sitemap.xml: {len(urls)} pages, including {len(videos)} video pages")
