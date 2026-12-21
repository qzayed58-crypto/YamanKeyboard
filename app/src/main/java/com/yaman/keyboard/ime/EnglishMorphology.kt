package com.yaman.keyboard.ime

/**
 * دوال اللغة الإنجليزية الصرفية: كل صيغة كلمة واحدة ملتصقة، لا صيغ من
 * كلمتين منفصلتين. الكلمات مصنفة فرزاً صحيحاً، وكل كلمة في دوالها
 * المناسبة التي تقبلها وتُستخدم فيها فعلاً فقط: الأفعال المنتظمة وحدها
 * لماضي ed، والأسماء المعدودة وحدها للجمع والملكية، والصفات القصيرة
 * القابلة للتفضيل وحدها لـ er/est، وأدوات التعريف والتنكير كلمات عادية
 * لا دوال لها.
 */
internal object EnglishMorphology {

    // ===== قسم الأفعال =====
    // أفعال تقبل s الغائب وing. غير المنتظمة منها لا تأخذ ed.
    private val verbs = listOf(
        "write", "run", "walk", "study", "play", "watch", "wash", "fix",
        "go", "do", "have", "be", "make", "take", "come", "see", "know",
        "think", "work", "live", "love", "help", "start", "stop", "plan",
        "sit", "get", "put", "cut", "swim", "begin", "travel", "die",
        "lie", "tie", "dance", "drive", "teach", "read", "learn", "speak",
        "listen", "talk", "call", "ask", "answer", "open", "close", "wait",
        "need", "want", "like", "look", "use", "try", "carry", "cry",
        "enjoy", "stay", "visit", "finish", "change", "move", "show",
        "hear", "feel", "keep", "let", "mean", "set", "meet", "pay",
        "say", "sell", "send", "build", "grow", "lose", "win", "catch",
        "buy", "bring", "give", "find", "tell", "become", "leave",
        "feel", "bring", "happen", "provide", "lose", "pay", "meet",
        "continue", "set", "learn", "change", "lead", "understand",
        "watch", "follow", "stop", "create", "speak", "allow", "add",
        "spend", "grow", "open", "win", "offer", "remember", "consider",
        "appear", "wait", "serve", "die", "send", "expect", "build",
        "stay", "fall", "reach", "kill", "remain", "suggest", "raise",
        "pass", "sell", "require", "report", "decide", "pull", "return",
        "explain", "hope", "develop", "carry", "break", "receive",
        "agree", "support", "hit", "produce", "eat", "cover", "catch",
        "draw", "choose", "cause", "point", "listen", "realize", "place",
        "close", "involve", "seek", "throw", "forget", "smile", "finish",
        "prepare", "join", "suffer", "announce", "thank", "introduce",
        "marry", "push", "visit", "save", "perform", "travel", "worry",
        "pick", "wear", "argue", "check", "arrive", "laugh", "notice",
        "imagine", "replace", "fight", "describe", "wonder", "search",
        "accept", "enter", "share", "throw", "reduce", "sing", "deliver",
        "collect", "affect", "recognize", "tend", "exist", "announce",
        "protect", "damage", "control", "cross", "mention", "attack",
        "claim", "remove", "confirm", "depend", "compare", "fail",
        "avoid", "manage", "encourage", "admit", "smile", "hide", "fix",
        "belong", "repair", "improve", "release", "refuse", "collect",
        "handle", "invite", "repeat", "examine", "shake", "survive",
        "escape", "pretend", "connect", "warn", "depend", "prefer",
        "thank", "discover", "deliver", "complain", "divide", "recognize",
        "rely", "apply", "identify", "remove", "prefer", "prepare",
    ).distinct()

