"""Fixture-only settings and closed-console qualification for portable storage."""
import json
from pathlib import Path
import re
import sys

FLAT_SETTINGS = {
    "biome": "minecraft:plains",
    "layers": [
        {"block": "minecraft:bedrock", "height": 1},
        {"block": "minecraft:dirt", "height": 2},
        {"block": "minecraft:grass_block", "height": 1},
    ],
    "features": False,
    "lakes": False,
    "structure_overrides": [],
}

BAD_CONSOLE = re.compile(
    r"No key layers in MapLike|Error occurred while enabling (?:BetterChests|BetterChestsPortableNumericProbe)"
    r"|NoClassDefFoundError|NoSuchMethodError|Thread failed main thread check|Accessing poi chunk"
    r"|Watchdog Thread|server has not responded|\bFATAL\b", re.IGNORECASE
)


def verify(log: Path, result: Path, phase: str) -> None:
    if phase not in ("first", "second"):
        raise ValueError("Unknown fixture phase")
    console = log.read_text(encoding="utf-8", errors="replace")
    if BAD_CONSOLE.search(console):
        raise ValueError("Native console contains forbidden failure diagnostic")
    if "Done (" not in console or "Stopping server" not in console:
        raise ValueError("Missing completed native boot/shutdown")
    if re.fullmatch(rf"PASS {phase} checks=[1-9][0-9]*\n?", result.read_text(encoding="utf-8")) is None:
        raise ValueError("Missing unique phase-specific PASS receipt")


if __name__ == "__main__":
    if sys.argv[1:] == ["settings"]:
        print("generator-settings=" + json.dumps(FLAT_SETTINGS, separators=(",", ":")))
    elif len(sys.argv) == 5 and sys.argv[1] == "verify":
        verify(Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4])
    else:
        raise SystemExit("Usage: settings | verify LOG RECEIPT PHASE")
