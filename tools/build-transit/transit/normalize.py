"""Text normalisation shared with Kotlin (data/.../Normalizer.kt).

Both implementations run against shared/normalize-vectors.json. Change them together.
"""

import re
import unicodedata

_UMLAUT_PLAIN = str.maketrans({"ä": "a", "ö": "o", "ü": "u", "ß": "ss"})
_UMLAUT_LONG = str.maketrans({"ä": "ae", "ö": "oe", "ü": "ue", "ß": "ss"})
_BRACKETS = re.compile(r"\[[^\]]*\]")
_NON_ALNUM = re.compile(r"[^a-z0-9]+")
_LEADING = {"s", "u", "berlin"}
_TRAILING = {"berlin"}
_ANYWHERE = {"bhf"}


def normalize(text: str, long_umlauts: bool = False) -> str:
    """Lowercase ASCII words separated by single spaces, without mode prefixes, Bhf or Berlin."""
    s = unicodedata.normalize("NFC", text).lower()
    s = _BRACKETS.sub(" ", s)
    s = s.translate(_UMLAUT_LONG if long_umlauts else _UMLAUT_PLAIN)
    s = "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c))
    words = _NON_ALNUM.sub(" ", s).split()
    while len(words) > 1 and words[0] in _LEADING:
        words.pop(0)
    while len(words) > 1 and words[-1] in _TRAILING:
        words.pop()
    if len(words) > 1:
        words = [w for w in words if w not in _ANYWHERE] or words
    return " ".join(words)


def normalize_direction(text: str) -> str:
    """normalize() plus: drops "via ..." and writes every "strasse" ending as "str"."""
    words = normalize(text).split()
    if "via" in words[1:]:
        words = words[: words.index("via", 1)]
    return " ".join(w[:-4] if w.endswith("strasse") else w for w in words)


def search_keys(name: str) -> list[str]:
    """Every key a station is stored under. The first is the primary key."""
    primary = normalize(name)
    keys = [primary]
    for base in (primary, normalize(name, long_umlauts=True)):
        words = base.split()
        keys.append(base)
        keys.append(" ".join(w + "asse" if w.endswith("str") else w for w in words))
        if "hauptbahnhof" in words:
            keys.append(" ".join("hbf" if w == "hauptbahnhof" else w for w in words))
    return list(dict.fromkeys(keys))