    // أفعال منتظمة وحدها لماضي ed.
    private val regularVerbs = setOf(
        "walk", "study", "play", "watch", "wash", "fix", "work", "live",
        "love", "help", "start", "stop", "plan", "travel", "die", "lie",
        "tie", "dance", "learn", "listen", "talk", "call", "ask",
        "answer", "open", "close", "wait", "need", "want", "like",
        "look", "use", "try", "carry", "cry", "enjoy", "stay", "visit",
        "finish", "change", "move", "show", "happen", "provide",
        "continue", "follow", "create", "allow", "add", "offer",
        "remember", "consider", "appear", "serve", "expect", "reach",
        "remain", "suggest", "raise", "pass", "require", "report",
        "decide", "pull", "return", "explain", "hope", "develop",
        "receive", "agree", "support", "produce", "cover", "cause",
        "point", "realize", "place", "involve", "smile", "prepare",
        "join", "suffer", "announce", "thank", "introduce", "marry",
        "push", "save", "perform", "worry", "pick", "argue", "check",
        "arrive", "laugh", "notice", "imagine", "replace", "describe",
        "wonder", "search", "accept", "enter", "share", "reduce",
        "deliver", "collect", "affect", "recognize", "tend", "exist",
        "protect", "damage", "control", "cross", "mention", "attack",
        "claim", "remove", "confirm", "depend", "compare", "fail",
        "avoid", "manage", "encourage", "admit", "hide", "belong",
        "repair", "improve", "release", "refuse", "handle", "invite",
        "repeat", "examine", "survive", "escape", "pretend", "connect",
        "warn", "prefer", "discover", "complain", "divide", "rely",
        "apply", "identify",
    )

    // أفعال تقبل re الإعادة وتُستخدم بها.
    private val reVerbs = setOf(
        "write", "read", "build", "do", "make", "take", "use", "play",
        "open", "start", "check", "consider", "enter", "join", "move",
        "name", "place", "print", "sell", "send", "set", "think",
        "turn", "visit", "cover", "create", "design", "elect", "form",
        "gain", "install", "invent", "pay", "produce", "record",
        "repeat", "replace", "start", "tell", "try", "unite", "view",
    )

    // أفعال تقبل able القابلية وتُستخدم بها.
    private val ableVerbs = setOf(
        "read", "write", "use", "love", "move", "accept", "avoid",
        "believe", "change", "compare", "consider", "control", "count",
        "depend", "desire", "enjoy", "favour", "forget", "notice",
        "predict", "prefer", "prevent", "recognize", "rely", "remark",
        "remove", "replace", "respect", "understand", "value", "wash",
        "wear", "work", "manage", "measure", "reason", "suit", "touch",
    )

    // أفعال اسم فاعلها بـ er ويُستخدم.
    private val agentErVerbs = setOf(
        "teach", "write", "drive", "dance", "run", "swim", "read",
        "learn", "speak", "listen", "talk", "call", "help", "work",
        "play", "sing", "build", "lead", "manage", "own", "paint",
        "print", "report", "sell", "send", "serve", "support", "travel",
        "visit", "wait", "win", "buy", "catch", "clean", "cook", "draw",
        "farm", "fight", "follow", "hunt", "keep", "kill", "make",
        "produce", "protect", "publish", "record", "repair", "save",
        "search", "share", "show", "smile", "start", "stop", "study",
        "take", "think", "train", "use", "watch", "wear", "wonder",
    )

