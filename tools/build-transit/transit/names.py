"""Display names: what a rider needs to read and nothing else."""

import re

_BRACKETS = re.compile(r"\s*\[[^\]]*\]")
_BERLIN = re.compile(r"\s*\((?:bei )?Berlin\)")
_MODE = re.compile(r"^(S\+U|S|U)\s+")


def is_rail(raw: str) -> bool:
    return bool(_MODE.match(raw))


def base_name(raw: str) -> str:
    """Name without mode prefix, city, platform notes or Bhf. Keeps any "/Cross street"."""
    s = _BRACKETS.sub("", raw)
    s = _BERLIN.sub("", s)
    s = re.sub(r"^Berlin, ", "", s.strip())
    s = _MODE.sub("", s)
    s = re.sub(r"^Berlin (?=Hauptbahnhof)", "", s)
    s = re.sub(r" Bhf(?=$|/)", "", s)
    return re.sub(r"\s+", " ", s).strip()


def direction_name(raw: str) -> str:
    if raw.startswith("Ringbahn"):
        return "Ringbahn"
    name = base_name(raw).removesuffix(", Bahnhof")
    # "S+U Zoologischer Garten/Jebensstr." and "S+U Zoologischer Garten Bhf" are one terminus to a rider.
    return name.split("/")[0] if is_rail(raw) else name
