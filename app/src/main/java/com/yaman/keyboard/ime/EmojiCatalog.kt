package com.yaman.keyboard.ime

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

const val EMOJI_LONG_PRESS_TIMEOUT_MS = 330L
val EMOJI_REPEAT_COUNTS = listOf(10, 20, 50, 100)

enum class EmojiRepeatOrientation(val storedValue: String, val separator: String) {
    HORIZONTAL("horizontal", ""),
    VERTICAL("vertical", "\n");

    companion object {
        const val PREFERENCE_KEY = "emoji_repeat_orientation"

        fun fromStoredValue(value: String?): EmojiRepeatOrientation =
            values().firstOrNull { it.storedValue == value } ?: HORIZONTAL
    }
}

data class EmojiItem(val label: String, val before: String, val after: String = "")
data class EmojiCategory(val id: String, val icon: String, val nameAr: String, val nameEn: String)
enum class EmojiGridStyle { STANDARD, FLOWERS, FLOWER_PAIRS, PACKAGES, PAIRS, DECORATIONS }
data class EmojiSection(val heading: String, val style: EmojiGridStyle, val items: List<EmojiItem>)

fun emojiGridColumnCount(style: EmojiGridStyle): Int = when (style) {
    EmojiGridStyle.STANDARD -> 8
    EmojiGridStyle.FLOWERS -> 2
    EmojiGridStyle.FLOWER_PAIRS -> 1
    EmojiGridStyle.PACKAGES -> 1
    EmojiGridStyle.PAIRS -> 4
    EmojiGridStyle.DECORATIONS -> 1
}

fun emojiGridCellMaxLines(style: EmojiGridStyle): Int =
    when (style) {
        EmojiGridStyle.STANDARD, EmojiGridStyle.FLOWER_PAIRS -> 1
        EmojiGridStyle.DECORATIONS -> 8
        else -> 2
    }

fun repeatedEmojiInsertion(
    before: String,
    after: String,
    count: Int,
    orientation: EmojiRepeatOrientation = EmojiRepeatOrientation.HORIZONTAL,
): String {
    if (count <= 0) return ""
    val insertion = if (after.isEmpty()) before else before + after
    return List(count) { insertion }.joinToString(orientation.separator)
}

fun emojiGridStyleFor(category: String, isPairs: Boolean, isPackages: Boolean): EmojiGridStyle = when {
    category == "flowers" && isPairs -> EmojiGridStyle.FLOWER_PAIRS
    category == "flowers" && isPackages -> EmojiGridStyle.PACKAGES
    category == "flowers" -> EmojiGridStyle.FLOWERS
    isPairs -> EmojiGridStyle.PAIRS
    isPackages -> EmojiGridStyle.PACKAGES
    else -> EmojiGridStyle.STANDARD
}

/** Counts visible grapheme clusters without splitting flags, modifiers, or ZWJ emoji. */
fun emojiGraphemeCount(value: String): Int = emojiGraphemeClusters(value).count { it.isNotBlank() }

fun isSingleRecentEmoji(value: String): Boolean = value.isNotEmpty() && emojiGraphemeCount(value) == 1

fun isSingleRecentEmoji(item: EmojiItem): Boolean = item.after.isEmpty() && isSingleRecentEmoji(item.before)

fun isCompositeEmojiItem(item: EmojiItem): Boolean = item.before.isNotEmpty() && !isSingleRecentEmoji(item)

fun emojiItemOrderKey(item: EmojiItem): String = "${item.before}\u0000${item.after}"

/** Moves only previously selected composite items to the front of their own section. */
fun reorderCompositeEmojiItems(items: List<EmojiItem>, recentKeys: List<String>): List<EmojiItem> {
    val compositeByKey = items.filter(::isCompositeEmojiItem).associateBy(::emojiItemOrderKey)
    val prioritized = recentKeys.distinct().mapNotNull(compositeByKey::get)
    val prioritizedKeys = prioritized.mapTo(mutableSetOf(), ::emojiItemOrderKey)
    return prioritized + items.filterNot { emojiItemOrderKey(it) in prioritizedKeys }
}