    // ===== قسم الأسماء المعدودة =====
    // للجمع والملكية فقط؛ غير المعدود وغير المنتظم الجمع خارجها.
    private val countableNouns = listOf(
        "book", "city", "box", "watch", "class", "bus", "hero", "day",
        "way", "key", "boy", "toy", "house", "room", "school", "family",
        "story", "country", "company", "party", "baby", "lady", "body",
        "year", "week", "month", "hour", "minute", "word", "name",
        "place", "thing", "friend", "student", "dog", "cat", "bird",
        "car", "train", "road", "river", "mountain", "sea", "tree",
        "flower", "garden", "market", "shop", "store", "office",
        "hospital", "doctor", "nurse", "farmer", "writer", "singer",
        "player", "driver", "leader", "mother", "father", "sister",
        "brother", "son", "daughter", "husband", "wife", "life",
        "knife", "leaf", "wolf", "tomato", "potato", "photo", "piano",
        "radio", "video", "idea", "problem", "question", "answer",
        "example", "group", "point", "government", "system", "program",
        "question", "night", "area", "story", "fact", "month", "lot",
        "right", "study", "book", "eye", "job", "word", "business",
        "issue", "side", "kind", "head", "house", "service", "friend",
        "father", "power", "hour", "game", "line", "end", "member",
        "law", "car", "city", "community", "name", "team", "minute",
        "idea", "kid", "body", "back", "parent", "face", "level",
        "office", "door", "health", "person", "art", "war", "history",
        "party", "result", "change", "morning", "reason", "research",
        "girl", "boy", "moment", "air", "teacher", "force", "education",
        "table", "chair", "window", "door", "wall", "floor", "kitchen",
        "bedroom", "bathroom", "village", "town", "island", "bridge",
        "station", "airport", "hotel", "restaurant", "museum", "park",
        "beach", "forest", "lake", "field", "animal", "horse", "cow",
        "sheep", "chicken", "duck", "egg", "apple", "banana", "orange",
        "grape", "lemon", "peach", "pear", "melon", "berry", "cherry",
    ).distinct().filterNot { it in setOf("sheep", "person", "health", "education", "research", "history", "business", "power", "air", "art", "war") }

    // أسماء تقبل ful وless أو أحدهما وتُستخدم به.
    private val fulNouns = setOf(
        "beauty", "hope", "care", "help", "use", "wonder", "power",
        "thank", "pain", "peace", "joy", "play", "skill", "success",
        "thought", "truth", "waste", "mercy", "pity", "plenty", "duty",
        "harm", "meaning", "purpose", "respect", "shame", "taste",
        "trust", "cheer", "delight", "doubt", "event", "faith", "fear",
        "force", "grace", "grate", "hand", "mouth", "need", "rest",
        "spoon", "stress", "success", "use", "watch", "wonder", "youth",
    )
    private val lessNouns = setOf(
        "hope", "care", "help", "use", "power", "pain", "home", "job",
        "meaning", "purpose", "shame", "taste", "thought", "value",
        "weight", "wire", "worth", "end", "fear", "harm", "heart",
        "land", "life", "limit", "mind", "name", "need", "point",
        "rest", "sense", "sleep", "speech", "spot", "time", "word",
        "effort", "error", "fault", "flaw", "hair", "hat", "law",
        "mother", "father", "child", "friend", "sleeve", "tooth",
    )

    // ===== قسم الصفات =====
    // صفات قصيرة قابلة للتفضيل بـ er/est.
    private val gradableAdjectives = listOf(
        "big", "small", "happy", "quick", "slow", "fast", "easy",
        "hard", "hot", "cold", "warm", "cool", "new", "old", "young",
        "long", "short", "high", "low", "strong", "weak", "rich",
        "poor", "clean", "dirty", "busy", "free", "ready", "early",
        "late", "sad", "angry", "hungry", "thirsty", "healthy",
        "wealthy", "lucky", "pretty", "funny", "heavy", "light",
        "dark", "bright", "soft", "loud", "quiet", "polite", "simple",
        "gentle", "true", "large", "great", "good", "bad", "far",
        "near", "deep", "wide", "narrow", "thick", "thin", "fat",
        "tall", "full", "empty", "safe", "dangerous", "famous",
        "serious", "careful", "useful", "beautiful", "important",
        "different", "similar", "special", "general", "local",
        "national", "natural", "normal", "regular", "popular",
        "necessary", "available", "responsible", "comfortable",
        "obvious", "previous", "various", "curious", "nervous",
        "jealous", "conscious", "delicious", "anxious", "certain",
        "possible", "impossible", "whole", "basic", "public", "final",
        "real", "able", "unable", "likely", "unlikely", "welcome",
        "aware", "afraid", "alive", "alone", "asleep", "awake",
    ).distinct()

