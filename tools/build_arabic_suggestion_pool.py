#!/usr/bin/env python3
"""Build the single prebuilt Arabic suggestion pool asset.

The pool is the exact runtime merge SuggestionEngine used to do at every
start, done once here instead: main dictionary (rank order), then corpus
words, then dialect phrase seed words, then novel shard words, deduped
identity-normalized (hamza/alef-maksura/diacritics), earliest wins.
Classification of sources lives only in this comment; the asset is one list.

Blocked/excluded words are NOT handled here: the runtime still applies
SharedSuggestionPolicy/ArabicWordExclusionPolicy when reading the pool,
exactly as it did for each source asset, so blocked words never surface.

Run after any source asset changes:
    python3 tools/build_arabic_suggestion_pool.py
"""
import gzip
import re
import unicodedata
from pathlib import Path

ASSETS = Path(__file__).resolve().parent.parent / "app/src/main/assets"
POOL = ASSETS / "suggestion_words_ar_pool.txt"
WORD = re.compile(r"[^\W\d_][\w\u064b-\u065f\u0670]*", re.UNICODE)
HEADER = re.compile(r"^\s*\d+\.\s*اللهجة\s*(.+?)\s*\(.*$")


def identity(word: str) -> str:
    out = []
    for ch in word.lower():
        if ch == "ـ" or unicodedata.category(ch) in ("Mn", "Mc", "Me"):
            continue
        out.append("ا" if ch in "أإآٱ" else "ي" if ch == "ى" else ch)
    return "".join(out)


def is_arabic_word(word: str) -> bool:
    return bool(word) and len(word) <= 40 and all(
        "؀" <= ch <= "ۿ" for ch in word
    ) and any(ch.isalpha() for ch in word)


# Double-conjunction artifacts (user-ordered deletion, 2026-12-16): forms
# where و was prefixed to an already و-prefixed clitic form, e.g. ووتناول
# (و + وتناول). Three consecutive و never exist at a word's start (user
# rule): any ووو… form is an artifact. Legitimate maximum is two:
# و + original-و words (ووزير، ووطن، وواصل، ووجود) are kept.
# ونادي is deleted by name at the user's order (اصلها نادي).
DOUBLE_CLITIC_ARTIFACTS = {"ونادي", "ووتناول", "وومشيت", "ووخطي", "ووبسسس", "ووتوصيله"}


def is_double_clitic_artifact(word: str) -> bool:
    return word.startswith("ووو") or word in DOUBLE_CLITIC_ARTIFACTS


def read_lines(path: Path):
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def dialect_seed_words():
    dialect = ""
    seeds = []
    for raw in (ASSETS / "arabic_dialect_phrases.txt").read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        header = HEADER.match(line)
        if header:
            dialect = header.group(1).strip()
            continue
        if not dialect or not line or line.startswith(("#", "=")):
            continue
        words = [w.lower() for w in WORD.findall(line)]
        if not 3 <= len(words) <= 9 or not all(is_arabic_word(w) for w in words):
            continue
        seeds.extend(words)
    return seeds


def novel_words():
    words = []
    for directory in ("one", "two"):
        for shard in sorted((ASSETS / "novel_words_ar" / directory).glob("*.txt.gz")):
            with gzip.open(shard, "rt", encoding="utf-8") as handle:
                words.extend(line.strip() for line in handle if line.strip())
    return words


# ال-function (2026-12-16): ال is an operator over nouns (arabic_al_nouns.txt
# classification, shared by ال/وال/بال, reusable for لل/فال), not stored per
# word. A stored ال form whose bare noun exists is deleted from the pool
# (the function generates it); ال لازمة/أصلية and proper names stay, and
# ambiguous forms (no bare noun) stay stored for user review. A final ه
# after ال is ة (السلامه -> السلامة): a pronoun cannot follow ال, except
# root-ه words (الوجه، الفقه، المياه، الله).
AL_KEEP = {
    "الذي", "التي", "الذين", "اللاتي", "اللواتي", "اللذان", "الآن", "الله",
    "اللهم", "الحمدلله", "السعودية", "الرياض", "اليمن", "الشام", "العراق",
    "الحجاز", "الخليج", "المغرب", "الجزائر", "السودان", "الصومال", "الأردن",
    "الكويت", "البحرين", "الإمارات", "القاهرة", "القدس", "المدينة", "الدمام",
    "القصيم", "الأحساء", "المكلا", "الحديدة", "الطائف", "الخبر", "الشرقية",
    "الغربية", "الشمالية", "الجنوبية", "العربية", "الإسلامية", "البرتغال",
    "القطيف", "المحويت", "الضالع", "المنيا", "الإكوادور", "الدنمارك",
    "المريخ", "الأطلسي", "الأهرام", "الباحة",
}
AL_ROOT_HA = {
    "الله", "الحمدلله", "والله", "والدته", "والداه", "الوجه", "والوجه",
    "الفقه", "والفقه", "المياه", "والمياه", "الفواكه", "والفواكه",
    "التنويه", "التشبيه", "التوجيه", "والتوجيه", "التوجه", "والتوجه",
    "الكاراتيه", "الشاليه", "اليه", "التنزه", "الترفه", "المألوه", "النه",
    "الفه", "البوه", "الخوه", "اللثه",
}