/**
 * الأقسام الظاهرة أولاً بترتيب المستخدم: المستخدمة مؤخراً، الوجوه، الأيدي،
 * إبداع (رسومات من عدة أشياء)، القلوب، ثم الحيوانات، فالقلوب قبل القطط.
 * بقية الأقسام تبقى بترتيبها النسبي بعدها، وما يرتبه المستخدم يبقى محفوظاً بعد ذلك.
 */
val EMOJI_CATEGORY_FIRST_IDS = listOf("recent", "smileys", "people", "ibdaa", "hearts", "animals")

fun orderedEmojiCategoriesFirst(categories: List<EmojiCategory>): List<EmojiCategory> {
    val byId = categories.associateBy { it.id }
    return EMOJI_CATEGORY_FIRST_IDS.mapNotNull { byId[it] } +
        categories.filter { it.id !in EMOJI_CATEGORY_FIRST_IDS }
}

/**
 * كل الورود والزهور والنباتات التي كانت في أسفل قسم الحيوانات، مكانها قسم
 * القلوب لا الحيوانات. الدودة 🪱 وما بجانبها 🦠 ليستا منها وتبقيان في الحيوانات.
 */
val ANIMAL_FLOWER_EMOJIS = listOf(
    "💐", "🌸", "💮", "🪷", "🏵️", "🌹", "🥀", "🌺", "🌻", "🌼", "🌷", "🪻",
    "🌱", "🪴", "🌲", "🌳", "🌴", "🌵", "🌾", "🌿", "☘️", "🍀", "🍁", "🍂", "🍃", "🪹", "🪺", "🍄",
)

/**
 * ينقل الورود والزهور والنباتات من قسم الحيوانات إلى قسم القلوب تحت عنوان
 * «ورود ونباتات»، فلا تبقى منها واحدة في الحيوانات ولو عادت في ملف الكتالوج.
 */
fun moveAnimalFlowersToHearts(groups: Map<String, List<EmojiSection>>): Map<String, List<EmojiSection>> {
    val animals = groups["animals"].orEmpty()
    val flowers = animals.flatMap { it.items }
        .filter { it.before in ANIMAL_FLOWER_EMOJIS }
        .distinctBy { it.before }
    if (flowers.isEmpty()) return groups
    val result = groups.toMutableMap()
    result["animals"] = animals.map { section ->
        section.copy(items = section.items.filterNot { it.before in ANIMAL_FLOWER_EMOJIS })
    }.filter { it.items.isNotEmpty() }
    val hearts = groups["hearts"].orEmpty()
    val alreadyInHearts = hearts.flatMap { it.items }.mapTo(mutableSetOf()) { it.before }
    val newFlowers = flowers.filterNot { it.before in alreadyInHearts }
    if (newFlowers.isNotEmpty()) {
        result["hearts"] = hearts + EmojiSection("ورود ونباتات", EmojiGridStyle.STANDARD, newFlowers)
    }
    return result
}

/**
 * المربعات وحدها في قسم خاص بها «مربعات»، لا في قسم القلوب ولا في الرموز:
 * مربعات الخط الخارجي التي كانت في رسوم القلوب، والمربعات الملونة من الرموز.
 */
val SQUARE_EMOJIS = listOf(
    "🟥", "🟧", "🟨", "🟩", "🟦", "🟪", "🟫", "⬛", "⬜", "◼️", "◻️", "◾", "◽", "▪️", "▫️", "🔳", "🔲",
    "□", "▢", "◻", "❏", "❐", "❑", "❒",
)

/**
 * الأسهم الملونة التي كانت في قسم الرموز، مكانها قسم الأسهم في الرسوم
 * حيث الأسهم النصية، فلا تبقى في قسم القلب الأحمر ولا في الرموز.
 */
