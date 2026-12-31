#!/usr/bin/env python3
"""Generate the compact offline prediction dictionary asset for Atria Board.

Source word frequency list: hermitdave/FrequencyWords (content CC BY-SA 4.0,
code MIT). Source bigram counts: Peter Norvig's count_2w.txt, derived from the
Google Web Trillion Word Corpus (code MIT; see README.md for attribution).
The curated SEEDED_BIGRAMS seed data is merged on top of the corpus bigrams.

Binary layout (little-endian):
  magic:      4 bytes  "ATRB"
  version:    u32      = 1
  word_count: u32
  bigram_cnt: u32
  words[word_count]:
    freq: u32
    len:  u8
    bytes: [u8; len]   (lowercase a-z)
  bigrams[bigram_cnt]:
    w1: u16   (index into words)
    w2: u16   (index into words)
    cnt: u32
"""

import os
import re
import struct

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCE = os.path.join(ROOT, "tools", "en_50k.txt")
BIGRAM_SOURCE = os.path.join(ROOT, "tools", "count_2w.txt")
OUTPUT = os.path.join(ROOT, "app", "src", "main", "assets", "prediction_dict.bin")
VERSION = 1
MAGIC = b"ATRB"
TARGET_BIGRAMS = 20000
MAX_BIGRAM_COUNT = 0xFFFFFFFF

# Curated common English bigrams (seed data; on-device learning extends this).
# Higher weight = more likely continuation.
SEEDED_BIGRAMS = [
    ("of", "the", 100), ("in", "the", 98), ("to", "the", 95), ("for", "the", 90),
    ("on", "the", 88), ("and", "the", 85), ("is", "the", 80), ("it", "is", 99),
    ("that", "is", 97), ("this", "is", 94), ("there", "is", 88), ("he", "is", 86),
    ("she", "is", 86), ("it", "was", 84), ("that", "was", 80), ("i", "am", 92),
    ("i", "have", 90), ("i", "do", 85), ("i", "want", 84), ("i", "need", 80),
    ("i", "think", 82), ("i", "know", 82), ("i", "like", 78), ("i", "will", 80),
    ("i", "can", 84), ("i", "dont", 70), ("we", "are", 90), ("we", "have", 85),
    ("we", "can", 82), ("we", "will", 80), ("you", "are", 96), ("you", "have", 90),
    ("you", "can", 88), ("you", "will", 84), ("you", "know", 80), ("they", "are", 92),
    ("they", "have", 84), ("they", "will", 80), ("the", "best", 74), ("the", "most", 76),
    ("the", "same", 74), ("the", "other", 74), ("the", "first", 74), ("the", "last", 72),
    ("the", "only", 72), ("the", "new", 72), ("the", "good", 70), ("the", "right", 70),
    ("the", "time", 78), ("the", "way", 76), ("the", "world", 72), ("the", "people", 72),
    ("a", "lot", 84), ("a", "little", 80), ("a", "good", 76), ("a", "new", 74),
    ("a", "very", 74), ("a", "few", 72), ("a", "man", 70), ("a", "woman", 70),
    ("to", "be", 96), ("to", "have", 90), ("to", "do", 88), ("to", "go", 86),
    ("to", "get", 84), ("to", "make", 82), ("to", "see", 82), ("to", "take", 80),
    ("to", "come", 80), ("to", "know", 78), ("to", "say", 78), ("to", "me", 80),
    ("at", "the", 86), ("by", "the", 82), ("with", "the", 88), ("from", "the", 86),
    ("is", "not", 92), ("it", "not", 70), ("are", "not", 90), ("was", "not", 86),
    ("do", "not", 90), ("does", "not", 86), ("can", "not", 86), ("will", "not", 84),
    ("have", "been", 86), ("has", "been", 86), ("had", "been", 80), ("will", "be", 86),
    ("would", "be", 82), ("could", "be", 80), ("should", "be", 80), ("can", "be", 84),
    ("because", "of", 82), ("out", "of", 88), ("kind", "of", 82), ("sort", "of", 78),
    ("all", "of", 84), ("some", "of", 82), ("most", "of", 82), ("one", "of", 84),
    ("part", "of", 80), ("lot", "of", 84), ("instead", "of", 76), ("think", "of", 76),
    ("in", "a", 86), ("on", "a", 78), ("for", "a", 78), ("with", "a", 80),
    ("as", "a", 86), ("such", "a", 76), ("about", "the", 80), ("into", "the", 78),
    ("over", "the", 76), ("under", "the", 74), ("through", "the", 72), ("across", "the", 72),
    ("this", "that", 74), ("and", "then", 80), ("but", "the", 74), ("but", "i", 80),
    ("but", "it", 80), ("and", "i", 88), ("and", "it", 86), ("and", "you", 84),
    ("and", "we", 82), ("and", "he", 80), ("and", "she", 80), ("and", "they", 80),
    ("so", "the", 74), ("if", "you", 86), ("if", "the", 80), ("if", "it", 80),
    ("when", "the", 80), ("when", "i", 78), ("when", "you", 80), ("what", "is", 84),
    ("what", "the", 76), ("how", "to", 84), ("how", "do", 80), ("how", "much", 76),
    ("where", "is", 78), ("who", "is", 78), ("there", "are", 86), ("here", "is", 82),
    ("my", "name", 80), ("your", "name", 78), ("good", "morning", 72), ("thank", "you", 90),
    ("thanks", "for", 76), ("please", "help", 74), ("excuse", "me", 76), ("see", "you", 80),
    ("talk", "to", 74), ("look", "at", 80), ("listen", "to", 76), ("wait", "for", 76),
    ("ask", "for", 74), ("pay", "for", 74), ("work", "for", 74), ("care", "about", 74),
    ("more", "than", 82), ("less", "than", 76), ("better", "than", 76), ("other", "than", 76),
    ("go", "to", 86), ("going", "to", 86), ("want", "to", 88), ("need", "to", 86),
    ("have", "to", 86), ("able", "to", 80), ("used", "to", 78), ("try", "to", 80),
    ("be", "able", 76), ("be", "the", 74), ("be", "a", 76), ("be", "in", 76),
    ("not", "the", 74), ("not", "a", 76), ("no", "one", 76), ("no", "way", 74),
    ("each", "other", 80), ("one", "another", 74), ("day", "by", 70), ("day", "and", 70),
    ("time", "to", 78), ("year", "old", 72), ("last", "year", 74), ("next", "year", 74),
    ("right", "now", 78), ("just", "now", 76), ("right", "here", 74), ("over", "there", 74),
    ("make", "sure", 78), ("as", "well", 78), ("as", "if", 74), ("even", "if", 78),
    ("even", "though", 74), ("so", "that", 80), ("such", "that", 74), ("in", "order", 76),
]