# ال final plan (2026-12-16, user-approved): ب keep-ال-lazima, ج delete-all,
# د delete 1-11,13 and collapse repeated letters in the rest. Collapse
# never removes conjunction و (ووطني، وورد keep وو) or ؤو (مسؤولية);
# personal/context repeated-letter forms are runtime data, untouched here.
AL_KEEP |= {'الكوفة', 'السليمانية', 'الفرات', 'الدنماركية', 'الوسطى', 'الفلوجة', 'الفاتيكان', 'الجولان', 'البوسنة', 'البتة', 'النرويج', 'النجف', 'الصغرى', 'الناصرة', 'المالديف', 'السلفادور', 'الكاميرون', 'اللاذقية'}
AL_DELETE_ALL = {'الت', 'البيرة', 'الديناصورات', 'النانوبوت', 'التليجرام', 'الفاتت', 'الكبريت', 'الاسمنت', 'العبوا', 'التقطت', 'الأوراد', 'السيناتور', 'الو', 'التحقت', 'الفدرالي', 'التقت', 'الح', 'الفولاذ', 'الوايفاي', 'الحظت', 'ال', 'البسوا', 'الز', 'الص', 'الووو', 'السوبرماركت', 'الكوكايين', 'الشيوعية', 'الفدرالية', 'الهكر', 'الررجعوا', 'الد', 'الرضت', 'الاشتراكية', 'الحچي', 'الديموقراطية', 'الل', 'الساندويچ', 'الرأسمالية', 'الإيدز', 'الإسفلت', 'الاا', 'النخطبت', 'التقيت', 'الن', 'التبغ', 'الع', 'اللابتوب'}
AL_DELETE_ALL.add("الب")  # explicitly user-deleted malformed pool entry
AL_COLLAPSE = {'الااا': 'الا', 'التلفووون': 'التلفون', 'الدنيااا': 'الدنيا', 'الدنياااا': 'الدنيا', 'السكاااان': 'السكان', 'المستعااان': 'المستعان', 'الورااا': 'الورا', 'اليووووم': 'اليوم', 'الاااسمح': 'الاسمح', 'الاااغيب': 'الاغيب', 'الاااموني': 'الاموني', 'الااتفتجعي': 'الاتفتجعي', 'الااحول': 'الاحول', 'الااراحت': 'الاراحت', 'الاازم': 'الازم', 'الاامووووني': 'الاموني', 'البااااب': 'الباب', 'الباااب': 'الباب', 'الباااس': 'الباس', 'الباااص': 'الباص', 'التتتاخر': 'التاخر', 'التزااام': 'التزام', 'التصددددقي': 'التصدقي', 'التكاااسي': 'التكاسي', 'الجرررس': 'الجرس', 'الحاااارة': 'الحارة', 'الحارررة': 'الحارة', 'الحررركة': 'الحركة', 'الحمااام': 'الحمام', 'الحمددددددهلل': 'الحمدهلل', 'الحمدلللة': 'الحمدلة', 'الحووول': 'الحول', 'الحيواااان': 'الحيوان', 'الخبااالة': 'الخبالة', 'الخزااا': 'الخزا', 'الخيااابة': 'الخيابة', 'الدعاااء': 'الدعاء', 'الدغررري': 'الدغري', 'الذكريااات': 'الذكريات', 'الررراحت': 'الراحت', 'الرررهيب': 'الرهيب', 'الروووح': 'الروح', 'السارررت': 'السارت', 'السريررر': 'السرير', 'السفررر': 'السفر', 'السفرررر': 'السفر', 'السمرررة': 'السمرة', 'السهررر': 'السهر', 'السياررررة': 'السيارة', 'الشاااشة': 'الشاشة', 'الشارررع': 'الشارع', 'الشرررف': 'الشرف', 'الصوررر': 'الصور', 'الصووودق': 'الصودق', 'الصووووت': 'الصوت', 'الظروووف': 'الظروف', 'العاااافية': 'العافية', 'العفووو': 'العفو', 'العووودة': 'العودة', 'العيووون': 'العيون', 'الغيرررة': 'الغيرة', 'الفجررر': 'الفجر', 'الفرررحة': 'الفرحة', 'الفسسسخ': 'الفسخ', 'القاااات': 'القات', 'القاااال': 'القال', 'القانوووون': 'القانون', 'القترررة': 'القترة', 'القمااارى': 'القمارى', 'الكهربااا': 'الكهربا', 'الكوافيررر': 'الكوافير', 'المالااابس': 'المالابس', 'المجااابرة': 'المجابرة', 'المطرررر': 'المطر', 'المعاااشر': 'المعاشر', 'المغااادرة': 'المغادرة', 'المفراااغة': 'المفراغة', 'الموووت': 'الموت', 'النااززززل': 'النازل', 'النسوااان': 'النسوان', 'الهدددية': 'الهدية', 'الووورق': 'الورق', 'الووورية': 'الورية', 'الوووشك': 'الوشك', 'الوووقت': 'الوقت', 'اليسااالها': 'اليسالها', 'اليفتشوووكم': 'اليفتشوكم', 'اليووومهن': 'اليومهن'}