val SYMBOL_ARROW_EMOJIS = listOf(
    "⬆️", "↗️", "➡️", "↘️", "⬇️", "↙️", "⬅️", "↖️", "↕️", "↔️",
    "↩️", "↪️", "⤴️", "⤵️", "🔃", "🔄", "🔙", "🔚", "🔛", "🔜", "🔝", "◁", "▷",
)

/**
 * قسم القلب الأحمر للقلوب بجميع أنواعها والورود فقط: تُحذف منه رسوم الخط
 * الخارجي (مربعات وأشكال ونجوم)، وتخرج المربعات إلى قسمها الخاص، والأسهم
 * إلى قسم الأسهم في الرسوم، ولو عادت في ملف الكتالوج.
 */
fun organizeHeartsSquaresArrows(groups: Map<String, List<EmojiSection>>): Map<String, List<EmojiSection>> {
    val result = groups.toMutableMap()
    val squares = mutableListOf<EmojiItem>()
    val arrows = mutableListOf<EmojiItem>()
    val outlineShapes = mutableListOf<EmojiItem>()
    fun collect(items: List<EmojiItem>) {
        items.forEach { item ->
            when (item.before) {
                in SQUARE_EMOJIS -> if (squares.none { it.before == item.before }) squares += item
                in SYMBOL_ARROW_EMOJIS -> if (arrows.none { it.before == item.before }) arrows += item
            }
        }
    }
    // القلوب: قلوب ملونة أولاً، ثم النصية والخارجية وتركيباتها، والورود بعدها.
    val heartOrder = listOf(
        "قلوب ملونة (إيموجي)", "قلوب نصية أحادية اللون",
        "قلب بخط خارجي فقط (بلا تعبئة)", "تركيبات قلوب بخط خارجي", "ورود ونباتات",
    )
    val hearts = groups["hearts"].orEmpty()
    hearts.forEach { collect(it.items) }
    // بقية رسوم الخط الخارجي (نجوم ودوائر وأشكال) إلى الأشكال الهندسية في
    // الرسوم حتى لا تضيع، ما عدا ♡ فهو في قسم القلوب أصلاً.
    hearts.filter { it.heading == "رسوم بخط خارجي فقط" }
        .flatMap { it.items }
        .filterNot { it.before in SQUARE_EMOJIS || it.before in SYMBOL_ARROW_EMOJIS || it.before == "♡" }
        .forEach { item -> if (outlineShapes.none { it.before == item.before }) outlineShapes += item }
    result["hearts"] = hearts
        .filterNot { it.heading == "رسوم بخط خارجي فقط" }
        .map { section ->
            section.copy(items = section.items.filterNot {
                it.before in SQUARE_EMOJIS || it.before in SYMBOL_ARROW_EMOJIS
            })
        }
        .filter { it.items.isNotEmpty() }
        .sortedBy { section ->
            heartOrder.indexOf(section.heading).let { if (it < 0) heartOrder.size else it }
        }
    // الرموز: تخرج منها المربعات والأسهم، وتبقى العلامات والإشارات.
    val symbols = groups["symbols"].orEmpty()
    symbols.forEach { collect(it.items) }
    if (symbols.isNotEmpty()) {
        result["symbols"] = symbols.map { section ->
            section.copy(items = section.items.filterNot {
                it.before in SQUARE_EMOJIS || it.before in SYMBOL_ARROW_EMOJIS
            })
        }.filter { it.items.isNotEmpty() }
    }
    // المربعات في قسم خاص بها، بترتيب قائمتها لا بترتيب ورودها.
    val orderedSquares = SQUARE_EMOJIS.mapNotNull { square -> squares.firstOrNull { it.before == square } }
    if (orderedSquares.isNotEmpty()) {
        result["squares"] = listOf(EmojiSection("مربعات", EmojiGridStyle.STANDARD, orderedSquares))
    }
    // الأسهم في قسم الأسهم في الرسوم، بعد الأسهم النصية الموجودة، وبقية
    // رسوم الخط الخارجي في الأشكال الهندسية هناك.
    if (arrows.isNotEmpty() || outlineShapes.isNotEmpty()) {
        var draw = groups["draw"].orEmpty()
        val existing = draw.flatMap { it.items }.mapTo(mutableSetOf()) { it.before }
        val newArrows = arrows.filterNot { it.before in existing }
        if (newArrows.isNotEmpty()) {
            draw = if (draw.any { it.heading == "أسهم" }) {
                draw.map { section ->
                    if (section.heading == "أسهم") section.copy(items = section.items + newArrows) else section
                }
            } else {
                listOf(EmojiSection("أسهم", EmojiGridStyle.STANDARD, newArrows)) + draw
            }
        }
        val newShapes = outlineShapes.filterNot { it.before in existing }
        if (newShapes.isNotEmpty()) {
            draw = if (draw.any { it.heading == "أشكال هندسية" }) {
                draw.map { section ->
                    if (section.heading == "أشكال هندسية") section.copy(items = section.items + newShapes) else section
                }
            } else {
                draw + EmojiSection("أشكال هندسية", EmojiGridStyle.STANDARD, newShapes)
            }
        }
        result["draw"] = draw
    }
    return result
}

