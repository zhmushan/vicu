#!/usr/bin/env python3
"""Export Apple Localizable.xcstrings into Android strings.xml resources.

Reads `Resources/Localizable.xcstrings` using Python 3 stdlib only, normalizes
resource keys, converts Swift/printf placeholders (`%@`, `%lld`, `%ld`, `%.2f`,
etc.) into Android positional placeholders (`%1$s`, `%1$d`, `%1$.2f`), handles
`<plurals>` and `formatted="false"` edge cases, validates generated XML, and
writes deterministic `values/strings.xml` + `values-zh-rCN/strings.xml`.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Optional, Tuple

LOCALE_TO_RES_DIR: Dict[str, str] = {
    "en": "values",
    "zh-Hans": "values-zh-rCN",
}

PLURAL_QUANTITY_ORDER: Tuple[str, ...] = ("zero", "one", "two", "few", "many", "other")

JAVA_KOTLIN_KEYWORDS = {
    "abstract", "as", "assert", "boolean", "break", "byte", "case", "catch",
    "char", "class", "const", "continue", "default", "do", "double", "else",
    "enum", "extends", "false", "final", "finally", "float", "for", "fun",
    "goto", "if", "implements", "import", "in", "instanceof", "int",
    "interface", "is", "long", "native", "new", "null", "object", "package",
    "private", "protected", "public", "return", "short", "static", "strictfp",
    "super", "switch", "synchronized", "this", "throw", "throws", "transient",
    "true", "try", "typeof", "val", "var", "void", "volatile", "when", "while",
}

SWIFT_PLACEHOLDER_RE = re.compile(
    r"%(?:%|(?P<pos>\d+\$)?(?P<flags>[-+# 0]*)(?P<width>\d+)?(?P<prec>\.\d+)?(?P<len>hh|h|ll|l|q|L|z|t|j)?(?P<conv>[@dDuUxXoOfeEgGcCsSpaAFi]))"
)

RESIDUAL_SWIFT_TOKEN_RE = re.compile(r"%(?:\d+\$)?(?:ll|l|hh|h|q)?[@]|%(?:\d+\$)?(?:ll|l)[diuoxX]")


@dataclass
class ConvertedText:
    xml_text: str
    formatted_false: bool
    converted_placeholders: int


def normalize_resource_key(raw_key: str) -> str:
    key = re.sub(r"[^a-zA-Z0-9_]", "_", raw_key).lower()
    key = re.sub(r"_+", "_", key).strip("_")
    if not key or key[0].isdigit() or key in JAVA_KOTLIN_KEYWORDS:
        key = f"k_{key}" if key else "k_empty"
    return key


def map_specifier(conv: str) -> str:
    if conv == "@":
        return "s"
    if conv in ("d", "D", "i", "u", "U"):
        return "d"
    if conv in ("o", "O"):
        return "o"
    if conv in ("x", "X"):
        return conv
    if conv in ("f", "F"):
        return "f"
    if conv in ("e", "E"):
        return conv
    if conv in ("g", "G"):
        return conv
    if conv in ("a", "A"):
        return conv
    if conv in ("c", "C"):
        return "c"
    if conv in ("s", "S"):
        return "s"
    if conv == "p":
        return "s"
    raise ValueError(f"Unsupported format conversion: %{conv}")


def escape_android_xml_text(text: str) -> str:
    # Escape backslashes and XML/Android string-resource characters before newline translation.
    out = text.replace("\r\n", "\n").replace("\r", "\n")
    out = out.replace("\\", "\\\\")
    out = out.replace("&", "&amp;")
    out = out.replace("<", "&lt;")
    out = out.replace(">", "&gt;")
    out = out.replace("'", "\\'")
    out = out.replace('"', '\\"')
    out = out.replace("\n", "\\n")
    out = out.replace("\t", "\\t")
    if out.startswith("@"):
        out = "\\" + out
    elif out.startswith("?"):
        out = "\\" + out
    return out


def convert_placeholders_and_escape(raw_value: str) -> ConvertedText:
    parts: List[str] = []
    literal_indices: List[int] = []
    last_end = 0
    next_index = 1
    converted_count = 0

    for match in SWIFT_PLACEHOLDER_RE.finditer(raw_value):
        if match.start() > last_end:
            literal_indices.append(len(parts))
            parts.append(raw_value[last_end:match.start()])

        token = match.group(0)
        if token == "%%":
            parts.append("%%")
        else:
            pos = match.group("pos")
            if pos is None:
                pos = f"{next_index}$"
                next_index += 1
            flags = match.group("flags") or ""
            width = match.group("width") or ""
            prec = match.group("prec") or ""
            java_conv = map_specifier(match.group("conv"))
            parts.append(f"%{pos}{flags}{width}{prec}{java_conv}")
            converted_count += 1

        last_end = match.end()

    if last_end < len(raw_value):
        literal_indices.append(len(parts))
        parts.append(raw_value[last_end:])

    has_placeholders = converted_count > 0
    has_literal_percent = any("%" in parts[idx] for idx in literal_indices)
    formatted_false = False

    if has_literal_percent:
        if has_placeholders:
            for idx in literal_indices:
                parts[idx] = parts[idx].replace("%", "%%")
        else:
            formatted_false = True

    combined = "".join(parts)
    escaped = escape_android_xml_text(combined)
    return ConvertedText(
        xml_text=escaped,
        formatted_false=formatted_false,
        converted_placeholders=converted_count,
    )


def build_key_mapping(strings_dict: dict) -> Dict[str, str]:
    mapping: Dict[str, str] = {}
    reverse: Dict[str, str] = {}
    for raw_key in sorted(strings_dict.keys()):
        android_key = normalize_resource_key(raw_key)
        if android_key in reverse:
            raise ValueError(
                f"Android key collision: '{raw_key}' and '{reverse[android_key]}' both normalize to '{android_key}'"
            )
        reverse[android_key] = raw_key
        mapping[raw_key] = android_key
    return mapping


def render_strings_xml(
    strings_dict: dict,
    key_mapping: Dict[str, str],
    locale: str,
    plural_keys: set,
) -> Tuple[str, dict]:
    lines: List[str] = [
        '<?xml version="1.0" encoding="utf-8"?>',
        "<!-- Generated by android/upstream/scripts/export_strings.py from Resources/Localizable.xcstrings. DO NOT EDIT MANUALLY. -->",
        "<resources>",
    ]

    string_count = 0
    plural_count = 0
    placeholder_count = 0
    formatted_false_count = 0

    for raw_key in sorted(strings_dict.keys()):
        android_key = key_mapping[raw_key]
        entry = strings_dict[raw_key]
        locs = entry.get("localizations", {})
        loc = locs.get(locale) or locs.get("en")
        if loc is None:
            raise ValueError(f"Missing localization for key '{raw_key}' in locale '{locale}' and fallback 'en'")

        if raw_key in plural_keys:
            plural_count += 1
            lines.append(f'    <plurals name="{android_key}">')
            plural_map = loc.get("variations", {}).get("plural", {})
            if plural_map:
                quantities = [q for q in PLURAL_QUANTITY_ORDER if q in plural_map]
                for extra_q in sorted(plural_map.keys()):
                    if extra_q not in quantities:
                        quantities.append(extra_q)
                for qty in quantities:
                    val = plural_map[qty].get("stringUnit", {}).get("value")
                    if val is None:
                        raise ValueError(f"Missing stringUnit.value for plural '{raw_key}'[{qty}] in '{locale}'")
                    conv = convert_placeholders_and_escape(val)
                    placeholder_count += conv.converted_placeholders
                    lines.append(f'        <item quantity="{qty}">{conv.xml_text}</item>')
            else:
                val = loc.get("stringUnit", {}).get("value")
                if val is None:
                    raise ValueError(f"Missing stringUnit.value for plural fallback '{raw_key}' in '{locale}'")
                conv = convert_placeholders_and_escape(val)
                placeholder_count += conv.converted_placeholders
                lines.append(f'        <item quantity="other">{conv.xml_text}</item>')
            lines.append("    </plurals>")
        else:
            string_count += 1
            val = loc.get("stringUnit", {}).get("value")
            if val is None:
                raise ValueError(f"Missing stringUnit.value for '{raw_key}' in '{locale}'")
            conv = convert_placeholders_and_escape(val)
            placeholder_count += conv.converted_placeholders
            if conv.formatted_false:
                formatted_false_count += 1
                lines.append(f'    <string name="{android_key}" formatted="false">{conv.xml_text}</string>')
            else:
                lines.append(f'    <string name="{android_key}">{conv.xml_text}</string>')

    lines.append("</resources>")
    xml_content = "\n".join(lines) + "\n"
    stats = {
        "locale": locale,
        "string_count": string_count,
        "plural_count": plural_count,
        "total_entries": string_count + plural_count,
        "placeholder_count": placeholder_count,
        "formatted_false_count": formatted_false_count,
    }
    return xml_content, stats


def validate_xml_content(xml_content: str, locale: str) -> Tuple[set, set]:
    root = ET.fromstring(xml_content)
    if root.tag != "resources":
        raise ValueError(f"[{locale}] Expected <resources> root tag, got <{root.tag}>")

    string_names: set = set()
    plural_names: set = set()

    for child in root:
        name = child.attrib.get("name")
        if not name:
            raise ValueError(f"[{locale}] Missing name attribute on <{child.tag}>")
        if child.tag == "string":
            if name in string_names:
                raise ValueError(f"[{locale}] Duplicate <string name='{name}'>")
            string_names.add(name)
            text = child.text or ""
            if RESIDUAL_SWIFT_TOKEN_RE.search(text):
                raise ValueError(f"[{locale}] Unconverted Swift placeholder in <string name='{name}'>: {text}")
        elif child.tag == "plurals":
            if name in plural_names:
                raise ValueError(f"[{locale}] Duplicate <plurals name='{name}'>")
            plural_names.add(name)
            for item in child:
                if item.tag != "item":
                    raise ValueError(f"[{locale}] Unexpected child <{item.tag}> inside <plurals name='{name}'>")
                text = item.text or ""
                if RESIDUAL_SWIFT_TOKEN_RE.search(text):
                    raise ValueError(f"[{locale}] Unconverted Swift placeholder in <plurals name='{name}'>: {text}")
        else:
            raise ValueError(f"[{locale}] Unexpected tag <{child.tag}>")

    return string_names, plural_names


def main(argv: Optional[List[str]] = None) -> int:
    repo_root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser(description="Export Localizable.xcstrings to Android strings.xml")
    parser.add_argument(
        "--input",
        type=Path,
        default=repo_root / "Resources" / "Localizable.xcstrings",
        help="Path to Resources/Localizable.xcstrings",
    )
    parser.add_argument(
        "--output-res-dir",
        type=Path,
        default=repo_root / "android" / "app" / "src" / "main" / "res",
        help="Path to Android res/ directory",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate and print export summary without writing files",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="Verify existing files on disk match freshly exported output (exit 1 on drift)",
    )
    args = parser.parse_args(argv)

    if not args.input.is_file():
        print(f"ERROR: Input file not found: {args.input}", file=sys.stderr)
        return 1

    with args.input.open("r", encoding="utf-8") as fh:
        payload = json.load(fh)

    strings_dict = payload.get("strings", {})
    key_mapping = build_key_mapping(strings_dict)

    plural_keys = {
        raw_key
        for raw_key, entry in strings_dict.items()
        if any("plural" in (loc.get("variations") or {}) for loc in entry.get("localizations", {}).values())
    }

    rendered: Dict[str, Tuple[Path, str, dict]] = {}
    parsed_keys: Dict[str, Tuple[set, set]] = {}

    for locale, res_subdir in LOCALE_TO_RES_DIR.items():
        xml_content, stats = render_strings_xml(strings_dict, key_mapping, locale, plural_keys)
        parsed_keys[locale] = validate_xml_content(xml_content, locale)
        out_path = args.output_res_dir / res_subdir / "strings.xml"
        rendered[locale] = (out_path, xml_content, stats)

    en_strings, en_plurals = parsed_keys["en"]
    zh_strings, zh_plurals = parsed_keys["zh-Hans"]
    if en_strings != zh_strings or en_plurals != zh_plurals:
        print("ERROR: Locale key parity mismatch between en and zh-Hans", file=sys.stderr)
        return 1

    drift_detected = False
    for locale, (out_path, xml_content, stats) in rendered.items():
        res_rel = f"{LOCALE_TO_RES_DIR[locale]}/strings.xml"
        if args.check:
            existing = out_path.read_text(encoding="utf-8") if out_path.is_file() else None
            if existing != xml_content:
                print(f"DRIFT: {res_rel} is out of date with {args.input.name}", file=sys.stderr)
                drift_detected = True
        elif not args.dry_run:
            out_path.parent.mkdir(parents=True, exist_ok=True)
            out_path.write_text(xml_content, encoding="utf-8")

    mode_label = "CHECK" if args.check else ("DRY-RUN" if args.dry_run else "EXPORT")
    print(f"[export_strings:{mode_label}] Source: {args.input} (total xcstrings keys: {len(strings_dict)})")
    for locale, (out_path, _, stats) in rendered.items():
        print(
            f"  - {locale:7s} -> {out_path} | "
            f"strings={stats['string_count']}, plurals={stats['plural_count']}, "
            f"placeholders_converted={stats['placeholder_count']}, "
            f"formatted_false={stats['formatted_false_count']}"
        )
    print(
        f"  - XML & parity validation: PASS "
        f"(strings={len(en_strings)}, plurals={len(en_plurals)}, residual_swift_tokens=0)"
    )

    if drift_detected:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
