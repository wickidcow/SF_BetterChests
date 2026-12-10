"""Verify the disposable BetterChests paired-core input, never a release."""
import argparse
import hashlib
import re
from pathlib import Path
import zipfile


def verify(jar: Path, source: str, model_sha: str) -> None:
    if re.fullmatch(r"[0-9a-f]{40}", source) is None or re.fullmatch(r"[0-9a-f]{64}", model_sha) is None:
        raise ValueError("Invalid expected source or model-map digest")
    with zipfile.ZipFile(jar) as archive:
        members = archive.namelist()
        if len(members) != len(set(members)) or archive.testzip() is not None:
            raise ValueError("Duplicate or corrupt paired core member")
        properties = archive.read("git.properties").decode("utf-8").splitlines()
        for key in ("git.source.commit", "git.commit.id"):
            values = [line.split("=", 1)[1] for line in properties if line.startswith(key + "=")]
            if values != [source]:
                raise ValueError("Missing, ambiguous or mismatched " + key)
        model = archive.read("item-models.yml")
        if hashlib.sha256(model).hexdigest() != model_sha:
            raise ValueError("Paired core model-map digest mismatch")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("source")
    parser.add_argument("model_sha")
    args = parser.parse_args()
    verify(args.jar, args.source, args.model_sha)
    print("Paired core source and model-map verified")


if __name__ == "__main__":
    main()