/**
 * كل رمز ديني غير الإسلام محذوف نهائياً أينما كان، في الكتالوج واقتراحات
 * الإيموجي والزخارف، بحدّ في الكود حتى لا يعود ولو عاد في ملف الكتالوج:
 * الصلبان وأشباهها، وبابا نويل وشجرة الكريسمس والملاك ووجه الهالة وكنيسة
 * الزفاف ويدا الصلاة على الطريقة غير الإسلامية والهالوين ووجوه الشياطين،
 * ونجمة داود والشمعدان والكنيس اليهودي، وأوم ومعبد الهندوس ومصباح ديوالي
 * والتريشول، وعجلة الدارما البوذية والسواتسيكا، والين يانغ، وضريح الشنتو،
 * وخاندا السيخ وأدي شاكتي، وعنخ، وزنبقة فلور دي ليز، ومكان العبادة العام،
 * ورمز الذرة/الإلحاد ورمز السلام في مجموعة الأديان، ووضعية اليوغا والتأمل،
 * وتمثال مواي. رموز الإسلام وحدها تبقى وتُضاف في قسمها أدناه.
 */
val BANNED_NON_ISLAMIC_RELIGIOUS_EMOJIS = listOf(
    // المسيحية والصلبان والكريسمس والهالوين والشياطين
    "✝", "☦", "✙", "✚", "✛", "✜", "✞", "✟", "✠", "☨", "☩", "♰", "♱",
    "⁜", "†", "‡", "⚜", "⛪", "🛐", "⛨", "⛑", "🎄", "🎅", "🤶",
    "👼", "😇", "💒", "🙏", "🎃", "👻", "😈", "👿", "👹", "👺",
    // اليهودية
    "✡", "🔯", "🕎", "🕍",
    // الهندوسية والبوذية والجاينية والطاوية والشنتو والسيخ والمصرية القديمة
    "🕉", "🛕", "🪔", "🔱", "☸", "卐", "卍", "☯", "⛩", "🪯", "☬", "☥",
    // مجموعة الأديان في يونيكود ووضعية اليوغا وتمثال مواي
    "⚛", "☮", "🧘", "🗿",
)

/** اسم قديم محفوظ حتى لا ينكسر أي موضع يستعمله. */
val BANNED_CROSS_EMOJIS = BANNED_NON_ISLAMIC_RELIGIOUS_EMOJIS

fun isBannedNonIslamicReligiousEmoji(value: String): Boolean =
    BANNED_NON_ISLAMIC_RELIGIOUS_EMOJIS.any { it in value }

fun isBannedCrossEmoji(value: String): Boolean = isBannedNonIslamicReligiousEmoji(value)