def repeated_letter_fixes():
    """User-ordered repeated-letter cleanup (2026-12-19): tools/data TSV of
    delete<TAB>word and replace<TAB>word<TAB>target rows."""
    deletes, replaces = set(), {}
    path = Path(__file__).resolve().parent / "data" / "arabic_repeated_letter_fixes.tsv"
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            parts = line.split("\t")
            if parts[0] == "delete" and len(parts) == 2:
                deletes.add(parts[1])
            elif parts[0] == "replace" and len(parts) == 3:
                replaces[parts[1]] = parts[2]
    return deletes, replaces


REPEAT_DELETE, REPEAT_REPLACE = repeated_letter_fixes()


def al_generated_form(word: str, bare_identities: set) -> bool:
    return (
        word.startswith("ال")
        and identity(word) not in {identity(w) for w in AL_KEEP}
        and identity(word[2:]) in bare_identities
    )


def al_ha_to_ta(word: str) -> str:
    if (word.startswith("ال") or word.startswith("وال")) and word.endswith("ه") \
            and word not in AL_ROOT_HA:
        return word[:-1] + "ة"
    return word


# Plural سالم function (2026-12-16): ون/ين are generated from the 2,002
# classified singulars (arabic_plural_salim.txt), not stored per word.
# Stored bare/prefixed (و/ال/وال/بال/وبال/ب) ون/ين forms of classified
# singulars are deleted from the pool; verb ون forms, numbers, duals and
# ين-original words are not classified and stay. No ات function yet.
def plural_salim_generated_identities():
    forms = set()
    path = ASSETS / "arabic_plural_salim.txt"
    if not path.exists():
        return forms
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.strip().split("\t")
        if len(parts) != 3:
            continue
        for form in parts[1:]:
            for prefix in ("", "و", "ال", "وال", "بال", "وبال", "ب"):
                forms.add(identity(prefix + form.strip()))
    return forms


def main():
    sources = [
        read_lines(ASSETS / "suggestion_words_ar.txt"),
        read_lines(ASSETS / "suggestion_words_ar_corpus.txt"),
        dialect_seed_words(),
        novel_words(),
    ]
    al_noun_identities = {
        identity(word) for word in read_lines(ASSETS / "arabic_al_nouns.txt")
    }
    plural_generated = plural_salim_generated_identities()
    seen = set()
    pool = []
    for source in sources:
        for word in source:
            word = word.strip()
            if word in AL_DELETE_ALL or word in REPEAT_DELETE:
                continue
            word = REPEAT_REPLACE.get(word, word)
            word = AL_COLLAPSE.get(word, word)
            word = al_ha_to_ta(word)
            if not is_arabic_word(word) or is_double_clitic_artifact(word):
                continue
            if al_generated_form(word, al_noun_identities):
                continue
            if identity(word) in plural_generated:
                continue
            key = identity(word)
            if key in seen:
                continue
            seen.add(key)
            pool.append(word)
    POOL.write_text("\n".join(pool) + "\n", encoding="utf-8")
    print(f"pool words: {len(pool)} -> {POOL}")


if __name__ == "__main__":
    main()
