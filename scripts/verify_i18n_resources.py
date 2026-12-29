#!/usr/bin/env python3
"""校验全部 8 套 Android strings.xml 完整性、XML 转义、占位符一致性及 Kotlin/XML 引用。"""

from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES_DIR = ROOT / "android" / "app" / "src" / "main" / "res"
JAVA_DIR = ROOT / "android" / "app" / "src" / "main" / "java"
LAYOUT_DIR = RES_DIR / "layout"

LOCALE_DIRS = [
    "values",
    "values-zh-rHK",
    "values-zh-rMO",
    "values-zh-rTW",
    "values-en",
    "values-ja",
    "values-es",
    "values-de",
]

FMT_SPEC_RE = re.compile(r"%(\d+\$)?[sdf]")
UNESCAPED_APOS_RE = re.compile(r"(?<!\\)'")
KT_STRING_REF_RE = re.compile(r"\bR\.string\.([A-Za-z0-9_]+)\b")
XML_STRING_REF_RE = re.compile(r"@string/([A-Za-z0-9_]+)")


def parse_strings(path: Path) -> dict[str, str]:
    tree = ET.parse(path)
    root = tree.getroot()
    result: dict[str, str] = {}
    for elem in root.findall("string"):
        name = elem.attrib.get("name", "")
        text = elem.text or ""
        if name in result:
            raise ValueError(f"Duplicate key {name} in {path}")
        if UNESCAPED_APOS_RE.search(text):
            raise ValueError(f"Unescaped apostrophe in {path} key={name}: {text}")
        result[name] = text
    return result


def main() -> int:
    errors: list[str] = []
    parsed: dict[str, dict[str, str]] = {}

    for d in LOCALE_DIRS:
        xml_path = RES_DIR / d / "strings.xml"
        if not xml_path.exists():
            errors.append(f"Missing {xml_path}")
            continue
        try:
            parsed[d] = parse_strings(xml_path)
        except Exception as exc:
            errors.append(f"Parse error in {xml_path}: {exc}")

    if "values" not in parsed:
        for err in errors:
            print("ERROR:", err)
        return 1

    base = parsed["values"]
    base_keys = set(base.keys())

    for d, mapping in parsed.items():
        if d == "values":
            continue
        keys = set(mapping.keys())
        missing = sorted(base_keys - keys)
        extra = sorted(keys - base_keys)
        if missing:
            errors.append(f"{d}: missing keys: {missing[:10]}")
        if extra:
            errors.append(f"{d}: extra keys: {extra[:10]}")
        for key in sorted(base_keys & keys):
            base_specs = sorted(m.group(0) for m in FMT_SPEC_RE.finditer(base[key]))
            cur_specs = sorted(m.group(0) for m in FMT_SPEC_RE.finditer(mapping[key]))
            if base_specs != cur_specs:
                errors.append(
                    f"{d} key={key}: format spec mismatch base={base_specs} vs cur={cur_specs}"
                )

    # 检查 Kotlin 与 XML 中所有 R.string.* / @string/* 引用是否都存在
    referenced: set[str] = set()
    for kt in JAVA_DIR.rglob("*.kt"):
        text = kt.read_text(encoding="utf-8")
        for m in KT_STRING_REF_RE.finditer(text):
            referenced.add(m.group(1))
    for xml_file in RES_DIR.rglob("*.xml"):
        if xml_file.name == "strings.xml":
            continue
        text = xml_file.read_text(encoding="utf-8")
        for m in XML_STRING_REF_RE.finditer(text):
            referenced.add(m.group(1))
    manifest = ROOT / "android" / "app" / "src" / "main" / "AndroidManifest.xml"
    if manifest.exists():
        for m in XML_STRING_REF_RE.finditer(manifest.read_text(encoding="utf-8")):
            referenced.add(m.group(1))

    missing_refs = sorted(referenced - base_keys)
    if missing_refs:
        errors.append(f"Missing R.string definitions referenced in code/xml: {missing_refs}")

    if errors:
        for err in errors:
            print("ERROR:", err)
        return 1

    print(
        f"OK: {len(LOCALE_DIRS)} locale files verified, {len(base_keys)} keys each, "
        f"{len(referenced)} code/xml references all valid."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