/** يحذف كل رمز ديني غير الإسلام من كل قسم، ولو عاد في الملف. */
fun removeNonIslamicReligiousEmojis(
    groups: Map<String, List<EmojiSection>>,
): Map<String, List<EmojiSection>> = groups.mapValues { (_, sections) ->
    sections.map { section ->
        section.copy(items = section.items.filterNot {
            isBannedNonIslamicReligiousEmoji(it.before) ||
                isBannedNonIslamicReligiousEmoji(it.after)
        })
    }.filter { it.items.isNotEmpty() }
}

fun removeCrossesAndChristmasTree(
    groups: Map<String, List<EmojiSection>>,
): Map<String, List<EmojiSection>> = removeNonIslamicReligiousEmojis(groups)

/**
 * رموز الإسلام المعترف بها رسمياً، مجمعة في قسم الرموز تحت «إسلامية»:
 * الهلال والنجمة والهلال النصي وأطوار القمر والنجوم، والمسجد والكعبة،
 * والمسبحة والدعاء والسجود والحجاب والمصحف، وكف فاطمة وعين الحسد.
 * لا رمز مخترعاً غير معترف به.
 */
val ISLAMIC_EMOJIS = listOf(
    "☪️", "🌙", "☾", "☽", "🌛", "🌜",
    "🌑", "🌒", "🌓", "🌔", "🌕", "🌖", "🌗", "🌘", "🌚", "🌝",
    "⭐", "🌟", "✨", "🕌", "🕋", "📿", "🤲", "🧎", "🧕", "📖", "🪬", "🧿",
)

/**
 * ورود وزهور أخرى معترف بها، مكانها قسم القلوب مع بقية الورود:
 * زهور مرسومة بالرموز وشجرة بلا أوراق وفطر بني.
 */
val EXTRA_FLOWER_EMOJIS = listOf(
    "❀", "✿", "❁", "✾", "✽", "❃", "❊", "❋", "⚘", "🪾", "🍄‍🟫",
)

/**
 * أحدث إيموجي معترف به رسمياً (يونيكود 16) في أقسامه المختصة،
 * حتى يكون الكتالوج أكبر قدر معترف به: وجه مرهق، وجذر خضار،
 * وقيثارة ومجرفة وبقعة وبصمة، وعلم سارك.
 */
val RECOGNIZED_EMOJI_ADDITIONS = mapOf(
    "smileys" to listOf("🫩"),
    "food" to listOf("🫜"),
    "objects" to listOf("🪉", "🪏", "🫟", "🫆"),
    "flags" to listOf("🇨🇶"),
)

/**
 * يضيف رموز الإسلام مجمعة في الرموز، والورود الأخرى في القلوب،
 * وأحدث إيموجي معترف به في أقسامه، دون تكرار الموجود في القسم نفسه.
 * يعمل مرة واحدة عند تحميل الكتالوج، فلا ثقل على الكتابة.
 */
fun addIslamicFlowersAndRecognizedEmojis(
    groups: Map<String, List<EmojiSection>>,
): Map<String, List<EmojiSection>> {
    val result = groups.toMutableMap()
    fun addSection(category: String, heading: String, emojis: List<String>, first: Boolean) {
        val sections = result[category].orEmpty()
        if (first) {
            // القسم المجمع يضم رموزه كلها بترتيبها، وتخرج من بقية أقسام
            // القسم نفسه حتى لا تتكرر فيه.
            val rest = sections.map { section ->
                section.copy(items = section.items.filterNot { it.before in emojis })
            }.filter { it.items.isNotEmpty() }
            val section = EmojiSection(
                heading, EmojiGridStyle.STANDARD, emojis.map { EmojiItem(it, it) },
            )
            result[category] = listOf(section) + rest
            return
        }
        val existing = sections.flatMap { it.items }.mapTo(mutableSetOf()) { it.before }
        val missing = emojis.filterNot { it in existing }
        if (missing.isEmpty()) return
        val section = EmojiSection(
            heading, EmojiGridStyle.STANDARD, missing.map { EmojiItem(it, it) },
        )
        result[category] = sections + section
    }
    addSection("symbols", "إسلامية", ISLAMIC_EMOJIS, first = true)
    addSection("hearts", "ورود وزهور أخرى", EXTRA_FLOWER_EMOJIS, first = false)
    RECOGNIZED_EMOJI_ADDITIONS.forEach { (category, emojis) ->
        addSection(category, "", emojis, first = false)
    }
    return result
}

