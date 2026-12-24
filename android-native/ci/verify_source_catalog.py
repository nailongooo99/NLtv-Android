"""Offline checks for the built-in VOD catalog and Release configuration."""
import hashlib
import json
import re
from pathlib import Path
from urllib.parse import urlsplit, parse_qsl

ROOT = Path(__file__).resolve().parents[1]
rows = json.loads((ROOT / "app/src/main/assets/vod_sources.json").read_text(encoding="utf-8"))
audit = json.loads((ROOT / "ci/source-audit.json").read_text(encoding="utf-8"))
assert len(rows) == audit["total"]
assert len({row["key"] for row in rows}) == len(rows)
assert audit["total"] == audit["existing"] + sum(audit["new_by_collection"].values())
assert sum(row["isAdult"] for row in rows) == audit["adult"]
assert sum(row["defaultEnabled"] for row in rows) == audit["default_enabled"]
identities = set()
for row in rows:
    u = urlsplit(row["url"])
    assert u.scheme in {"http", "https"} and u.hostname and not u.username and not u.password and not u.fragment
    identity = (u.scheme, u.netloc.lower(), u.path.rstrip("/") or "/",
                tuple((k,v) for k,v in parse_qsl(u.query, keep_blank_values=True) if k not in {"ac","pg","wd","ids","t"}))
    assert identity not in identities, "Duplicate request endpoint"
    identities.add(identity)
    assert re.fullmatch(r"vod_[0-9a-f]{24}", row["key"])
    assert row["localVod"] and row["protocol"] == "maccms"
    assert row["origins"] and row["categories"]
    if row["isAdult"]:
        assert row["categories"] == ["成人内容"] and not row["defaultEnabled"]
    assert not any(k in row for k in ("jar", "spider", "script"))
for source in ("static-main", "tvbox1-main"):
    assert any(origin["collection"] == source for row in rows for origin in row["origins"])
gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
assert 'implementation("io.github.suqi8.coui.kmp:coui-ui:2.3.0")' in gradle
assert 'implementation("io.github.suqi8.coui.kmp:coui-icons:2.3.0")' in gradle
assert "androidx.compose.material3:material3" not in gradle
assert all(term in gradle for term in ("isMinifyEnabled = true", "isShrinkResources = true", "signingConfig = null", "minSdk = 33"))
assert "android.enableR8.fullMode=true" in (ROOT / "gradle.properties").read_text()
for file in (ROOT / "app/src/main/java").rglob("*.kt"):
    assert "androidx.compose.material3" not in file.read_text(encoding="utf-8"), file.name
print(f"PASS: {len(rows)} unique catalog entries; source metadata, adult defaults, COUI dependencies and R8 settings")
