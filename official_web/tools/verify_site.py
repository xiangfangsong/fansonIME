"""Read-only static-site checks, with a short-lived loopback HTTP server.

Uses Python's standard library; no browser, device, third-party network, or data.
Apache-2.0; see ../LICENSE.txt.
"""
from html.parser import HTMLParser
from http.client import HTTPConnection
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlsplit
import functools
import hashlib
import json
import re
import threading

ROOT = Path(__file__).resolve().parents[1]
RELEASE = "https://gitee.com/xiangfangsong/fanson-ime/releases"
VOID = {"area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr"}


class Page(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.links = []
        self.resources = []
        self.ids = set()
        self.stack = []
        self.h1 = self.main = 0
        self.csp = ""
        self.lang = ""
        self.title = self.description = False

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag not in VOID:
            self.stack.append(tag)
        if "id" in a:
            assert a["id"] not in self.ids, f"duplicate id: {a['id']}"
            self.ids.add(a["id"])
        if tag == "html":
            self.lang = a.get("lang")
        if tag == "title":
            self.title = True
        if tag == "h1":
            self.h1 += 1
        if tag == "main":
            self.main += 1
        if tag == "a":
            assert a.get("href"), "empty link"
            self.links.append(a["href"])
        if tag == "img":
            assert "alt" in a and a.get("width") and a.get("height"), "image metadata missing"
        if tag in {"script", "img", "source", "iframe", "video", "audio"} and a.get("src"):
            self.resources.append(a["src"])
        if tag == "link" and a.get("href"):
            self.resources.append(a["href"])
        if tag == "meta":
            if a.get("name") == "description":
                self.description = bool(a.get("content"))
            if a.get("http-equiv", "").lower() == "content-security-policy":
                self.csp = a.get("content", "")
        assert not any(k.startswith("on") for k in a), "inline event handler"
        assert "style" not in a, "inline style bypasses local CSS policy"

    def handle_endtag(self, tag):
        assert self.stack and self.stack[-1] == tag, f"unbalanced </{tag}> after {self.stack[-3:]}"
        self.stack.pop()


def main():
    pages = {}
    for path in sorted(ROOT.glob("*.html")):
        p = Page()
        source = path.read_text(encoding="utf-8")
        p.feed(source)
        p.close()
        assert not p.stack, f"unclosed tags: {path.name}"
        assert p.lang == "zh-CN" and p.h1 == 1 and p.main == 1, path.name
        assert p.title and p.description, path.name
        assert "connect-src 'none'" in p.csp and "object-src 'none'" in p.csp, path.name
        assert RELEASE in p.links and "永不联网" in source, path.name
        pages[path.name] = p
    assert len(pages) == 6, f"expected six pages, got {len(pages)}"

    checked = 0
    for name, p in pages.items():
        for href in p.links + p.resources:
            u = urlsplit(href)
            if u.scheme or u.netloc:
                assert href not in p.resources, f"remote automatic resource: {href}"
                assert u.scheme == "https", href
                continue
            assert not u.path.startswith("/"), f"root-only URL breaks subdirectory deployment: {href}"
            target = (ROOT / (unquote(u.path) or name)).resolve()
            assert target.is_relative_to(ROOT), f"link escapes site: {href}"
            assert target.is_file(), f"missing {name} -> {href}"
            if u.fragment:
                assert target.suffix == ".html" and u.fragment in pages[target.name].ids, f"missing anchor {href}"
            checked += 1

    css = (ROOT / "assets/site.css").read_text(encoding="utf-8")
    assert "@import" not in css and not re.search(r"url\(\s*['\"]?(?:https?:)?//", css)
    assert "prefers-reduced-motion" in css and ":focus-visible" in css
    assert "max-width:760px" in css
    script = (ROOT / "assets/site.js").read_text(encoding="utf-8")
    assert not re.search(r"\b(fetch|XMLHttpRequest|WebSocket|localStorage|sessionStorage)\b|document\.cookie|sendBeacon", script)
    assert "aria-expanded" in script and "Escape" in script
    source = json.loads((ROOT / "assets/ASSET_SOURCES.json").read_text(encoding="utf-8"))
    for item in source["screenshots"]:
        blob = (ROOT / "assets" / item["file"]).read_bytes()
        assert hashlib.sha256(blob).hexdigest() == item["sha256"], item["file"]

    class QuietHandler(SimpleHTTPRequestHandler):
        def log_message(self, *_):
            pass

    handler = functools.partial(QuietHandler, directory=str(ROOT))
    with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        paths = ["/"] + list(pages) + [str(p.relative_to(ROOT)).replace("\\", "/") for p in (ROOT / "assets").rglob("*") if p.is_file()] + ["LICENSE.txt"]
        try:
            for path in paths:
                conn = HTTPConnection("127.0.0.1", server.server_port, timeout=5)
                conn.request("GET", "/" + path.lstrip("/"))
                response = conn.getresponse()
                assert response.status == 200 and response.read(), (path, response.status)
                if path.endswith(".html") or path == "/":
                    assert "text/html" in response.getheader("Content-Type", ""), path
                conn.close()
        finally:
            server.shutdown()
            thread.join(timeout=5)
    print(f"PASS: {len(pages)} HTML pages; {checked} local links/resources/anchors; {len(source['screenshots'])} source hashes; {len(paths)} HTTP 200 responses.")
    print("PASS: no remote automatic assets or application network APIs; metadata, balanced tags and key accessibility attributes present.")
    print("LIMIT: static checks do not prove browser rendering, actual runtime requests, accessibility or remote-link availability.")


if __name__ == "__main__":
    main()