/**
 * القلوب الملونة مكانها قسم القلوب وحده، لا مكررة في قسم الوجوه،
 * فالوجوه للوجوه والقلوب للقلوب.
 */
val COLORED_HEART_EMOJIS = listOf(
    "💌", "💘", "💝", "💖", "💗", "💓", "💞", "💕", "💟", "❣️", "💔",
    "❤️‍🔥", "❤️‍🩹", "❤️", "🩷", "🧡", "💛", "💚", "💙", "🩵", "💜",
    "🤎", "🖤", "🩶", "🤍",
)

/**
 * القلوب المرسومة المتناثرة في الرسوم والمتنوعة والأنشطة والزهور والأقواس،
 * مكانها قسم القلوب مع بقية القلوب، فكل القلوب في مكان واحد.
 */
val DRAWN_HEART_EMOJIS = listOf("❤", "♥", "♥️", "❣", "❥", "❦", "❧", "☙", "♡")

/** رفاق الحديقة حيوانات، مكانهم قسم الحيوانات وحده لا قسم الزهور. */
val GARDEN_ANIMAL_EMOJIS = listOf("🕊️", "🐌", "🦋", "🐛", "🐝", "🐞")

/**
 * كل أشياء بأقسامها: القلوب الملونة والمرسومة في قسم القلوب وحده،
 * والوجوه في قسمها بلا قلوب مكررة، والحيوانات في قسمها بلا رفاق حديقة
 * في الزهور، والأيدي في قسم الأشخاص لا مكررة في الرسوم. بقية الأقسام
 * تبقى مختصة بما تختص به.
 */
fun unifyEmojiSections(groups: Map<String, List<EmojiSection>>): Map<String, List<EmojiSection>> {
    val result = groups.toMutableMap()
    fun strip(category: String, banned: List<String>) {
        val sections = result[category].orEmpty()
        if (sections.isEmpty()) return
        result[category] = sections.map { section ->
            section.copy(items = section.items.filterNot { it.before in banned })
        }.filter { it.items.isNotEmpty() }
    }
    // الوجوه للوجوه: تخرج القلوب الملونة المكررة منها.
    strip("smileys", COLORED_HEART_EMOJIS)
    // الحيوانات في مكان واحد: يخرج رفاق الحديقة من الزهور.
    strip("flowers", GARDEN_ANIMAL_EMOJIS)
    // الأيدي في قسم الأشخاص: تخرج المكررة من الرسوم.
    strip("draw", listOf("✋", "✊"))
    // القلوب المرسومة من كل مكان إلى قسم القلوب، دون تكرار الموجود.
    val drawn = mutableListOf<EmojiItem>()
    listOf("activities", "draw", "flowers", "misc", "brackets").forEach { category ->
        result[category].orEmpty().flatMap { it.items }
            .filter { it.before in DRAWN_HEART_EMOJIS }
            .forEach { item ->
                val normalized = item.before.removeSuffix("️")
                if (drawn.none { it.before.removeSuffix("️") == normalized }) drawn += item
            }
        strip(category, DRAWN_HEART_EMOJIS)
    }
    if (drawn.isNotEmpty()) {
        val hearts = result["hearts"].orEmpty()
        val existing = hearts.flatMap { it.items }
            .mapTo(mutableSetOf()) { it.before.removeSuffix("️") }
        val newDrawn = drawn.filterNot { it.before.removeSuffix("️") in existing }
        if (newDrawn.isNotEmpty()) {
            result["hearts"] = hearts + EmojiSection("قلوب مرسومة", EmojiGridStyle.STANDARD, newDrawn)
        }
    }
    return result
}