def main():
    with open(SOURCE, encoding="utf-8") as f:
        rows = []
        for line in f:
            parts = line.split()
            if len(parts) != 2:
                continue
            word, freq = parts[0].lower(), int(parts[1])
            if re.fullmatch(r"[a-z]{1,20}", word):
                rows.append((word, min(freq, 0xFFFFFFFF)))

    # Ensure frequency-descending order (the source already is, but be explicit).
    rows.sort(key=lambda r: -r[1])
    index = {w: i for i, (w, _) in enumerate(rows)}
    assert len(rows) <= 0xFFFF, "word count exceeds u16 index space"

    # Seed curated high-value bigrams first, then fill with the most frequent
    # corpus bigrams whose words are both in our dictionary.
    seed = []
    seen = set()
    for w1, w2, weight in SEEDED_BIGRAMS:
        if w1 in index and w2 in index and (w1, w2) not in seen:
            seen.add((w1, w2))
            seed.append((index[w1], index[w2], weight * 100000))

    corpus = []
    with open(BIGRAM_SOURCE, encoding="utf-8", errors="replace") as f:
        for line in f:
            parts = line.split()
            if len(parts) != 3:
                continue
            w1, w2, cnt = parts[0].lower(), parts[1].lower(), parts[2]
            if w1 not in index or w2 not in index:
                continue
            if not (re.fullmatch(r"[a-z]{1,20}", w1) and re.fullmatch(r"[a-z]{1,20}", w2)):
                continue
            if (w1, w2) in seen:
                continue
            try:
                c = min(int(cnt), MAX_BIGRAM_COUNT)
            except ValueError:
                continue
            corpus.append((c, index[w1], index[w2], w1, w2))

    corpus.sort(key=lambda r: -r[0])
    bigrams = list(seed)
    for c, i1, i2, w1, w2 in corpus:
        if len(bigrams) >= TARGET_BIGRAMS:
            break
        seen.add((w1, w2))
        bigrams.append((i1, i2, max(1, c // 1000)))

    bigrams.sort(key=lambda b: (-b[2], b[0], b[1]))

    os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)
    with open(OUTPUT, "wb") as out:
        out.write(MAGIC)
        out.write(struct.pack("<III", VERSION, len(rows), len(bigrams)))
        for word, freq in rows:
            wb = word.encode("ascii")
            out.write(struct.pack("<IB", freq, len(wb)))
            out.write(wb)
        for i1, i2, cnt in bigrams:
            out.write(struct.pack("<HHI", i1, i2, cnt))

    size = os.path.getsize(OUTPUT)
    print(f"wrote {OUTPUT}: {len(rows)} words, {len(bigrams)} bigrams, {size} bytes")


if __name__ == "__main__":
    main()
