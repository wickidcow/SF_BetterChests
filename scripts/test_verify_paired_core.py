import hashlib
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile

from verify_paired_core import verify

SOURCE = "1" * 40
MAP = b"STEEL_INGOT: 123456\n"
MAP_SHA = hashlib.sha256(MAP).hexdigest()
PROPERTIES = f"git.source.commit={SOURCE}\ngit.commit.id={SOURCE}\n"


class PairedCoreTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.jar = Path(self.temp.name) / "core.jar"

    def make(self, properties=PROPERTIES, model=MAP, duplicate=False):
        with zipfile.ZipFile(self.jar, "w") as archive:
            archive.writestr("git.properties", properties)
            archive.writestr("item-models.yml", model)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    archive.writestr("item-models.yml", model)

    def test_exact_source_and_map(self):
        self.make()
        verify(self.jar, SOURCE, MAP_SHA)

    def test_refuses_wrong_or_ambiguous_source(self):
        for properties in ("", PROPERTIES.replace(SOURCE, "2" * 40),
                           PROPERTIES + f"git.source.commit={SOURCE}\n",
                           f"git.source.commit={SOURCE}\n"):
            with self.subTest(properties=properties):
                self.make(properties=properties)
                with self.assertRaises(ValueError):
                    verify(self.jar, SOURCE, MAP_SHA)

    def test_refuses_wrong_map_and_duplicate_members(self):
        for options in ({"model": b"STEEL_INGOT: 654321\n"}, {"duplicate": True}):
            with self.subTest(options=options):
                self.make(**options)
                with self.assertRaises(ValueError):
                    verify(self.jar, SOURCE, MAP_SHA)

    def test_refuses_invalid_pins_and_corrupt_zip(self):
        self.make()
        for source, digest in (("bad", MAP_SHA), (SOURCE, "bad")):
            with self.assertRaises(ValueError):
                verify(self.jar, source, digest)
        self.jar.write_bytes(b"not a zip")
        with self.assertRaises(zipfile.BadZipFile):
            verify(self.jar, SOURCE, MAP_SHA)


if __name__ == "__main__":
    unittest.main()