private fun emojiGraphemeClusters(value: String): List<String> {
    val clusters = mutableListOf<String>()
    val current = StringBuilder()
    var joinNext = false
    var regionalIndicators = 0
    var index = 0
    while (index < value.length) {
        val cp = value.codePointAt(index)
        val regional = cp in 0x1F1E6..0x1F1FF
        val type = Character.getType(cp)
        val extender = cp == 0xFE0E || cp == 0xFE0F ||
            type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt() ||
            cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F
        val attach = current.isNotEmpty() &&
            (cp == 0x200D || joinNext || extender || (regional && regionalIndicators % 2 == 1))
        if (!attach) {
            if (current.isNotEmpty()) clusters += current.toString()
            current.setLength(0)
            regionalIndicators = 0
        }
        current.appendCodePoint(cp)
        if (regional) regionalIndicators++ else if (!extender && cp != 0x200D) regionalIndicators = 0
        joinNext = cp == 0x200D
        index += Character.charCount(cp)
    }
    if (current.isNotEmpty()) clusters += current.toString()
    return clusters
}

/** Adds visual separation without splitting variation selectors, modifiers, flags, or ZWJ emoji. */
fun spacedEmojiSequence(value: String): String = emojiGraphemeClusters(value).joinToString(" ")

internal fun parseDecorationSections(text: String): List<EmojiSection> {
    val sections = mutableListOf<EmojiSection>()
    val items = mutableListOf<EmojiItem>()
    val itemLines = mutableListOf<String>()
    var heading = ""

    fun finishItem() {
        if (itemLines.isEmpty()) return
        val payload = itemLines.joinToString("\n")
        itemLines.clear()
        if (payload.isNotBlank()) items += EmojiItem(label = payload, before = payload)
    }

    fun finishSection() {
        finishItem()
        if (heading.isNotBlank() && items.isNotEmpty()) {
            sections += EmojiSection(heading, EmojiGridStyle.DECORATIONS, items.toList())
            items.clear()
        } else if (heading.isBlank()) {
            items.clear()
        }
    }

    text.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("###") && trimmed.endsWith("###")) {
            finishSection()
            heading = trimmed.removePrefix("###").removeSuffix("###").trim()
        } else if (line.isBlank()) {
            finishItem()
        } else {
            itemLines += line
        }
    }
    finishSection()
    return sections
}

class EmojiCatalog private constructor(private val groups: Map<String, List<EmojiSection>>) {
    fun sections(category: String): List<EmojiSection> = groups[category].orEmpty()
    fun items(category: String): List<EmojiItem> = sections(category).flatMap { it.items }

