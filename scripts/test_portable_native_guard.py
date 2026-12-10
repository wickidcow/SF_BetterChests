import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from portable_native_guard import verify


class PortableNativeGuardTest(unittest.TestCase):
    def test_settings(self):
        script = Path(__file__).with_name("portable_native_guard.py")
        line = subprocess.check_output([sys.executable, str(script), "settings"], text=True)
        self.assertTrue(line.startswith("generator-settings="))
        self.assertEqual(len(line.splitlines()), 1)
        settings = json.loads(line.split("=", 1)[1])
        self.assertEqual(settings, {"biome": "minecraft:plains", "layers": [
            {"block": "minecraft:bedrock", "height": 1},
            {"block": "minecraft:dirt", "height": 2},
            {"block": "minecraft:grass_block", "height": 1},
        ], "features": False, "lakes": False, "structure_overrides": []})

    def test_closed_console_and_exact_receipt(self):
        with tempfile.TemporaryDirectory() as folder:
            log = Path(folder) / "console.log"
            result = Path(folder) / "probe.txt"
            good = "Done (2.0s)!\nStopping server\n"
            log.write_text(good)
            result.write_text("PASS first checks=47\n")
            verify(log, result, "first")
            for signal in ("No key layers in MapLike[{}]", "Watchdog Thread", "FATAL", "Accessing poi chunk", "NoSuchMethodError"):
                for text in (signal + "\n" + good, good + signal + "\n"):
                    with self.subTest(signal=signal, console=text):
                        log.write_text(text)
                        with self.assertRaises(ValueError):
                            verify(log, result, "first")
            for text in ("", "Done (2.0s)!\n", "Stopping server\n"):
                log.write_text(text)
                with self.assertRaises(ValueError):
                    verify(log, result, "first")
            log.write_text(good)
            for receipt in ("", "PASS second checks=11\n", "PASS first checks=0\n", "PASS first checks=47\nFAIL\n", "PASS first checks=47\nPASS first checks=47\n"):
                result.write_text(receipt)
                with self.assertRaises(ValueError):
                    verify(log, result, "first")
            result.unlink()
            with self.assertRaises(FileNotFoundError):
                verify(log, result, "first")


if __name__ == "__main__":
    unittest.main()
