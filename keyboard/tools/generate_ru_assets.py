"""Генерация русских assets клавиатуры.

Запуск (нужен Python 3.10+, pymorphy3, pymorphy3-dicts-ru):
    python keyboard/tools/generate_ru_assets.py         --corpus path/to/rus_news_2020_10K-sentences.txt

Данные:
  * dictionary.txt — исходный частотный список (FrequencyWords, CC BY-SA 4.0);
  * dictionary_forms.txt — формы OpenCorpora (CC BY-SA 3.0);
  * char_*grams.txt — символьные n-граммы;
  * bigrams.txt — биграммы Leipzig (CC BY 4.0).

Никаких суффиксных правил: формы берутся только из lexeme OpenCorpora.
"""
from __future__ import annotations

import argparse
import collections
import math
import re
from pathlib import Path

import pymorphy3

CYRILLIC = re.compile(r"^[а-яё]+$")


def read_words(path: Path) -> dict[str, int]:
    result: dict[str, int] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if len(parts) == 2 and parts[1].isdigit():
            word = parts[0].lower()
            result[word] = max(result.get(word, 0), int(parts[1]))
    return result


def generate_forms(base: dict[str, int]) -> dict[str, int]:
    morph = pymorphy3.MorphAnalyzer(lang="ru")
    forms: dict[str, int] = {}
    for word, freq in base.items():
        for parse in morph.parse(word):
            if not parse.is_known:
                continue
            for form in parse.lexeme:
                text = form.word.lower()
                if text == word or text in base or not (2 <= len(text) <= 24):
                    continue
                if not CYRILLIC.match(text):
                    continue
                # Форма из словаря, не суффиксная догадка. Частота — от леммы,
                # но не ниже 2: иначе порог автозамены её отбросит.
                forms[text] = max(forms.get(text, 0), max(2, min(freq, 1000)))
    return forms


def write_ngrams(words: dict[str, int], out_dir: Path) -> None:
    for n in (3, 4, 5):
        counts: collections.Counter[str] = collections.Counter()
        for word, freq in words.items():
            if len(word) < n or not CYRILLIC.match(word):
                continue
            weight = 1 + int(math.log2(max(1, freq)))
            for i in range(len(word) - n + 1):
                counts[word[i:i + n]] += weight
        path = out_dir / f"char_{n}grams.txt"
        with path.open("w", encoding="utf-8", newline="\n") as f:
            f.write(f"# Character {n}-grams, weight = 1+log2(freq), top 30000\n")
            for gram, count in counts.most_common(30_000):
                f.write(f"{gram} {count}\n")


def write_bigrams(sentences: Path, out_dir: Path) -> None:
    word_re = re.compile(r"[а-яё]+", re.IGNORECASE)
    counts: collections.Counter[tuple[str, str]] = collections.Counter()
    for line in sentences.read_text(encoding="utf-8").splitlines():
        if "\t" not in line:
            continue
        words = [w.lower() for w in word_re.findall(line.split("\t", 1)[1])]
        for a, b in zip(words, words[1:]):
            if len(a) >= 2 and len(b) >= 2:
                counts[(a, b)] += 1
    path = out_dir / "bigrams.txt"
    with path.open("w", encoding="utf-8", newline="\n") as f:
        f.write("# Word bigrams from Leipzig Corpora Collection rus_news_2020_10K\n")
        for (a, b), count in counts.most_common(50_000):
            f.write(f"{a} {b} {count}\n")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--dictionary", type=Path,
                        default=Path("keyboard/app/src/main/assets/swipe/dictionary.txt"))
    parser.add_argument("--corpus", type=Path, required=True,
                        help="*-sentences.txt из Leipzig rus_news_2020_10K")
    parser.add_argument("--out", type=Path,
                        default=Path("keyboard/app/src/main/assets/swipe"))
    args = parser.parse_args()

    base = read_words(args.dictionary)
    forms = generate_forms(base)
    with (args.out / "dictionary_forms.txt").open("w", encoding="utf-8", newline="\n") as f:
        f.write("# Word forms generated from OpenCorpora via pymorphy3-dicts-ru.\n")
        f.write("# Data license: CC BY-SA 3.0; see THIRD_PARTY_NOTICES.md.\n")
        f.write("# Only lexeme forms from the dictionary, no suffix guessing.\n")
        for word in sorted(forms):
            f.write(f"{word} {forms[word]}\n")
    combined = dict(base)
    combined.update(forms)
    write_ngrams(combined, args.out)
    write_bigrams(args.corpus, args.out)
    print(f"words: {len(base)}, forms: {len(forms)}, total: {len(combined)}")


if __name__ == "__main__":
    main()
