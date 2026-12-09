#!/usr/bin/env python3
"""Достаёт раздел CHANGELOG.md для версии тега и печатает его в stdout."""
from __future__ import annotations

import pathlib
import re
import sys

HEADING = re.compile(r"^## \[([^\]]+)\].*$", re.MULTILINE)


def main() -> None:
    version = (sys.argv[1] if len(sys.argv) > 1 else "").lstrip("v")
    changelog = pathlib.Path(sys.argv[2] if len(sys.argv) > 2 else "CHANGELOG.md")
    text = changelog.read_text(encoding="utf-8")
    matches = list(HEADING.finditer(text))

    for index, match in enumerate(matches):
        if match.group(1).lstrip("v") == version or (not version and index == 0):
            end = matches[index + 1].start() if index + 1 < len(matches) else len(text)
            notes = text[match.end():end].strip()
            if notes:
                print(notes)
                return

    print(f"Релиз Duo {version}. Подробности см. в CHANGELOG.md.")


if __name__ == "__main__":
    main()