    // صفات التفضيل بـ er/est فقط، لا الطويلة التي تأخذ more/most.
    private val erEstAdjectives = setOf(
        "big", "small", "happy", "quick", "slow", "fast", "easy",
        "hard", "hot", "cold", "warm", "cool", "new", "old", "young",
        "long", "short", "high", "low", "strong", "weak", "rich",
        "poor", "clean", "dirty", "busy", "free", "ready", "early",
        "late", "sad", "angry", "hungry", "thirsty", "healthy",
        "wealthy", "lucky", "pretty", "funny", "heavy", "light",
        "dark", "bright", "soft", "loud", "quiet", "polite", "simple",
        "gentle", "large", "great", "near", "deep", "wide", "narrow",
        "thick", "thin", "fat", "tall", "full", "empty", "safe",
    )

    // صفات تقبل ly ظرفاً وتُستخدم به.
    private val lyAdjectives = setOf(
        "quick", "happy", "slow", "easy", "hard", "early", "late",
        "sad", "angry", "healthy", "lucky", "pretty", "funny", "heavy",
        "light", "bright", "soft", "loud", "quiet", "polite", "simple",
        "gentle", "true", "whole", "basic", "public", "final", "real",
        "certain", "possible", "beautiful", "careful", "useful",
        "important", "different", "similar", "special", "general",
        "local", "national", "natural", "normal", "regular", "popular",
        "necessary", "available", "comfortable", "dangerous", "serious",
        "obvious", "previous", "various", "famous", "curious", "nervous",
        "jealous", "conscious", "delicious", "anxious", "strong",
        "weak", "clean", "dirty", "busy", "free", "ready", "large",
        "great", "near", "deep", "wide", "safe", "full", "empty",
    )

    // صفات تقبل ness مصدراً وتُستخدم به.
    private val nessAdjectives = setOf(
        "happy", "sad", "kind", "dark", "weak", "ill", "ready",
        "busy", "easy", "heavy", "lonely", "lovely", "silly", "ugly",
        "aware", "bitter", "blind", "bold", "calm", "careful",
        "clever", "close", "cold", "cool", "correct", "crazy", "cruel",
        "damp", "deaf", "deep", "dense", "dim", "dry", "eager",
        "empty", "fair", "false", "fat", "fierce", "firm", "fit",
        "flat", "fond", "foolish", "fresh", "full", "gentle", "glad",
        "good", "great", "grim", "guilty", "hard", "harsh", "helpless",
        "hopeless", "hot", "humble", "hungry", "idle", "just", "keen",
        "lame", "large", "late", "lazy", "lean", "light", "likely",
        "little", "lively", "loud", "low", "mad", "mean", "mild",
        "narrow", "neat", "nervous", "new", "nice", "noble", "noisy",
        "odd", "old", "open", "plain", "polite", "poor", "proud",
        "pure", "quick", "quiet", "rare", "raw", "real", "rich",
        "ripe", "rough", "rude", "safe", "same", "selfish", "serious",
        "sharp", "shy", "sick", "silent", "silly", "simple", "slow",
        "small", "smart", "smooth", "soft", "sore", "sorry", "sour",
        "spare", "stable", "stale", "steep", "stern", "stiff", "still",
        "strange", "strict", "strong", "stupid", "sure", "sweet",
        "swift", "tame", "tender", "tense", "thick", "thin", "thirsty",
        "tidy", "tight", "tired", "tough", "true", "useful", "vain",
        "vast", "warm", "weak", "weary", "wet", "wide", "wild",
        "willing", "wise", "young",
    )

