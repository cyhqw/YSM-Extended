"""Check the published model/license boundary without third-party Python packages."""

import json
from pathlib import Path
import sys


ROOT = Path(__file__).resolve().parents[2]
BUILTIN = ROOT / "common/src/main/resources/assets/yes_steve_model/builtin"
LICENSES = {"CC 0": "CC0-1.0", "CC BY-NC-SA 4.0": "CC-BY-NC-SA-4.0"}


def main():
    errors = []
    index = (ROOT / "MODEL_LICENSES.md").read_text(encoding="utf-8")
    models = sorted(BUILTIN.rglob("ysm.json"))
    if not models:
        errors.append("No builtin models found")
    for path in models:
        model = path.parent
        metadata = json.loads(path.read_text(encoding="utf-8"))["metadata"]
        license_id = LICENSES.get(metadata.get("license", {}).get("type"))
        relative = model.relative_to(BUILTIN).as_posix()
        if not license_id:
            errors.append(f"{relative}: license is not approved for inclusion")
        if not metadata.get("authors"):
            errors.append(f"{relative}: missing author credits")
        if not any((model / name).is_file() for name in ("LICENSE", "LICENSE.txt")):
            errors.append(f"{relative}: missing license text")
        notice = model / "ATTRIBUTION.md"
        if not notice.is_file() or (license_id and license_id not in notice.read_text(encoding="utf-8")):
            errors.append(f"{relative}: missing or inconsistent attribution")
        if f"`{relative}` | {license_id}" not in index:
            errors.append(f"{relative}: missing license-index entry")
    for path in BUILTIN.rglob("*"):
        if path.suffix.lower() in {".ogg", ".wav", ".mp3", ".ysm"}:
            errors.append(f"Unreviewed audio/opaque model asset: {path.relative_to(ROOT)}")
        if path.suffix == ".json" and '"sound_effects"' in path.read_text(encoding="utf-8"):
            errors.append(f"Unreviewed sound event: {path.relative_to(ROOT)}")
    for relative in (
        "common/src/main/java/net/sourceforge/pinyin4j",
        "common/src/main/resources/pinyindb",
    ):
        if (ROOT / relative).exists():
            errors.append(f"Removed GPL component restored: {relative}")
    for name in ("LICENSE.txt", "THIRD_PARTY_NOTICES.md", "LICENSES/Apache-2.0.txt",
                 "LICENSES/CC0-1.0.txt", "LICENSES/CC-BY-NC-SA-4.0.txt"):
        if not (ROOT / name).is_file():
            errors.append(f"Missing license/notice: {name}")
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"Repository license/resource checks passed: {len(models)} models.")
    print("This checks declared licenses, not ownership or binary release clearance.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
