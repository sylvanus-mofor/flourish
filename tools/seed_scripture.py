"""Build a bundled read-only Scripture database from an eBible.org VPL archive."""
import argparse
import re
import sqlite3
import zipfile
from pathlib import Path

BOOKS = """
GEN:Genesis|EXO:Exodus|LEV:Leviticus|NUM:Numbers|DEU:Deuteronomy|JOS:Joshua|JDG:Judges|RUT:Ruth
1SA:1 Samuel|2SA:2 Samuel|1KI:1 Kings|2KI:2 Kings|1CH:1 Chronicles|2CH:2 Chronicles
EZR:Ezra|NEH:Nehemiah|EST:Esther|JOB:Job|PSA:Psalms|PRO:Proverbs|ECC:Ecclesiastes|SNG:Song of Songs
ISA:Isaiah|JER:Jeremiah|LAM:Lamentations|EZK:Ezekiel|DAN:Daniel|HOS:Hosea|JOL:Joel|AMO:Amos
OBA:Obadiah|JON:Jonah|MIC:Micah|NAM:Nahum|HAB:Habakkuk|ZEP:Zephaniah|HAG:Haggai|ZEC:Zechariah|MAL:Malachi
MAT:Matthew|MRK:Mark|LUK:Luke|JHN:John|ACT:Acts|ROM:Romans|1CO:1 Corinthians|2CO:2 Corinthians
GAL:Galatians|EPH:Ephesians|PHP:Philippians|COL:Colossians|1TH:1 Thessalonians|2TH:2 Thessalonians
1TI:1 Timothy|2TI:2 Timothy|TIT:Titus|PHM:Philemon|HEB:Hebrews|JAS:James|1PE:1 Peter|2PE:2 Peter
1JN:1 John|2JN:2 John|3JN:3 John|JUD:Jude|REV:Revelation
TOB:Tobit|JDT:Judith|ESG:Greek Esther|WIS:Wisdom|SIR:Sirach|BAR:Baruch|LJE:Letter of Jeremiah
S3Y:Prayer of Azariah|SUS:Susanna|BEL:Bel and the Dragon|1MA:1 Maccabees|2MA:2 Maccabees
3MA:3 Maccabees|4MA:4 Maccabees|1ES:1 Esdras|2ES:2 Esdras|MAN:Prayer of Manasseh|PS2:Psalm 151
"""
ALIASES = dict(pair.split(":") for pair in
    "SOL:SNG EZE:EZK JOE:JOL NAH:NAM PRA:S3Y PRM:MAN PSX:PS2 4ES:2ES MAR:MRK JOH:JHN PHI:PHP JAM:JAS 1JO:1JN 2JO:2JN 3JO:3JN".split())
VERSIONS = {
    "web": ("eng-web_vpl.txt", "web-v1.db"),
    "kjv": ("eng-kjv_vpl.txt", "kjv-v1.db"),
    "bsb": ("engbsb_vpl.txt", "bsb-v1.db"),
}


def build(archive, destination, source_name="eng-web_vpl.txt"):
    names = dict(entry.split(":", 1) for entry in "|".join(BOOKS.strip().splitlines()).split("|"))
    names["DNG"] = "Greek Daniel"
    with zipfile.ZipFile(archive) as source:
        lines = source.read(source_name).decode("utf-8-sig").splitlines()
    books = {}
    verses = []
    for line in filter(str.strip, lines):
        match = re.fullmatch(r"(\w+) (\d+):(\d+)(?:-(\d+))?(?: (.*))?", line)
        if not match:
            raise ValueError(f"Unexpected verse record: {line[:100]}")
        code, chapter, verse, last, text = match.groups()
        code = ALIASES.get(code, code)
        if not text or not text.strip():
            continue
        if "\ufffd" in text:
            raise ValueError(f"Encoding error in {code} {chapter}:{verse}")
        if code not in books:
            books[code] = len(books) + 1
        verses.append((books[code], int(chapter), int(verse), int(last or verse), text))
    if len(verses) < 30_000 or len(books) < 66:
        raise ValueError("Scripture source is incomplete")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with sqlite3.connect(destination) as db:
        db.executescript("""
            DROP TABLE IF EXISTS books;
            DROP TABLE IF EXISTS verses;
            DROP TABLE IF EXISTS verse_search;
            CREATE TABLE books (id INTEGER PRIMARY KEY, code TEXT UNIQUE, name TEXT NOT NULL);
            CREATE TABLE verses (id INTEGER PRIMARY KEY, book INTEGER NOT NULL, chapter INTEGER NOT NULL,
                verse INTEGER NOT NULL, last INTEGER NOT NULL, text TEXT NOT NULL,
                UNIQUE(book, chapter, verse));
            CREATE VIRTUAL TABLE verse_search USING fts4(text, content='verses', tokenize=unicode61);
        """)
        db.executemany("INSERT INTO books VALUES (?, ?, ?)", (
            (index, code, names[code]) for code, index in books.items()
        ))
        db.executemany("INSERT INTO verses(book,chapter,verse,last,text) VALUES (?,?,?,?,?)", verses)
        db.execute("INSERT INTO verse_search(verse_search) VALUES ('rebuild')")
    print(f"Bundled {len(verses):,} verse records across {len(books)} books.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--version", choices=VERSIONS, default="web")
    args = parser.parse_args()
    source_name, asset_name = VERSIONS[args.version]
    destination = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "assets" / asset_name
    build(args.archive, destination, source_name)