    // صفات تقبل un النفي وتُستخدم بها.
    private val unAdjectives = setOf(
        "happy", "able", "available", "aware", "certain", "clear",
        "comfortable", "common", "conscious", "fair", "fit", "fortunate",
        "friendly", "healthy", "important", "kind", "known", "likely",
        "lucky", "natural", "necessary", "pleasant", "popular",
        "possible", "ready", "real", "safe", "sure", "true", "usual",
        "welcome", "willing", "wise", "acceptable", "accurate",
        "affected", "afraid", "alike", "answered", "approved",
        "attractive", "balanced", "believable", "broken", "certain",
        "changed", "checked", "clean", "comfortable", "complete",
        "concerned", "conditional", "conscious", "controlled",
        "conventional", "cooked", "cooperative", "countable", "covered",
        "damaged", "decided", "defined", "dependent", "desirable",
        "developed", "disciplined", "discovered", "disturbed", "divided",
        "educated", "effective", "efficient", "employed", "equal",
        "even", "eventful", "expected", "explained", "explored",
        "exposed", "expressed", "familiar", "fashionable", "favourable",
        "finished", "foreseen", "forgettable", "fortunate", "founded",
        "grateful", "guarded", "harmed", "helpful", "identified",
        "imaginable", "important", "impressed", "informed", "inhabited",
        "injured", "inspired", "insured", "interested", "invited",
        "just", "justified", "kind", "known", "lawful", "learned",
        "licensed", "limited", "listed", "locked", "loved", "managed",
        "marked", "married", "matched", "measured", "mentioned",
        "mixed", "moved", "named", "natural", "necessary", "noticed",
        "observed", "occupied", "official", "opened", "opposed",
        "ordered", "organized", "paid", "planned", "pleasant",
        "pleased", "popular", "possible", "prepared", "presentable",
        "protected", "proved", "published", "qualified", "questionable",
        "real", "reasonable", "recognized", "recorded", "related",
        "reliable", "remarkable", "reported", "resolved", "restrained",
        "rewarded", "ripe", "satisfactory", "satisfied", "scientific",
        "sealed", "seen", "selected", "settled", "signed", "skilled",
        "solved", "spoken", "stable", "stated", "steady", "successful",
        "suitable", "supported", "sure", "surprised", "suspected",
        "tamed", "tested", "touched", "trained", "treated", "true",
        "trusted", "typical", "used", "usual", "visible", "visited",
        "wanted", "warned", "washed", "watched", "welcome", "willing",
        "wise", "worn", "written",
    )

    private val doublingBases = setOf(
        "run", "swim", "stop", "plan", "sit", "get", "put", "cut",
        "big", "hot", "sad", "fat", "thin", "wet", "red", "begin",
        "forget", "prefer", "admit", "control", "permit", "occur",
        "regret", "equip", "grab", "drop", "shop", "chat", "rob",
        "hug", "nod", "pat", "rub", "slip", "step", "trip", "wrap",
    )

    private fun endsConsonantY(word: String): Boolean =
        word.length >= 2 && word.endsWith('y') && word[word.length - 2] !in "aeiou"

    private fun doubled(word: String): String =
        if (word in doublingBases && word.last() !in "aeiouwxy") word + word.last() else word

    /** دالة الجمع بـ s وes وies: city تصير cities وbox تصير boxes. */
    fun englishPluralSForm(noun: String): String = addEnglishS(noun)

    /** دالة الغائب بـ s وes وies: study تصير studies وwatch تصير watches. */
    fun englishThirdPersonSForm(verb: String): String = when (verb) {
        "have" -> "has"
        "be" -> "is"
        "do" -> "does"
        "go" -> "goes"
        else -> addEnglishS(verb)
    }

    private fun addEnglishS(word: String): String = when {
        endsConsonantY(word) -> word.dropLast(1) + "ies"
        word.endsWith("s") || word.endsWith("x") || word.endsWith("z") ||
            word.endsWith("ch") || word.endsWith("sh") -> word + "es"
        word in setOf("hero", "tomato", "potato", "echo", "volcano") -> word + "es"
        word.endsWith("fe") -> word.dropLast(2) + "ves"
        word in setOf("life", "wife", "knife", "leaf", "wolf") ->
            if (word.endsWith("fe")) word.dropLast(2) + "ves" else word.dropLast(1) + "ves"
        else -> word + "s"
    }