    companion object {
        // الترتيب الافتراضي الظاهر أولاً: الأخيرة، الوجوه، الأيدي، إبداع،
        // القلوب قبل الحيوانات، ثم بقية الأقسام.
        val categories = listOf(
            EmojiCategory("recent", "🕘", "الأخيرة", "Recent"),
            EmojiCategory("smileys", "😀", "وجوه", "Smileys"),
            EmojiCategory("people", "🧑", "أشخاص", "People"),
            EmojiCategory("ibdaa", "✿", "إبداع", "Ibdaa"),
            EmojiCategory("hearts", "❤️", "القلوب", "Hearts"),
            EmojiCategory("animals", "🐱", "حيوانات", "Animals"),
            EmojiCategory("rumooz", "✧", "زخارف", "Decorations"),
            EmojiCategory("flowers", "🌹", "الزهور", "Flowers"),
            EmojiCategory("brackets", "【】", "الأقواس", "Brackets"),
            EmojiCategory("arabic", "ع", "عربي", "Arabic"),
            EmojiCategory("food", "🍔", "طعام", "Food"),
            EmojiCategory("travel", "✈️", "سفر", "Travel"),
            EmojiCategory("activities", "⚽", "أنشطة", "Activities"),
            EmojiCategory("objects", "💡", "أشياء", "Objects"),
            EmojiCategory("symbols", "🔣", "رموز", "Symbols"),
            EmojiCategory("squares", "🟥", "مربعات", "Squares"),
            EmojiCategory("flags", "🏁", "أعلام", "Flags"),
            EmojiCategory("draw", "✏️", "رسوم", "Drawings"),
            EmojiCategory("punct", "§", "ترقيم", "Punctuation"),
            EmojiCategory("math", "∑", "رياضيات", "Math"),
            EmojiCategory("misc", "☆", "متنوعة", "Misc"),
            EmojiCategory("greek", "α", "يونانية", "Greek"),
        )

        fun load(context: Context): EmojiCatalog {
            val groups = runCatching {
                val text = context.assets.open("emoji_catalog.json").bufferedReader().use { it.readText() }
                val root = JSONObject(text)
                buildMap {
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        put(key, parseSections(root.opt(key), key))
                    }
                }
            }.getOrDefault(emptyMap())
            val allGroups = groups.toMutableMap()
            listOf(
                "ibdaa" to "ibdaa_decorations.txt",
                "rumooz" to "rumooz_decorations.txt",
            ).forEach { (category, assetName) ->
                runCatching {
                    context.assets.open(assetName).bufferedReader().use { it.readText() }
                }.getOrNull()?.let { text ->
                    val decorations = parseDecorationSections(text)
                    if (decorations.isNotEmpty()) allGroups[category] = decorations
                }
            }
            return EmojiCatalog(removeNonIslamicReligiousEmojis(addIslamicFlowersAndRecognizedEmojis(unifyEmojiSections(organizeHeartsSquaresArrows(moveAnimalFlowersToHearts(allGroups))))))
        }

        private fun parseSections(value: Any?, category: String): List<EmojiSection> = when (value) {
            is JSONArray -> {
                if (value.length() > 0 && value.opt(0) is JSONObject) {
                    buildList {
                        for (i in 0 until value.length()) {
                            val obj = value.optJSONObject(i) ?: continue
                            add(parseSection(obj, category))
                        }
                    }
                } else {
                    val style = emojiGridStyleFor(category, false, false)
                    listOf(EmojiSection("", style, parseItems(value, style, false)))
                }
            }
            is JSONObject -> listOf(parseSection(value, category))
            else -> emptyList()
        }

        private fun parseSection(section: JSONObject, category: String): EmojiSection {
            val style = emojiGridStyleFor(category, section.optBoolean("pr"), section.optBoolean("pk"))
            val entries = section.optJSONArray("i") ?: JSONArray()
            return EmojiSection(
                heading = section.optString("h", ""),
                style = style,
                items = parseItems(entries, style, section.optBoolean("sh")),
            )
        }

        private fun parseItems(array: JSONArray, style: EmojiGridStyle, labelMode: Boolean): List<EmojiItem> = buildList {
            for (i in 0 until array.length()) {
                when (val value = array.opt(i)) {
                    is String -> add(EmojiItem(value, value))
                    is JSONArray -> {
                        if (value.length() >= 2 && value.opt(0) is String && value.opt(1) is String) {
                            val first = value.getString(0)
                            val second = value.getString(1)
                            when {
                                style == EmojiGridStyle.PAIRS -> add(EmojiItem("$first $second", first, second))
                                labelMode -> add(EmojiItem(first, second))
                                else -> {
                                    add(EmojiItem(first, first))
                                    add(EmojiItem(second, second))
                                }
                            }
                        } else {
                            for (j in 0 until value.length()) {
                                val nested = value.optString(j, "")
                                if (nested.isNotEmpty()) add(EmojiItem(nested, nested))
                            }
                        }
                    }
                }
            }
        }
    }
}