    /** دالة ing مع حذف e ومضاعفة الحرف: write تصير writing وrun تصير running وbe تصير being. */
    fun englishIngForm(verb: String): String = when {
        verb == "be" -> "being"
        verb.endsWith("ie") -> verb.dropLast(2) + "ying"
        verb.endsWith("c") -> verb + "king"
        verb.endsWith("e") && !verb.endsWith("ee") && !verb.endsWith("ye") &&
            !verb.endsWith("oe") && verb.length > 2 -> verb.dropLast(1) + "ing"
        else -> doubled(verb) + "ing"
    }

    /** دالة الماضي المنتظم بـ ed: walk تصير walked وstudy تصير studied وstop تصير stopped. */
    fun englishRegularPastEdForm(verb: String): String = when {
        endsConsonantY(verb) -> verb.dropLast(1) + "ied"
        verb.endsWith("e") -> verb + "d"
        else -> doubled(verb) + "ed"
    }

    /** دالة التفضيل بـ er للصفات المعينة: big تصير bigger وhappy تصير happier. */
    fun englishComparativeErForm(adjective: String): String = when {
        endsConsonantY(adjective) -> adjective.dropLast(1) + "ier"
        adjective.endsWith("e") -> adjective + "r"
        else -> doubled(adjective) + "er"
    }

    /** دالة الأعلى بـ est للصفات المعينة: big تصير biggest وhappy تصير happiest. */
    fun englishSuperlativeEstForm(adjective: String): String = when {
        endsConsonantY(adjective) -> adjective.dropLast(1) + "iest"
        adjective.endsWith("e") -> adjective + "st"
        else -> doubled(adjective) + "est"
    }

    /** دالة الظرف بـ ly: quick تصير quickly وhappy تصير happily وgentle تصير gently. */
    fun englishAdverbLyForm(adjective: String): String = when (adjective) {
        "true" -> "truly"
        "whole" -> "wholly"
        "full" -> "fully"
        else -> when {
            endsConsonantY(adjective) -> adjective.dropLast(1) + "ily"
            adjective.endsWith("le") && adjective.length > 2 &&
                adjective[adjective.length - 3] !in "aeiou" -> adjective.dropLast(1) + "y"
            adjective.endsWith("ic") -> adjective + "ally"
            else -> adjective + "ly"
        }
    }

    /** دالة الملكية بـ 's ملتصقة: book تصير book's وcity تصير city's. */
    fun englishPossessiveApostropheSForm(noun: String): String = noun + "'s"

    /** دالة النفي بـ un ملتصقة: happy تصير unhappy. */
    fun englishUnPrefixForm(adjective: String): String = "un" + adjective

    /** دالة الإعادة بـ re ملتصقة: write تصير rewrite. */
    fun englishRePrefixForm(verb: String): String = "re" + verb

    /** دالة المصدر بـ ness: happy تصير happiness. */
    fun englishNessNounForm(adjective: String): String =
        if (endsConsonantY(adjective)) adjective.dropLast(1) + "iness" else adjective + "ness"

    /** دالة اسم الفاعل بـ er: teach تصير teacher وrun تصير runner. */
    fun englishAgentErNounForm(verb: String): String = when {
        endsConsonantY(verb) -> verb.dropLast(1) + "ier"
        verb.endsWith("e") && !verb.endsWith("ee") -> verb + "r"
        else -> doubled(verb) + "er"
    }

    /** دالة الصفة بـ ful: beauty تصير beautiful وhope تصير hopeful. */
    fun englishFulAdjectiveForm(noun: String): String =
        if (endsConsonantY(noun)) noun.dropLast(1) + "iful" else noun + "ful"

    /** دالة الصفة بـ less: hope تصير hopeless. */
    fun englishLessAdjectiveForm(noun: String): String = noun + "less"

    /** دالة القابلية بـ able: read تصير readable وrely تصير reliable. */
    fun englishAbleAdjectiveForm(verb: String): String = when {
        endsConsonantY(verb) -> verb.dropLast(1) + "iable"
        verb.endsWith("e") && verb !in setOf("see", "agree", "be") ->
            verb.dropLast(1) + "able"
        else -> verb + "able"
    }

    /** كل صيغ كلمة واحدة بدوالها المناسبة، للفحص والعرض. */
    fun englishFormsOf(word: String): List<Pair<String, String>> {
        val forms = mutableListOf<Pair<String, String>>()
        if (word in verbs) {
            forms += "englishThirdPersonSForm" to englishThirdPersonSForm(word)
            forms += "englishIngForm" to englishIngForm(word)
            if (word in regularVerbs) {
                forms += "englishRegularPastEdForm" to englishRegularPastEdForm(word)
            }
            if (word in reVerbs) forms += "englishRePrefixForm" to englishRePrefixForm(word)
            if (word in ableVerbs) {
                forms += "englishAbleAdjectiveForm" to englishAbleAdjectiveForm(word)
            }
            if (word in agentErVerbs) {
                forms += "englishAgentErNounForm" to englishAgentErNounForm(word)
            }
        }
        if (word in countableNouns) {
            forms += "englishPluralSForm" to englishPluralSForm(word)
            forms += "englishPossessiveApostropheSForm" to
                englishPossessiveApostropheSForm(word)
        }
        if (word in fulNouns) forms += "englishFulAdjectiveForm" to englishFulAdjectiveForm(word)
        if (word in lessNouns) {
            forms += "englishLessAdjectiveForm" to englishLessAdjectiveForm(word)
        }
        if (word in erEstAdjectives) {
            forms += "englishComparativeErForm" to englishComparativeErForm(word)
            forms += "englishSuperlativeEstForm" to englishSuperlativeEstForm(word)
        }
        if (word in lyAdjectives) {
            forms += "englishAdverbLyForm" to englishAdverbLyForm(word)
        }
        if (word in nessAdjectives) {
            forms += "englishNessNounForm" to englishNessNounForm(word)
        }
        if (word in unAdjectives) {
            forms += "englishUnPrefixForm" to englishUnPrefixForm(word)
        }
        return forms.distinctBy { it.second }
    }

    /** أول الكلمات المصنفة بترتيب أقسامها، للعرض على المستخدم. */
    fun englishFirstClassifiedWords(count: Int): List<String> =
        (verbs + countableNouns + gradableAdjectives).distinct().take(count)

    fun englishClassifiedWordCount(): Int =
        (verbs + countableNouns + gradableAdjectives + fulNouns + lessNouns +
            nessAdjectives + unAdjectives).distinct().size

    private val allForms: List<String> by lazy {
        (verbs + countableNouns + gradableAdjectives + fulNouns + lessNouns +
            nessAdjectives + unAdjectives).distinct()
            .flatMap { word -> englishFormsOf(word).map { it.second } }
            .distinct()
    }

    /**
     * مرشحات الدوال لما كتبه المستخدم: صيغ ملتصقة كلمة واحدة تبدأ بالمكتوب،
     * وقاعدة 30% مطبقة هنا فلا تُقترح صيغة كتب أقل من 30% منها.
     */
    fun englishMorphologyCandidates(prefix: String, limit: Int): List<String> {
        val typed = prefix.lowercase()
        if (typed.isEmpty() || limit <= 0) return emptyList()
        return allForms.asSequence()
            .filter { it.startsWith(typed) && it != typed }
            .filter { typed.length * 10 >= it.length * 3 }
            .take(limit)
            .toList()
    }
}
