package com.yaman.keyboard.ime

/**
 * دوال اللغة الإنجليزية الصرفية: كل صيغة كلمة واحدة ملتصقة، لا صيغ من
 * كلمتين منفصلتين. الكلمات مصنفة فرزاً صحيحاً، وكل كلمة في دوالها
 * المناسبة التي تقبلها وتُستخدم فيها فعلاً فقط: الأفعال المنتظمة وحدها
 * لماضي ed، والأسماء المعدودة وحدها للجمع والملكية، والصفات القصيرة
 * القابلة للتفضيل وحدها لـ er/est، وأدوات التعريف والتنكير كلمات عادية
 * لا دوال لها.
 * 10566 كلمة مصنفة بالضبط، بأهميتها من البدائية فالمتوسطة فالأعلى،
 * ومنها الأديان وأشياءها وأسماء البرامج المشهورة بلا تصريف. لا مدخل من
 * كلمتين منفصلتين بمسافة أبداً؛ كل كلمة مفردة وحدها اقتراحاً.
 * قاعدة اللواحق: الأصل وحده في القائمة، والمشتق بأي لاحقة تولّده الدالة
 * ولا يوضع أصلاً مستقلاً: depress تولّد depressed، وdisgust تولّد
 * disgusting، وwonder تولّد wonderful بدالة ful.
 * قاعدة الاسم والفعل: الكلمة التي تصلح اسماً وفعلاً بنفس اللفظ توضع
 * فعلاً لا اسماً إن كان فعلها مستعملاً فعلاً في الكلام اليومي، فالأصل
 * الاسم والفعل في نفس الوقت والتصريف منه: water ماء وتولّد waters
 * عندما تكون فعلاً، وfriend صديق وتولّد friended بمعنى أضاف صديقاً
 * في التواصل. أما ما فعله هامشي أو قاموسي فقط فيبقى اسماً.
 * ============================================================
 * ENGLISH MORPHOLOGY — قواعد العمل لمن يعمل على هذا الملف
 * ============================================================
 * 1) العدد الآن 10566 كلمة مصنفة بالضبط، بعد إضافة كلمات الهاتف
 *    والتقنية الأساسية الناقصة مثل settings وnotifications
 *    وكلمات شائعة ناقصة مثل payment،
 *    بأهميتها من البدائية فالمتوسطة فالأعلى حتى المستخدمة فعلاً، ومنها
 *    الأديان وأشياءها وأسماء البرامج المشهورة بلا أي تصريف،
 *    مثل Facebook وWhatsApp وGemini وClaude وChatGPT، وأسماء علم
 *    بحرفها الكبير كما تُكتب: الدول والمدن وأيام الأسبوع والشهور
 *    واللغات والضمير I، بلا تكرار مع صيغتها الصغيرة.
 * 2) الأصل وحده في القائمة، والمشتق بأي لاحقة تولّده الدالة ولا يوضع
 *    أصلاً مستقلاً: depress تولّد depressed، وdisgust تولّد disgusting،
 *    وwonder تولّد wonderful.
 * 3) المنتهية بـ e في الماضي المنتظم تأخذ d فقط: love تصير loved
 *    (أي نحذف e ونضيف ed).
 * 4) الكلمة التي تصلح اسماً وفعلاً بنفس اللفظ توضع فعلاً إن كان فعلها
 *    شائعاً مستعملاً فعلاً، فالأصل الاسم والفعل معاً والتصريف منه:
 *    water تولّد waters. وما فعله هامشي أو قاموسي فقط يبقى اسماً:
 *    mother وspoon وsun.
 * 5) المستعمل فعلاً فقط: كل كلمة في دوالها التي تقبلها وتُستخدم فيها
 *    في الكلام الحقيقي، لا مجرد صيغة صحيحة في القاموس. تُفحص كل كلمة
 *    على حدة قبل إضافتها، وتُحذف من أي دالة لا تصح لها.
 * 6) الأفعال غير المنتظمة بلا ed: go وhave وbe وcome وstand وdrink.
 * 7) الصفات الطويلة بلا er/est، فهي تأخذ more/most وهي كلمتان منفصلتان
 *    لا تدخلان هنا؛ er/est للقصيرة القابلة للتفضيل فقط.
 * 8) الأسماء غير المعدودة وغير منتظمة الجمع بلا دالة جمع.
 * 9) كل صيغة ملتصقة كلمة واحدة؛ لا سوابق أو لواحق منفصلة ككلمة وحدها،
 *    وأدوات التعريف والتنكير كلمات عادية لا دوال لها.
 * 10) الاقتراحات: سبع صيغ كحد أقصى، ولا تُقترح صيغة كتب المستخدم أقل
 *     من 25% منها (ربع حروفها)، والكلمات التي استعملها المستخدم تأتي أولاً.
 * 11) أسماء الدوال إنجليزية معبّرة تُفهم من الاسم، ولكل قسم ودالة عنوان
 *     إنجليزي ووصف عربي في ملاحظة داخل الكود.
 * 12) دوال لواحق بلغت حوالي مئة كلمة مستعملة فعلاً فأضيفت: tion وity/ty
 *     وal/ical وy وize/ify وance/ence/ancy/ency، ومشتقاتها لا توضع
 *     أصولاً مستقلة بل تولّدها الدالة، والصيغة الثانية تولّد من الأولى
 *     مثل nation ثم national ثم nationality.
 * 13) دالة ive بلغت حوالي مئة كلمة فأضيفت، ومشتقاتها تولّدها الدالة
 *     ولا توضع أصولاً. والكلمات الأساسية العادية (ضمائر وحروف جر وروابط)
 *     في قسمها بلا دوال وتُقترح كما هي.
 * 14) لا كلمة متطابقة حرفياً في مكانين: كل أصل في قسم جذري واحد فقط،
 *     وما يصلح فعلاً أو اسماً وصفة معاً يوضع مرة واحدة في قسم الفعل أو
 *     الاسم وتبقى صيغه الوصفية من قوائم دوالها، وإزالة التكرار في
 *     المرشحات قبل قاعدة 25% وقبل حد السبعة، فلا تُقترح كلمة مرتين
 *     ضمن السبعة أبداً. وما اختلف بعلامة الملكية فهو مختلف.
 * 15) لا كلمة مركبة من جزأين منفصلين بمسافة تكون اقتراحاً أبداً: لا
 *     North Pole ولا Saudi Arabia ولا air conditioner، بل كل كلمة
 *     مفردة وحدها، South وPole وSaudi وArabia وconditioner، ومن أراد
 *     كتب الكلمتين. ولا تُدمج كلمتان منفصلتان في الإنجليزية اختراعاً
 *     لجعلهما مصطلحاً ملتصقاً؛ يبقى فقط ما هو مندمج أصلاً في اللغة
 *     كلمة واحدة مثل WhatsApp وfootball.
 */
internal object EnglishMorphology {
    // ملاحظة بناء: كل قائمة كلمات مهيأة كسولاً by lazy وحدها، فتتوزع
    // التهيئة على طرق صغيرة ولا تتجمع في مهيئ ساكن واحد أكبر من حد
    // JVM ‏(Method too large)؛ الكلمات والدوال كما هي بلا تغيير.

    // ------------------------------------------------------------
    // SECTION 1: VERBS
    // قسم الأفعال: أصول الأفعال، وتشمل ما يصلح اسماً وفعلاً بنفس اللفظ وفعله مستعمل فعلاً.
    // ------------------------------------------------------------
    // ===== قسم الأفعال =====
    // أفعال تقبل s الغائب وing. غير المنتظمة منها لا تأخذ ed.
    private val verbs: List<String> by lazy { listOf(
        "write", "run", "walk", "study", "play", "watch", "wash", "fix",
        "become", "bring", "grow", "let", "begin", "cut", "get", "come",
        "be", "have", "go", "do", "make", "take", "see", "know",
        "think", "work", "live", "love", "help", "start", "stop", "plan",
        "sit", "put", "swim", "travel", "die", "lie", "tie", "dance",
        "drive", "teach", "read", "learn", "speak", "listen", "talk", "call",
        "ask", "answer", "open", "close", "wait", "need", "want", "like",
        "look", "use", "try", "carry", "cry", "enjoy", "stay", "visit",
        "finish", "change", "move", "show", "hear", "feel", "keep", "mean",
        "set", "meet", "pay", "say", "sell", "send", "build", "lose",
        "win", "catch", "buy", "give", "find", "tell", "leave", "happen",
        "provide", "continue", "lead", "understand", "follow", "create", "allow", "add",
        "spend", "offer", "remember", "consider", "appear", "serve", "expect", "fall",
        "reach", "kill", "remain", "suggest", "raise", "pass", "require", "report",
        "decide", "pull", "return", "explain", "hope", "develop", "break", "receive",
        "agree", "support", "hit", "produce", "eat", "cover", "draw", "choose",
        "cause", "point", "place", "involve", "seek", "throw", "forget", "smile",
        "prepare", "join", "suffer", "announce", "thank", "introduce", "marry", "push",
        "save", "perform", "worry", "pick", "wear", "argue", "check", "arrive",
        "laugh", "notice", "imagine", "replace", "fight", "describe", "wonder", "search",
        "accept", "enter", "share", "reduce", "sing", "deliver", "collect", "affect",
        "recognize", "tend", "exist", "protect", "damage", "control", "cross", "mention",
        "attack", "claim", "remove", "confirm", "depend", "compare", "fail", "avoid",
        "manage", "encourage", "admit", "hide", "belong", "repair", "improve", "release",
        "refuse", "handle", "invite", "repeat", "examine", "shake", "survive", "escape",
        "pretend", "connect", "warn", "prefer", "discover", "complain", "divide", "rely",
        "apply", "identify", "name", "print", "turn", "design", "elect", "form",
        "gain", "install", "invent", "record", "unite", "view", "believe", "count",
        "desire", "favour", "predict", "prevent", "remark", "respect", "value", "measure",
        "reason", "suit", "touch", "own", "paint", "clean", "cook", "farm",
        "hunt", "publish", "train", "achieve", "act", "adapt", "address", "admire",
        "adopt", "advance", "advise", "afford", "aim", "alarm", "alert", "apologize",
        "appeal", "appoint", "appreciate", "approach", "approve", "arrange", "arrest", "assign",
        "assist", "assume", "attach", "attempt", "attend", "attract", "bake", "balance",
        "ban", "base", "beg", "behave", "blame", "bless", "blind", "block",
        "boil", "borrow", "bother", "bounce", "bow", "branch", "breathe", "brush",
        "bury", "calculate", "calm", "camp", "cancel", "care", "celebrate", "challenge",
        "charge", "chase", "cheat", "chew", "chop", "clap", "clear", "climb",
        "comb", "command", "comment", "commit", "communicate", "compete", "complete", "concentrate",
        "concern", "conclude", "conduct", "consist", "contain", "copy", "correct", "crack",
        "crash", "crush", "cure", "debate", "decay", "decorate", "delay", "demand",
        "deny", "destroy", "detect", "dial", "disappear", "disappoint", "discuss", "dismiss",
        "display", "drag", "drain", "dress", "gather", "wipe", "wrestle", "yawn",
        "zip", "zoom", "drift", "drill", "drip", "drown", "earn", "edit",
        "educate", "embarrass", "employ", "enable", "engage", "enhance", "ensure", "entertain",
        "excite", "expand", "arise", "awake", "bear", "beat", "bend", "bind",
        "bite", "blow", "breed", "broadcast", "cast", "creep", "feed", "flee",
        "fling", "fly", "forgive", "freeze", "hang", "hold", "hurt", "kneel",
        "lay", "lend", "mislead", "mistake", "overcome", "overhear", "oversee", "overtake",
        "overthrow", "ride", "ring", "sew", "shine", "shoot", "shrink", "slide",
        "sow", "spread", "steal", "sting", "strive", "swear", "sweep", "swing",
        "tear", "undertake", "weave", "weep", "wind", "withdraw", "withstand", "burst",
        "behold", "forsake", "abolish", "absorb", "accelerate", "accommodate", "accompany", "accomplish",
        "accumulate", "accuse", "acknowledge", "acquire", "activate", "adjust", "administer", "advertise",
        "advocate", "allocate", "annoy", "anticipate", "applaud", "assemble", "assess", "associate",
        "assure", "audit", "automate", "award", "bargain", "benefit", "book", "boost",
        "bridge", "budget", "burn", "capture", "cite", "code", "collapse", "combine",
        "compile", "compose", "comprehend", "compute", "confess", "consent", "construct", "consult",
        "consume", "contact", "contract", "contrast", "contribute", "convert", "cooperate", "coordinate",
        "correspond", "crawl", "cultivate", "dare", "deceive", "declare", "decrease", "dedicate",
        "defeat", "defend", "define", "delete", "demonstrate", "depart", "deploy", "deposit",
        "derive", "deserve", "detach", "determine", "differ", "differentiate", "diminish", "dispose",
        "dispute", "distinguish", "distribute", "disturb", "dive", "divorce", "document", "dominate",
        "donate", "download", "dream", "eliminate", "emphasize", "encounter", "enforce", "erase",
        "establish", "estimate", "evaluate", "exclude", "execute", "exhaust", "explode", "exploit",
        "explore", "export", "expose", "express", "extend", "extract", "facilitate", "fade",
        "fetch", "figure", "fill", "filter", "finance", "float", "focus", "formulate",
        "frighten", "fry", "function", "fund", "generate", "govern", "graduate", "grant",
        "grasp", "greet", "guarantee", "harvest", "heal", "hesitate", "highlight", "hire",
        "ignore", "illustrate", "imitate", "implement", "imply", "import", "impose", "include",
        "indicate", "inform", "inherit", "initiate", "inject", "injure", "inquire", "insert",
        "insist", "inspect", "inspire", "instruct", "insult", "insure", "integrate", "intend",
        "interact", "interpret", "interrupt", "interview", "invest", "investigate", "issue", "lack",
        "launch", "level", "locate", "lower", "maintain", "manufacture", "melt", "mimic",
        "mix", "modify", "monitor", "multiply", "murder", "negotiate", "obey", "observe",
        "obtain", "occupy", "offend", "operate", "oppose", "organize", "originate", "owe",
        "panic", "participate", "persuade", "photograph", "picnic", "please", "polish", "pollute",
        "possess", "postpone", "pour", "practice", "preserve", "proceed", "process", "promote",
        "pronounce", "propose", "protest", "punish", "purchase", "pursue", "recommend", "recover",
        "recruit", "reflect", "reform", "regulate", "reject", "relate", "relax", "remind",
        "render", "represent", "resemble", "reserve", "resist", "resolve", "respond", "restore",
        "restrict", "retain", "retire", "reveal", "revise", "satisfy", "scare", "schedule",
        "secure", "select", "separate", "settle", "shape", "shift", "smell", "solve",
        "specify", "strengthen", "succeed", "summarize", "suppose", "surrender", "surround", "sustain",
        "symbolize", "threaten", "tighten", "tolerate", "trace", "transform", "translate", "treat",
        "trigger", "unlock", "upgrade", "upload", "urge", "utilize", "vary", "verify",
        "weigh", "witness", "yield", "permit", "occur", "equip", "grab", "chat",
        "rob", "hug", "nod", "pat", "pinch", "plug", "stir", "strap",
        "trot", "tug", "detail", "disable", "discipline", "interest", "isolate", "limit",
        "mark", "amaze", "bore", "charm", "complicate", "confuse", "depress", "disgust",
        "fascinate", "miss", "overwhelm", "refine", "surprise", "tire", "avail", "comfort",
        "fashion", "adore", "profit", "pray", "wander", "wed", "friend", "shop",
        "store", "question", "right", "head", "end", "face", "force", "park",
        "average", "cloud", "colour", "cost", "date", "deal", "doubt", "drop",
        "exchange", "excuse", "exercise", "fault", "fear", "feature", "file", "film",
        "fire", "firm", "fish", "flash", "flavour", "flood", "flow", "fold",
        "gaze", "glance", "grin", "guard", "guess", "guide", "hand", "harm",
        "hate", "heat", "hurry", "increase", "influence", "joke", "judge", "jump",
        "kick", "kiss", "knock", "label", "lift", "light", "link", "load",
        "lock", "march", "match", "matter", "mind", "model", "note", "order",
        "pack", "pain", "paper", "part", "pause", "phone", "plant", "plot",
        "present", "press", "price", "promise", "race", "rain", "regard", "register",
        "regret", "rent", "reply", "request", "rescue", "rest", "review", "reward",
        "rise", "risk", "rock", "roll", "rub", "rule", "rush", "sack",
        "sail", "scratch", "seat", "sense", "shelter", "shock", "shout", "sigh",
        "sign", "signal", "sin", "sink", "ski", "slip", "smoke", "sort",
        "sound", "spell", "spill", "spot", "squeeze", "stare", "step", "stick",
        "stress", "stretch", "strike", "strip", "stroke", "struggle", "supply", "suspect",
        "swallow", "switch", "tap", "taste", "test", "tip", "tour", "trade",
        "trap", "trick", "trip", "trouble", "twist", "type", "update", "voice",
        "vote", "wake", "wave", "welcome", "whisper", "whistle", "wire", "wish",
        "wrap", "wreck", "yell", "account", "age", "amount", "angle", "arm",
        "author", "state", "group", "program", "number", "eye", "side", "house",
        "service", "line", "team", "kid", "back", "parent", "party", "result",
        "market", "experience", "class", "field", "rate", "drug", "message", "baby",
        "tree", "source", "chance", "table", "picture", "size", "season", "holiday",
        "weekend", "pound", "tax", "bill", "battle", "shadow", "doctor", "nurse",
        "partner", "soldier", "engineer", "minister", "master", "flower", "beach", "bank",
        "station", "wall", "floor", "corner", "centre", "edge", "top", "bottom",
        "ground", "star", "storm", "garden", "video", "shoulder", "skin", "lunch",
        "dish", "chair", "clock", "key", "bag", "box", "bottle", "bowl",
        "fork", "bicycle", "bus", "boat", "ship", "taxi", "wheel", "pen",
        "pencil", "coat", "button", "pocket", "skirt", "belt", "project", "subject",
        "toy", "card", "ticket", "map", "speed", "pride", "will", "humour",
        "labour", "harbour", "border", "mask", "summer", "winter", "page", "email",
        "stone", "tail", "wing", "root", "seed", "curl", "board", "boot",
        "bubble", "bundle", "cable", "captain", "cart", "cave", "chain", "channel",
        "chart", "circle", "coach", "coast", "coin", "condition", "contest", "couple",
        "craft", "crop", "crowd", "curve", "cycle", "dawn", "desert", "diet",
        "dose", "draft", "drum", "duck", "elbow", "stuff", "milk", "sweat",
        "transport", "waste", "iron", "grace", "shame", "trust", "salt", "gas",
        "oil", "water", "sleep", "snow", "air", "power", "pity", "cheer",
        "delight", "boast", "disgrace", "dread", "land", "time", "home", "seem",
        "stand", "drink", "shut", "quit", "bet", "dig", "bleed", "cough",
        "sneeze", "scream", "text", "click", "scroll", "browse", "abandon", "abuse",
        "access", "ache", "affirm", "aggravate", "agitate", "aid", "align", "allot",
        "alter", "alternate", "amend", "amuse", "analyze", "anchor", "anger", "animate",
        "archive", "arouse", "ascend", "assert", "attribute", "await", "awaken", "babysit",
        "backfire", "baffle", "bail", "bandage", "banish", "baptize", "bar", "bark",
        "bash", "bat", "bathe", "batter", "beam", "beep", "betray", "bid",
        "blend", "blink", "blog", "blot", "bluff", "blush", "bolt", "bomb",
        "bond", "bookmark", "brace", "braid", "brake", "brand", "breach", "brew",
        "bribe", "broaden", "bruise", "buckle", "budge", "bully", "bump", "burden",
        "bust", "buzz", "bypass", "calibrate", "campaign", "cap", "carve", "cash",
        "catalog", "cater", "cease", "censor", "chant", "cherish", "chill", "chip",
        "cling", "clip", "coincide", "collide", "commute", "compel", "complement", "compromise",
        "conceal", "concede", "condemn", "confide", "conflict", "confront", "congratulate", "contemplate",
        "contend", "convey", "convince", "cope", "corrupt", "crumble", "curse", "dampen",
        "dazzle", "decline", "defy", "demolish", "denounce", "deprive", "descend", "despair",
        "devote", "dine", "dip", "discard", "ditch", "dump", "dust", "dye",
        "ease", "elaborate", "elevate", "embark", "embrace", "emerge", "emit", "empower",
        "enact", "enchant", "enclose", "endorse", "endure", "enlarge", "enrich", "enroll",
        "envision", "envy", "erect", "erode", "erupt", "evacuate", "evade", "evoke",
        "evolve", "exaggerate", "exceed", "exhibit", "expire", "fasten", "fertilize", "flatter",
        "flick", "flirt", "flutter", "foil", "forbid", "forecast", "foresee", "forward",
        "foster", "found", "frame", "fulfil", "furnish", "fuss", "gamble", "giggle",
        "glare", "glide", "glimpse", "glitter", "glow", "glue", "gossip", "grind",
        "grip", "groan", "hail", "halt", "hammer", "harass", "hover", "howl",
        "hum", "hush", "improvise", "incorporate", "induce", "infect", "inflate", "interfere",
        "invade", "jail", "jam", "knit", "leap", "lecture", "leverage", "liberate",
        "license", "lick", "limp", "linger", "loan", "log", "loosen", "lounge",
        "manipulate", "mediate", "medicate", "merge", "migrate", "motivate", "murmur", "mutter",
        "nap", "narrate", "neglect", "nurture", "omit", "outline", "overflow", "overlap",
        "overlook", "paddle", "pamper", "parade", "pardon", "paste", "patch", "peek",
        "peel", "peep", "penetrate", "perceive", "persist", "pet", "pin", "pitch",
        "plead", "pledge", "plunge", "poke", "ponder", "pop", "pose", "post",
        "praise", "preach", "prove", "provoke", "pump", "queue", "quote", "rattle",
        "rebel", "recall", "refer", "refrain", "refresh", "rinse", "roast", "rotate",
        "ruin", "sacrifice", "salute", "scan", "scatter", "scold", "shed", "shrug",
        "sip", "skip", "slap", "snap", "sniff", "soak", "spare", "spin",
        "spit", "split", "spoil", "stain", "stumble", "submit", "tackle", "tag",
        "tame", "target", "tease", "tempt", "terrify", "tickle", "tilt", "toast",
        "toss", "tow", "trim", "tutor", "undergo", "underline", "unfold", "upset",
        "vacuum", "veto", "vomit", "vow", "wiggle", "wink", "wrinkle", "yank",
        "yearn", "zigzag", "tread", "tremble", "undermine", "utter", "venture", "violate",
        "weld", "wriggle", "outgrow", "outperform", "deactivate", "testify", "articulate", "assassinate",
        "circulate", "collaborate", "compensate", "confiscate", "immigrate", "innovate", "rehabilitate", "renovate",
        "replicate", "resonate", "quicken", "ripen", "sicken", "sweeten", "abide", "acclaim",
        "acquit", "adhere", "allege", "appease", "aspire", "avenge", "avert", "babble",
        "barricade", "caress", "conceive", "condense", "confine", "consolidate", "contaminate", "converse",
        "correlate", "counsel", "deflate", "deteriorate", "diffuse", "displace", "fabricate", "flake",
        "hypnotize", "inaugurate", "infiltrate", "inflict", "intercept", "laminate", "legislate", "mesmerize",
        "monopolize", "nullify", "precede", "quantify", "reap", "revolve", "subsidize", "synthesize",
        "commemorate", "designate", "radiate", "hasten", "moisten", "redden", "roughen", "sadden",
        "slacken", "smarten", "stiffen", "toughen", "whiten", "cheapen", "deafen", "freshen",
        "ally", "knead", "trash", "trend", "quiz", "layer", "phase", "phrase",
        "script", "sight", "site", "slot", "tile", "court", "mug", "backpack",
        "balloon", "fog", "mist", "lust", "butcher", "paw", "mushroom", "ghost",
        "plaster", "pulse", "blanket", "stomach", "rival", "champion", "surface", "zone",
        "garage", "flag", "inch", "mass", "parcel", "rifle", "rocket", "saddle",
        "tank", "theme", "zero", "bench", "deck", "knight", "gut", "gear",
        "hose", "shampoo", "microwave", "pan", "purse", "jar", "pirate", "dice",
        "claw", "flame", "silence", "impress", "leak", "punch", "slam", "subscribe",
        "resume", "react", "progress", "list", "score", "screw", "scrub", "seal",
        "seize", "shave", "shower", "slice", "smash", "snack", "snore", "splash",
        "sponsor", "spray", "spy", "starve", "steam", "steer", "stream", "suck",
        "surf", "survey", "swipe", "sync", "grill", "mop", "honk", "reverse",
        "scrape", "fuel", "groom", "row", "hiccup", "burp", "vaccinate", "resign",
        "thunder", "stalk", "bang", "blast", "boss", "brag", "butter", "cage",
        "choke", "clash", "clog", "clutch", "compliment", "counter", "dab", "dash",
        "debug", "decode", "defrost", "dent", "diagnose", "dictate", "digest", "disconnect",
        "discourage", "disguise", "disobey", "distract", "duplicate", "echo", "eject", "fiddle",
        "flip", "flush", "frown", "frustrate", "gesture", "hatch", "hike", "hint",
        "hook", "hop", "host", "itch", "jog", "juggle", "mend", "mock",
        "mount", "mumble", "nag", "nail", "navigate", "nominate", "pace", "patrol",
        "pile", "pluck", "prohibit", "puzzle", "quarantine", "rally", "rank", "rehearse",
        "relieve", "renew", "riot", "sample", "scoop", "shiver", "shove", "shred",
        "skate", "sketch", "slash", "slope", "smuggle", "snatch", "sob", "soften",
        "soothe", "sparkle", "sprinkle", "stake", "stitch", "stock", "straighten", "strain",
        "stray", "stroll", "subtract", "supervise", "swell", "tailor", "tan", "tape",
        "tattoo", "thaw", "thicken", "tick", "toll", "track", "transfer", "tuck",
        "tune", "uncover", "undo", "undress", "unpack", "vanish", "vibrate", "volunteer",
        "wade", "wage", "weaken", "widen", "wobble", "worship", "wound", "zap",
        "misbehave", "misplace", "misunderstand", "misuse", "overcharge", "overcook", "overdo", "overeat",
        "overestimate", "overload", "overpay", "oversleep", "overthink", "overwork", "underestimate", "unsubscribe",
        "uninstall", "dislike", "unplug", "untie", "unzip", "pair", "whip", "barbecue",
        "lace", "swerve", "skid", "delegate", "darken", "deepen", "harden", "sharpen",
        "shorten", "worsen", "brighten", "credit", "discount", "exit", "experiment", "abort",
        "accent", "acquaint", "bait", "camouflage", "coil", "contradict", "cram", "demote",
        "depict", "deter", "devastate", "devise", "dilute", "disapprove", "discriminate", "disrupt",
        "dissolve", "distort", "divert", "eclipse", "emigrate", "flare", "flatten", "flinch",
        "flop", "flourish", "fumble", "haunt", "heap", "hijack", "hoard", "honour",
        "horrify", "index", "inhale", "intimidate", "lengthen", "lessen", "lighten", "meditate",
        "moan", "mourn", "mow", "nest", "nourish", "optimize", "orient", "perish",
        "pierce", "pioneer", "populate", "reassure", "reinforce", "reside", "resort", "revive",
        "sabotage", "safeguard", "salvage", "saturate", "saw", "sculpt", "seduce", "sentence",
        "shatter", "simulate", "situate", "slaughter", "stem", "stimulate", "substitute", "suppress",
        "surge", "synchronize", "terminate", "thrive", "thrust", "transmit", "disagree", "sprint",
        "squat", "crouch", "exhale", "whisk", "grate", "mash", "scramble", "simmer",
        "swap", "grade", "snooze", "floss", "bleach", "weed", "rake", "shovel",
        "massage", "prescribe", "categorize", "lease", "tiptoe", "roam", "pedal", "decelerate",
        "gasp", "pant", "wheeze", "belch", "squint", "pout", "snort", "stutter",
        "stammer", "chuckle", "crunch", "gulp", "nibble", "munch", "marinate", "garnish",
        "grease", "sift", "mince", "crochet", "embroider", "declutter", "disinfect", "sanitize",
        "ventilate", "wring", "gargle", "moisturize", "sprain", "cramp", "doodle", "scribble",
        "hem", "tweeze", "hoover", "sand", "shelve", "wax", "spice", "stew",
        "skim", "drizzle", "glaze", "halve", "pickle", "poach", "fillet", "preheat",
        "backup", "screenshot", "hack", "format", "encrypt", "spam", "scam", "troll",
        "livestream", "vlog", "binge", "hydrate", "invoice", "mortgage", "dock", "hiss",
        "boo", "wag", "bud", "bloom", "blossom", "sprout", "prune", "wilt",
        "wither", "meow", "purr", "roar", "growl", "chirp", "tweet", "peck",
        "graze", "dribble", "dunk", "lob", "volley", "referee", "umpire", "lunge",
        "shuffle", "sidestep", "stagger", "sway", "waddle", "dart", "dodge", "gallop",
        "hurdle", "somersault", "vault", "sled", "plank", "spar", "blurt", "exclaim",
        "grumble", "rant", "rave", "retort", "brainstorm", "daydream", "infer", "deduce",
        "irritate", "hinder", "impact", "conquer", "compost", "clutter", "fence", "wallpaper",
        "varnish", "caulk", "baste", "blanch", "braise", "broil", "caramelize", "char",
        "cube", "debone", "degrease", "deseed", "hull", "mould", "pare", "pit",
        "puree", "saute", "zest", "nauseate", "shell", "overreact", "compress", "decrypt",
        "input", "offset", "output", "disallow", "discharge", "disclose", "discontinue", "dislocate",
        "disown", "displease", "disprove", "disregard", "disrespect", "distrust", "disqualify", "disintegrate",
        "disengage", "dishearten", "discomfort", "disorder", "disorganize", "overbook", "overcrowd", "overdress",
        "overheat", "overpower", "overrule", "overrun", "overspend", "overstate", "overuse", "overturn",
        "misread", "misspell", "misjudge", "misinform", "mismanage", "mispronounce", "misinterpret", "miscalculate",
        "misdirect", "mishandle", "misquote", "misrepresent", "mistreat", "mistrust", "underpay", "undervalue",
        "undercook", "undercharge", "underperform", "underrate", "understate", "underuse", "outrun", "outnumber",
        "outlive", "outlast", "outsmart", "outbid", "outplay", "outshine", "outsource", "outvote",
        "preview", "preorder", "prepay", "prebook", "preset", "withhold", "counteract", "transplant",
        "transcribe", "transition", "multitask", "coexist", "detox", "defuse", "derail", "devalue",
        "deodorize", "demist", "deselect", "desensitize", "destress", "encircle", "enlist", "embed",
        "procrastinate", "profile", "heighten", "reconcile", "digitize", "prioritize", "humiliate", "convict",
        "sue", "abduct", "backtrack", "bellow", "blacklist", "blackmail", "blindfold", "blunder",
        "blur", "boycott", "brainwash", "bombard", "dangle", "daze", "defame", "devour",
        "eavesdrop", "factor", "fantasize", "fax", "fidget", "idolize", "ignite", "illuminate",
        "immobilize", "impersonate", "implant", "jolt", "jot", "kidnap", "lash", "launder",
        "magnify", "oblige", "query", "ramble", "forge", "dismantle", "eradicate", "extinguish",
        "knot", "disarm", "addict", "detest", "loathe", "resent", "grieve", "prosper",
        "prosecute",
        "doze", "flex", "clench", "grit", "peer", "savour", "smack", "spank",
        "stamp", "stomp", "trample", "trek", "hobble", "breastfeed", "wean", "sleepwalk",
        "feast", "gnaw", "gobble", "slurp", "guzzle", "inhabit", "sublet", "evict",
        "refurbish", "stash", "latch", "creak", "squeak", "cartwheel", "mingle", "treasure",
        "console", "rip", "fray", "recuperate", "relapse", "overdose", "cuddle", "snuggle",
        "prod", "nudge", "tumble", "perspire", "ferment", "refrigerate", "scour", "peg",
        "starch", "scorch", "singe", "lisp", "dwell", "pave", "chatter", "research",
        "chomp", "nestle", "thump", "raid", "loot", "haggle", "auction", "twirl",
        "squirm", "rumble", "crackle", "chime", "rustle", "clatter", "clang", "thud",
        "flap", "slither", "coo", "quack", "bleat", "neigh", "moo", "oink",
        "throb", "enrol", "drench", "puff", "gauge", "snare", "ambush", "strangle",
        "suffocate", "spade", "hoe", "lever", "wrench", "staple", "clamp", "clasp",
        "summon", "opt", "rot", "evaporate", "mill", "forage", "photocopy", "proofread",
        "shear", "practise", "freelance", "mentor", "stall", "twinkle", "gust", "pounce",
        "google", "snowboard", "disembark", "annotate", "paraphrase", "expel", "suspend", "detain",
        "network", "shoplift", "hitchhike", "jaywalk", "hibernate", "podcast", "troubleshoot", "checkmate",
        "splurge", "carpool", "rideshare", "tailgate", "valet", "irrigate", "plagiarize", "pickpocket",
        "miscarry", "menstruate", "urinate", "reprimand", "darn", "curtsy", "enamel", "frizz",
        "husk", "squash", "sponge", "hedge", "fan", "curb", "package", "bike",
        "trail", "pool", "net", "screen", "spark", "hinge", "pivot", "loaf",
        "term", "drone", "riddle",
            "stack", "quarrel", "escort", "sunbathe", "stride", "haul", "headbutt", "fart",
        "intern", "apprentice", "diverge", "alight", "plow", "mulch", "graft", "mate",
        "roost", "whine", "whimper", "homeschool", "housesit", "petsit", "sightsee",
        "carjack", "trespass", "vandalize", "litter", "upcycle", "dredge", "tarmac", "gravel",
        "asphalt", "lacquer", "buff", "shuck", "distill", "bartend", "usher", "chauffeur",
        "chaperone", "reimburse", "repeal", "imprison", "deport", "exile", "shun", "plunder",
        "blockade", "retrieve", "orbit", "lurk", "snoop", "wiretap", "pinpoint", "mail",
        "courier", "chitchat", "resuscitate", "amble", "sear", "infuse", "curdle", "churn",
        "fumigate", "exterminate", "inoculate", "amputate", "sedate", "cremate", "wail", "decompress",
        "hallucinate", "fool", "swindle", "defraud", "embezzle", "peddle", "wholesale", "overhaul",
        "flunk", "ace", "downgrade", "revitalize", "bulldoze", "excavate", "fell", "rap",
        "rhyme", "solo", "audition", "gig", "loop", "serenade", "carol", "repent",
        "elope", "woo", "swaddle", "downsize", "freeload", "skive", "joyride", "jackknife",
        "sideswipe", "crease", "crumple", "rumple", "muddle", "smooch", "nuzzle", "beckon",
        "stoop", "empathize", "jeer", "heckle", "groove", "boogie", "twerk", "sleet",
        "submerge", "crinkle", "pleat", "felt", "perm", "crimp", "plait", "dreadlock",
        "bob", "rebuff", "untangle", "unravel", "tingle", "quiver", "shudder", "twitch",
        "jerk", "wince", "scowl", "bulge", "gag", "drool", "scab", "clot",
        "rust", "germinate", "incubate", "molt", "arbitrate", "parole", "extradite", "besiege",
        "freight", "lug", "canter", "saunter", "percolate", "gawk", "gape", "ogle",
        "peruse", "pirouette", "precipitate", "inundate", "parch", "speckle", "fleck", "pulsate",
        "prickle", "convulse", "spasm", "grimace", "retch", "slobber", "convalesce", "regress",
        "decompose", "vaporize", "oxidize", "corrode", "tarnish", "abrade", "picket", "shuttle",
        "streak", "sieve", "quarry", "forcefeed", "upskill", "dogsit", "catsit",
        "childmind", "ladle", "handwrite", "spellcheck", "crosscheck",
        "cosleep", "coparent", "cohost", "coauthor", "cosign", "cofound", "flatshare",
        "ghostwrite", "panfry", "jobhunt",
        "iceskate", "rollerskate", "waterski", "jetski", "wakeboard", "kiteboard", "paddleboard",
        "bodyboard", "skimboard", "sandboard", "longboard", "snowshoe", "manicure", "splint", "cuff",
        "shield", "sandpaper", "chisel", "gouge", "rivet", "tack", "twine", "shackle",
        "winch", "wedge", "crank", "jab", "nickel", "rid", "combat", "position",
        "range", "stage", "style", "sum", "tone", "poll", "scheme",
            "photobomb", "annihilate", "convene", "emanate", "glisten", "jostle", "parse", "reel",
        "slump", "thwart", "crowdsource", "annul", "converge", "emancipate", "gloat", "jumble",
        "partake", "refract", "slur", "tinge", "crowdfund", "anoint", "corroborate", "embellish",
        "gloom", "jut", "partition", "refute", "slush", "tinker", "telecommute", "antagonize",
        "covet", "embody", "glorify", "juxtapose", "patent", "regurgitate", "smear", "tint",
        "backstab", "appall", "crave", "emulate", "gloss", "kowtow", "patronize", "reign",
        "smirk", "titillate", "badmouth", "appraise", "cripple", "encamp", "gnash", "lament",
        "pelt", "reinstate", "smite", "titrate", "apprehend", "critique", "encapsulate",
        "goad", "lampoon", "perforate", "reiterate", "smolder", "titter", "flowchart", "ascertain",
        "crucify", "encode", "goof", "languish", "perk", "rejoice", "smother", "toddle",
        "storyboard", "ascribe", "cue", "encompass", "grope", "lapse", "permeate", "rekindle",
        "smudge", "toggle", "prototype", "assail", "cull", "encroach", "grouch", "lather",
        "perpetrate", "relegate", "snag", "toil", "wireframe", "assault", "culminate", "encumber",
        "grudge", "leash", "perpetuate", "relinquish", "snarl", "topple", "squander", "assimilate",
        "curtail", "endanger", "grunt", "levitate", "perplex", "remedy", "sneer", "torment",
        "lag", "assort", "dabble", "endeavor", "guffaw", "levy", "persecute", "remit",
        "snicker", "torpedo", "glitch", "astonish", "daunt", "endow", "gurgle", "liaise",
        "persevere", "remonstrate", "snigger", "torture", "astound", "deaden", "engender", "gush",
        "liken", "pertain", "rendezvous", "snip", "totter", "attain", "decimate", "engrave",
        "gyrate", "liquidate", "perturb", "renounce", "snivel", "tout", "attest", "decipher",
        "engross", "habituate", "litigate", "pervade", "repel", "snog", "traipse", "dox",
        "augment", "decree", "engulf", "hamper", "loiter", "pest", "replenish", "snub",
        "transfigure", "phish", "authenticate", "deduct", "enlighten", "harpoon", "loll", "pester",
        "reproach", "snuff", "transfuse", "spoof", "backslide", "deem", "enliven", "harrow",
        "loom", "petrify", "repudiate", "snuffle", "transgress", "sext", "bale", "deface",
        "ennoble", "hash", "lop", "piggyback", "repute", "soar", "transmute", "hashtag",
        "balk", "default", "enrage", "hearken", "lubricate", "pillage", "rescind", "stymie",
        "transpire", "airbrush", "barge", "defer", "ensconce", "hearten", "lull", "ping",
        "resurrect", "sojourn", "waylay", "bask", "defile", "enshrine", "heave",
        "lumber", "pique", "retaliate", "solicit", "transpose", "microblog", "bawl", "deflect",
        "enslave", "hector", "lurch", "plague", "retard", "sop", "traumatize", "hitch",
        "bead", "deform", "ensnare", "herald", "lure", "plod", "retract", "span",
        "traverse", "beget", "degrade", "ensue", "herd", "luxuriate", "plop",
        "revamp", "spawn", "trench", "beguile", "dehydrate", "entail", "hew",
        "lynch", "plummet", "revel", "speck", "trickle", "belie", "deign",
        "entangle", "hoax", "madden", "pluralize", "revenge", "spew", "trifle",
        "belittle", "deify", "enthrall", "hoist", "maim", "poise", "revert", "splatter",
        "triumph", "bemuse", "delineate", "entice", "hone", "malign", "portray",
        "revoke", "splay", "troop", "purge", "bequeath", "delve", "entitle", "hound",
        "mandate", "postulate", "revolt", "splice", "trounce", "drywall", "berate", "demarcate",
        "entomb", "huddle", "maneuver", "posture", "ridicule", "spook", "trump", "shingle",
        "bereave", "demean", "entrap", "hump", "mangle", "prank", "rig", "spool",
        "truncate", "solder", "beseech", "demoralize", "entreat", "hunch", "manifest", "preclude",
        "rile", "spout", "tweak", "tote", "gel", "rasp", "scaffold",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها
        "circumcise", "ordain", "consecrate", "absolve", "proselytize", "evangelize", "exorcise", "excommunicate",
        "canonize", "christen", "recite", "abstain", "tithe", "atone", "redeem", "sanctify",
        "exalt", "venerate", "blaspheme", "intercede", "prostrate", "crusade", "martyr", "prophesy",
        "desecrate",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب
        "clone", "commence", "confer", "conform", "conserve", "constitute", "discern", "dispatch",
        "disperse", "distance", "doom", "entrust", "esteem", "exert", "feign", "flock",
        "forfeit", "fortify", "harness", "heed", "hurl", "hustle", "immerse", "impair",
        "impart", "impede", "implicate", "imprint", "incite", "incline", "indulge", "infringe",
        "ingest", "inhibit", "instigate", "insulate", "interchange", "interrogate", "intervene", "intrude",
        "inventory", "invoke", "jest", "jingle", "kindle", "leer", "mitigate", "bewilder",
        "bridle", "clothe", "compound", "conspire", "elongate", "elucidate", "enumerate", "envelop",
        "exude", "fatten", "flaunt", "gleam", "grapple", "impoverish", "incinerate", "interject",
        "irradiate", "jettison", "marshal", "marvel", "merit",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة
        "constrain", "presume", "prevail", "proclaim", "procure", "profess", "ratify", "rectify",
        "restrain", "retreat", "sanction", "speculate", "stipulate", "subdue", "supplement", "surpass",
        "vacate", "vindicate", "waive", "warrant", "wield", "moor", "muster", "oppress",
        "oscillate", "petition", "preside", "probe", "rage", "ransack", "recollect", "reverberate",
        "ripple", "rouse", "scorn", "scout", "secede", "sever", "shimmer", "slant",
        "sneak", "stifle", "subsist", "tally", "tamper", "tangle", "thrash", "thrill",
        "accentuate", "accrue", "adjudicate", "admonish", "adorn", "affiliate", "afflict", "aggregate",
        "alienate", "alleviate", "allure", "amalgamate", "amass", "ameliorate", "annex", "apportion",
        "arraign", "assuage", "barrage", "barter", "befriend", "bestow", "bias", "bicker",
        "bisect", "blaze", "bolster", "boom", "broach", "brood", "buck", "cajole",
        "unmute", "unfollow", "tether", "autocorrect", "cache", "configure", "screencast",
        // أفعال ناقصة شائعة، وqualify/can/dry/object أصول موجودة أُسندت للفعل (unwind غير منتظم فبلا ed).
        "interface", "demo", "unfriend", "unblock", "resize", "backspace", "indent", "cruise",
        "organise", "reheat", "recharge", "unwind", "qualify", "can", "dry", "object",
    ).distinct() }

    // ------------------------------------------------------------
    // Regular verbs for past -ed
    // الأفعال المنتظمة وحدها لماضي ed؛ غير المنتظمة خارجها فلا تخرج صيغة خاطئة.
    // ------------------------------------------------------------
    // أفعال منتظمة وحدها لماضي ed.
    private val regularVerbs: Set<String> by lazy { setOf(
        "walk", "study", "play", "watch", "wash", "fix", "work", "live",
        "love", "help", "start", "stop", "plan", "travel", "die", "lie",
        "tie", "dance", "learn", "listen", "talk", "call", "ask", "answer",
        "open", "close", "wait", "need", "want", "like", "look", "use",
        "try", "carry", "cry", "enjoy", "stay", "visit", "finish", "change",
        "move", "show", "happen", "provide", "continue", "follow", "create", "allow",
        "add", "offer", "remember", "consider", "appear", "serve", "expect", "reach",
        "remain", "suggest", "raise", "pass", "require", "report", "decide", "pull",
        "return", "explain", "hope", "develop", "receive", "agree", "support", "produce",
        "cover", "cause", "point", "place", "involve", "smile", "prepare", "join",
        "suffer", "announce", "thank", "introduce", "marry", "push", "save", "perform",
        "worry", "pick", "argue", "check", "arrive", "laugh", "notice", "imagine",
        "replace", "describe", "wonder", "search", "accept", "enter", "share", "reduce",
        "deliver", "collect", "affect", "recognize", "tend", "exist", "protect", "damage",
        "control", "cross", "mention", "attack", "claim", "remove", "confirm", "depend",
        "compare", "fail", "avoid", "manage", "encourage", "admit", "belong", "repair",
        "improve", "release", "refuse", "handle", "invite", "repeat", "examine", "survive",
        "escape", "pretend", "connect", "warn", "prefer", "discover", "complain", "divide",
        "rely", "apply", "identify", "achieve", "act", "adapt", "address", "admire",
        "adopt", "advance", "advise", "afford", "aim", "alarm", "alert", "apologize",
        "appeal", "appoint", "appreciate", "approach", "approve", "arrange", "arrest", "assign",
        "assist", "assume", "attach", "attempt", "attend", "attract", "bake", "balance",
        "ban", "base", "beg", "behave", "blame", "bless", "blind", "block",
        "boil", "borrow", "bother", "bounce", "bow", "branch", "breathe", "brush",
        "bury", "calculate", "calm", "camp", "cancel", "care", "celebrate", "challenge",
        "charge", "chase", "cheat", "chew", "chop", "clap", "clean", "clear",
        "climb", "comb", "command", "comment", "commit", "communicate", "compete", "complete",
        "concentrate", "concern", "conclude", "conduct", "consist", "contain", "cook", "copy",
        "correct", "count", "crack", "crash", "crush", "cure", "debate", "decay",
        "decorate", "delay", "demand", "deny", "design", "destroy", "detect", "dial",
        "disappear", "disappoint", "discuss", "dismiss", "display", "drag", "drain", "dress",
        "elect", "farm", "form", "gain", "hunt", "install", "invent", "measure",
        "name", "own", "paint", "predict", "prevent", "print", "respect", "suit",
        "touch", "train", "turn", "unite", "view", "wipe", "wrestle", "yawn",
        "zip", "zoom", "drift", "drill", "drip", "drown", "earn", "edit",
        "educate", "embarrass", "employ", "enable", "engage", "enhance", "ensure", "entertain",
        "excite", "expand", "abolish", "absorb", "accelerate", "accommodate", "accompany", "accomplish",
        "accumulate", "accuse", "acknowledge", "acquire", "activate", "adjust", "administer", "advertise",
        "advocate", "allocate", "annoy", "anticipate", "applaud", "assemble", "assess", "associate",
        "assure", "audit", "automate", "award", "bargain", "benefit", "book", "boost",
        "bridge", "budget", "burn", "capture", "cite", "code", "collapse", "combine",
        "compile", "compose", "comprehend", "compute", "confess", "consent", "construct", "consult",
        "consume", "contact", "contract", "contrast", "contribute", "convert", "cooperate", "coordinate",
        "correspond", "crawl", "cultivate", "dare", "deceive", "declare", "decrease", "dedicate",
        "defeat", "defend", "define", "delete", "demonstrate", "depart", "deploy", "deposit",
        "derive", "deserve", "detach", "determine", "differ", "differentiate", "diminish", "dispose",
        "dispute", "distinguish", "distribute", "disturb", "dive", "divorce", "document", "dominate",
        "donate", "download", "dream", "eliminate", "emphasize", "encounter", "enforce", "erase",
        "establish", "estimate", "evaluate", "exclude", "execute", "exhaust", "explode", "exploit",
        "explore", "export", "expose", "express", "extend", "extract", "facilitate", "fade",
        "fetch", "figure", "fill", "filter", "finance", "float", "focus", "formulate",
        "frighten", "fry", "function", "fund", "generate", "govern", "graduate", "grant",
        "grasp", "greet", "guarantee", "harvest", "heal", "hesitate", "highlight", "hire",
        "ignore", "illustrate", "imitate", "implement", "imply", "import", "impose", "include",
        "indicate", "inform", "inherit", "initiate", "inject", "injure", "inquire", "insert",
        "insist", "inspect", "inspire", "instruct", "insult", "insure", "integrate", "intend",
        "interact", "interpret", "interrupt", "interview", "invest", "investigate", "issue", "lack",
        "launch", "level", "locate", "lower", "maintain", "manufacture", "melt", "mimic",
        "mix", "modify", "monitor", "multiply", "murder", "negotiate", "obey", "observe",
        "obtain", "occupy", "offend", "operate", "oppose", "organize", "originate", "owe",
        "panic", "participate", "persuade", "photograph", "picnic", "please", "polish", "pollute",
        "possess", "postpone", "pour", "practice", "preserve", "proceed", "process", "promote",
        "pronounce", "propose", "protest", "punish", "purchase", "pursue", "recommend", "recover",
        "recruit", "reflect", "reform", "regulate", "reject", "relate", "relax", "remind",
        "render", "represent", "resemble", "reserve", "resist", "resolve", "respond", "restore",
        "restrict", "retain", "retire", "reveal", "revise", "satisfy", "scare", "schedule",
        "secure", "select", "separate", "settle", "shape", "shift", "smell", "solve",
        "specify", "strengthen", "succeed", "summarize", "suppose", "surrender", "surround", "sustain",
        "symbolize", "threaten", "tighten", "tolerate", "trace", "transform", "translate", "treat",
        "trigger", "unlock", "upgrade", "upload", "urge", "utilize", "vary", "verify",
        "weigh", "witness", "yield", "permit", "occur", "equip", "grab", "chat",
        "rob", "hug", "nod", "pat", "pinch", "plug", "stir", "strap",
        "trot", "tug", "detail", "disable", "discipline", "interest", "isolate", "limit",
        "mark", "amaze", "bore", "charm", "complicate", "confuse", "depress", "disgust",
        "fascinate", "miss", "overwhelm", "refine", "surprise", "tire", "avail", "comfort",
        "fashion", "adore", "profit", "pray", "wander", "wed", "friend", "shop",
        "store", "question", "right", "head", "end", "face", "force", "park",
        "average", "cloud", "colour", "date", "doubt", "drop", "exchange", "excuse",
        "exercise", "fault", "fear", "feature", "file", "film", "fire", "firm",
        "fish", "flash", "flavour", "flood", "flow", "fold", "gaze", "glance",
        "grin", "guard", "guess", "guide", "hand", "harm", "hate", "heat",
        "hurry", "increase", "influence", "joke", "judge", "jump", "kick", "kiss",
        "knock", "label", "lift", "link", "load", "lock", "march", "match",
        "matter", "mind", "model", "note", "order", "pack", "pain", "paper",
        "part", "pause", "phone", "plant", "plot", "present", "press", "price",
        "promise", "race", "rain", "regard", "register", "regret", "rent", "reply",
        "request", "rescue", "rest", "review", "reward", "risk", "rock", "roll",
        "rub", "rule", "rush", "sack", "sail", "scratch", "seat", "sense",
        "shelter", "shock", "shout", "sigh", "sign", "signal", "sin", "ski",
        "slip", "smoke", "sort", "sound", "spell", "spill", "spot", "squeeze",
        "stare", "step", "stress", "stretch", "strip", "stroke", "struggle", "supply",
        "suspect", "swallow", "switch", "tap", "taste", "test", "tip", "tour",
        "trade", "trap", "trick", "trip", "trouble", "twist", "type", "update",
        "voice", "vote", "wave", "welcome", "whisper", "whistle", "wire", "wish",
        "wrap", "wreck", "yell", "account", "age", "amount", "angle", "arm",
        "author", "state", "group", "program", "number", "eye", "side", "house",
        "service", "line", "team", "kid", "back", "parent", "party", "result",
        "market", "experience", "class", "field", "rate", "drug", "message", "baby",
        "tree", "source", "chance", "table", "picture", "size", "season", "holiday",
        "weekend", "pound", "tax", "bill", "battle", "shadow", "doctor", "nurse",
        "partner", "soldier", "engineer", "minister", "master", "flower", "beach", "bank",
        "station", "wall", "floor", "corner", "centre", "edge", "top", "bottom",
        "ground", "star", "storm", "garden", "video", "shoulder", "skin", "lunch",
        "dish", "chair", "clock", "key", "bag", "box", "bottle", "bowl",
        "fork", "bicycle", "bus", "boat", "ship", "taxi", "wheel", "pen",
        "pencil", "coat", "button", "pocket", "skirt", "belt", "project", "subject",
        "toy", "card", "ticket", "map", "speed", "pride", "will", "humour",
        "labour", "harbour", "border", "mask", "summer", "winter", "page", "email",
        "stone", "tail", "wing", "root", "seed", "curl", "board", "boot",
        "bubble", "bundle", "cable", "captain", "cart", "cave", "chain", "channel",
        "chart", "circle", "coach", "coast", "coin", "condition", "contest", "couple",
        "craft", "crop", "crowd", "curve", "cycle", "dawn", "desert", "diet",
        "dose", "draft", "drum", "duck", "elbow", "stuff", "milk", "sweat",
        "transport", "waste", "iron", "grace", "shame", "trust", "salt", "gas",
        "oil", "water", "snow", "air", "power", "pity", "cheer", "delight",
        "boast", "disgrace", "dread", "land", "time", "home", "seem", "cough",
        "sneeze", "scream", "text", "click", "scroll", "browse", "abandon", "abuse",
        "access", "ache", "affirm", "aggravate", "agitate", "aid", "align", "allot",
        "alter", "alternate", "amend", "amuse", "analyze", "anchor", "anger", "animate",
        "archive", "arouse", "ascend", "assert", "attribute", "await", "awaken", "backfire",
        "baffle", "bail", "bandage", "banish", "baptize", "bar", "bark", "bash",
        "bat", "bathe", "batter", "beam", "beep", "betray", "blend", "blink",
        "blog", "blot", "bluff", "blush", "bolt", "bomb", "bond", "bookmark",
        "brace", "braid", "brake", "brand", "breach", "brew", "bribe", "broaden",
        "bruise", "buckle", "budge", "bully", "bump", "burden", "bust", "buzz",
        "bypass", "calibrate", "campaign", "cap", "carve", "cash", "catalog", "cater",
        "cease", "censor", "chant", "cherish", "chill", "chip", "clip", "coincide",
        "collide", "commute", "compel", "complement", "compromise", "conceal", "concede", "condemn",
        "confide", "conflict", "confront", "congratulate", "contemplate", "contend", "convey", "convince",
        "cope", "corrupt", "crumble", "curse", "dampen", "dazzle", "decline", "defy",
        "demolish", "denounce", "deprive", "descend", "despair", "devote", "dine", "dip",
        "discard", "ditch", "dump", "dust", "dye", "ease", "elaborate", "elevate",
        "embark", "embrace", "emerge", "emit", "empower", "enact", "enchant", "enclose",
        "endorse", "endure", "enlarge", "enrich", "enroll", "envision", "envy", "erect",
        "erode", "erupt", "evacuate", "evade", "evoke", "evolve", "exaggerate", "exceed",
        "exhibit", "expire", "fasten", "fertilize", "flatter", "flick", "flirt", "flutter",
        "foil", "forecast", "forward", "foster", "found", "frame", "fulfil", "furnish",
        "fuss", "gamble", "giggle", "glare", "glide", "glimpse", "glitter", "glow",
        "glue", "gossip", "grip", "groan", "hail", "halt", "hammer", "harass",
        "hover", "howl", "hum", "hush", "improvise", "incorporate", "induce", "infect",
        "inflate", "interfere", "invade", "jail", "jam", "knit", "leap", "lecture",
        "leverage", "liberate", "license", "lick", "limp", "linger", "loan", "log",
        "loosen", "lounge", "manipulate", "mediate", "medicate", "merge", "migrate", "motivate",
        "murmur", "mutter", "nap", "narrate", "neglect", "nurture", "omit", "outline",
        "overflow", "overlap", "overlook", "paddle", "pamper", "parade", "pardon", "paste",
        "patch", "peek", "peel", "peep", "penetrate", "perceive", "persist", "pet",
        "pin", "pitch", "plead", "pledge", "plunge", "poke", "ponder", "pop",
        "pose", "post", "praise", "preach", "prove", "provoke", "pump", "queue",
        "quote", "rattle", "rebel", "recall", "refer", "refrain", "refresh", "rinse",
        "roast", "rotate", "ruin", "sacrifice", "salute", "scan", "scatter", "scold",
        "shrug", "sip", "skip", "slap", "snap", "sniff", "soak", "spare",
        "spoil", "stain", "stumble", "submit", "tackle", "tag", "tame", "target",
        "tease", "tempt", "terrify", "tickle", "tilt", "toast", "toss", "tow",
        "trim", "tutor", "underline", "unfold", "vacuum", "veto", "vomit", "vow",
        "wiggle", "wink", "wrinkle", "yank", "yearn", "zigzag", "tremble", "undermine",
        "utter", "venture", "violate", "weld", "wriggle", "outperform", "deactivate", "testify",
        "articulate", "assassinate", "circulate", "collaborate", "compensate", "confiscate", "immigrate", "innovate",
        "rehabilitate", "renovate", "replicate", "resonate", "quicken", "ripen", "sicken", "sweeten",
        "abide", "acclaim", "acquit", "adhere", "allege", "appease", "aspire", "avenge",
        "avert", "babble", "barricade", "caress", "conceive", "condense", "confine", "consolidate",
        "contaminate", "converse", "correlate", "counsel", "deflate", "deteriorate", "diffuse", "displace",
        "fabricate", "flake", "hypnotize", "inaugurate", "infiltrate", "inflict", "intercept", "laminate",
        "legislate", "mesmerize", "monopolize", "nullify", "precede", "quantify", "reap", "revolve",
        "subsidize", "synthesize", "commemorate", "designate", "radiate", "hasten", "moisten", "redden",
        "roughen", "sadden", "slacken", "smarten", "stiffen", "toughen", "whiten", "cheapen",
        "deafen", "freshen", "ally", "knead", "trash", "trend", "quiz", "layer",
        "phase", "phrase", "script", "sight", "site", "slot", "tile", "court",
        "mug", "backpack", "balloon", "fog", "mist", "lust", "butcher", "paw",
        "mushroom", "ghost", "plaster", "pulse", "blanket", "stomach", "rival", "champion",
        "surface", "zone", "garage", "flag", "inch", "mass", "parcel", "rifle",
        "rocket", "saddle", "tank", "theme", "zero", "bench", "deck", "knight",
        "gut", "gear", "hose", "shampoo", "microwave", "pan", "purse", "jar",
        "pirate", "dice", "claw", "flame", "silence", "impress", "leak", "punch",
        "slam", "subscribe", "resume", "react", "progress", "list", "score", "screw",
        "scrub", "seal", "seize", "shave", "shower", "slice", "smash", "snack",
        "snore", "splash", "sponsor", "spray", "spy", "starve", "steam", "steer",
        "stream", "suck", "surf", "survey", "swipe", "sync", "grill", "mop",
        "honk", "reverse", "scrape", "fuel", "groom", "row", "hiccup", "burp",
        "vaccinate", "resign", "thunder", "stalk", "bang", "blast", "boss", "brag",
        "butter", "cage", "choke", "clash", "clog", "clutch", "compliment", "counter",
        "dab", "dash", "debug", "decode", "defrost", "dent", "diagnose", "dictate",
        "digest", "disconnect", "discourage", "disguise", "disobey", "distract", "duplicate", "echo",
        "eject", "fiddle", "flip", "flush", "frown", "frustrate", "gesture", "hatch",
        "hike", "hint", "hook", "hop", "host", "itch", "jog", "juggle",
        "mend", "mock", "mount", "mumble", "nag", "nail", "navigate", "nominate",
        "pace", "patrol", "pile", "pluck", "prohibit", "puzzle", "quarantine", "rally",
        "rank", "rehearse", "relieve", "renew", "riot", "sample", "scoop", "shiver",
        "shove", "shred", "skate", "sketch", "slash", "slope", "smuggle", "snatch",
        "sob", "soften", "soothe", "sparkle", "sprinkle", "stake", "stitch", "stock",
        "straighten", "strain", "stray", "stroll", "subtract", "supervise", "swell", "tailor",
        "tan", "tape", "tattoo", "thaw", "thicken", "tick", "toll", "track",
        "transfer", "tuck", "tune", "uncover", "undress", "unpack", "vanish", "vibrate",
        "volunteer", "wade", "wage", "weaken", "widen", "wobble", "worship", "wound",
        "zap", "misbehave", "misplace", "misuse", "overcharge", "overcook", "overestimate", "overload",
        "overwork", "underestimate", "unsubscribe", "uninstall", "dislike", "unplug", "untie", "unzip",
        "pair", "whip", "barbecue", "lace", "swerve", "skid", "delegate", "darken",
        "deepen", "harden", "sharpen", "shorten", "worsen", "brighten", "credit", "discount",
        "exit", "experiment", "abort", "accent", "acquaint", "bait", "camouflage", "coil",
        "contradict", "cram", "demote", "depict", "deter", "devastate", "devise", "dilute",
        "disapprove", "discriminate", "disrupt", "dissolve", "distort", "divert", "eclipse", "emigrate",
        "flare", "flatten", "flinch", "flop", "flourish", "fumble", "haunt", "heap",
        "hijack", "hoard", "honour", "horrify", "index", "inhale", "intimidate", "lengthen",
        "lessen", "lighten", "meditate", "moan", "mourn", "mow", "nest", "nourish",
        "optimize", "orient", "perish", "pierce", "pioneer", "populate", "reassure", "reinforce",
        "reside", "resort", "revive", "sabotage", "safeguard", "salvage", "saturate", "sculpt",
        "seduce", "sentence", "shatter", "simulate", "situate", "slaughter", "stem", "stimulate",
        "substitute", "suppress", "surge", "synchronize", "terminate", "thrive", "transmit", "disagree",
        "sprint", "squat", "crouch", "exhale", "whisk", "grate", "mash", "scramble",
        "simmer", "swap", "grade", "snooze", "floss", "bleach", "weed", "rake",
        "shovel", "massage", "prescribe", "categorize", "lease", "tiptoe", "roam", "pedal",
        "decelerate", "gasp", "pant", "wheeze", "belch", "squint", "pout", "snort",
        "stutter", "stammer", "chuckle", "crunch", "gulp", "nibble", "munch", "marinate",
        "garnish", "grease", "sift", "mince", "crochet", "embroider", "declutter", "disinfect",
        "sanitize", "ventilate", "gargle", "moisturize", "sprain", "cramp", "doodle", "scribble",
        "hem", "tweeze", "hoover", "sand", "shelve", "wax", "spice", "stew",
        "skim", "drizzle", "glaze", "halve", "pickle", "poach", "fillet", "preheat",
        "screenshot", "hack", "format", "encrypt", "spam", "scam", "troll",
        "livestream", "vlog", "binge", "hydrate", "invoice", "mortgage", "dock", "hiss",
        "boo", "wag", "bud", "bloom", "blossom", "sprout", "prune", "wilt",
        "wither", "meow", "purr", "roar", "growl", "chirp", "tweet", "peck",
        "graze", "dribble", "dunk", "lob", "volley", "referee", "umpire", "lunge",
        "shuffle", "sidestep", "stagger", "sway", "waddle", "dart", "dodge", "gallop",
        "hurdle", "somersault", "vault", "sled", "plank", "spar", "blurt", "exclaim",
        "grumble", "rant", "rave", "retort", "brainstorm", "daydream", "infer", "deduce",
        "irritate", "hinder", "impact", "conquer", "compost", "clutter", "fence", "wallpaper",
        "varnish", "caulk", "baste", "blanch", "braise", "broil", "caramelize", "char",
        "cube", "debone", "degrease", "deseed", "hull", "mould", "pare", "pit",
        "puree", "saute", "zest", "nauseate", "shell", "overreact", "compress", "decrypt",
        "input", "output", "disallow", "discharge", "disclose", "discontinue", "dislocate", "disown",
        "displease", "disprove", "disregard", "disrespect", "distrust", "disqualify", "disintegrate", "disengage",
        "dishearten", "discomfort", "disorder", "disorganize", "overbook", "overcrowd", "overdress", "overheat",
        "overpower", "overrule", "overstate", "overuse", "overturn", "misspell", "misjudge",
        "misinform", "mismanage", "mispronounce", "misinterpret", "miscalculate", "misdirect", "mishandle", "misquote",
        "misrepresent", "mistreat", "mistrust", "undervalue", "undercook", "undercharge", "underperform",
        "underrate", "understate", "underuse", "outnumber", "outlive", "outlast", "outsmart", "outplay",
        "outsource", "outvote", "preview", "preorder", "prebook", "counteract",
        "transplant", "transcribe", "transition", "multitask", "coexist", "detox", "defuse", "derail",
        "devalue", "deodorize", "demist", "deselect", "desensitize", "destress", "encircle", "enlist",
        "embed", "procrastinate", "profile", "heighten", "reconcile", "digitize", "prioritize", "humiliate",
        "convict", "sue", "abduct", "backtrack", "bellow", "blacklist", "blackmail", "blindfold",
        "blunder", "blur", "boycott", "brainwash", "bombard", "dangle", "daze", "defame",
        "devour", "eavesdrop", "factor", "fantasize", "fax", "fidget", "idolize", "ignite",
        "illuminate", "immobilize", "impersonate", "implant", "jolt", "jot", "kidnap", "lash",
        "launder", "magnify", "oblige", "query", "ramble", "forge", "dismantle", "eradicate",
        "extinguish", "knot", "disarm", "addict", "detest", "loathe", "resent", "grieve",
        "prosper", "prosecute", "doze", "flex", "clench", "grit", "peer", "savour",
        "smack", "spank", "stamp", "stomp", "trample", "trek", "hobble", "wean",
        "sleepwalk", "feast", "gnaw", "gobble", "slurp", "guzzle", "inhabit", "evict",
        "refurbish", "stash", "latch", "creak", "squeak", "cartwheel", "mingle", "treasure",
        "console", "rip", "fray", "recuperate", "relapse", "overdose", "cuddle", "snuggle",
        "prod", "nudge", "tumble", "perspire", "ferment", "refrigerate", "scour", "peg",
        "starch", "scorch", "singe", "lisp", "dwell", "pave", "chatter", "research",
        "chomp", "nestle", "thump", "raid", "loot", "haggle", "auction", "twirl",
        "squirm", "rumble", "crackle", "chime", "rustle", "clatter", "clang", "thud",
        "flap", "slither", "coo", "quack", "bleat", "neigh", "moo", "oink",
        "throb", "enrol", "drench", "puff", "gauge", "snare", "ambush", "strangle",
        "suffocate", "spade", "hoe", "lever", "wrench", "staple", "clamp", "clasp",
        "summon", "opt", "rot", "evaporate", "mill", "forage", "photocopy", "shear",
        "practise", "freelance", "mentor", "stall", "twinkle", "gust", "pounce", "google",
        "snowboard", "disembark", "annotate", "paraphrase", "expel", "suspend", "detain", "network",
        "shoplift", "hitchhike", "jaywalk", "hibernate", "podcast", "checkmate", "splurge", "carpool",
        "rideshare", "tailgate", "valet", "irrigate", "plagiarize", "pickpocket", "miscarry", "menstruate",
        "urinate", "reprimand", "darn", "curtsy", "enamel", "frizz", "husk", "squash",
        "sponge", "hedge", "fan", "curb", "package", "bike", "trail", "pool",
        "net", "screen", "spark", "hinge", "pivot", "loaf", "term", "drone",
        "riddle",
            "stack", "quarrel", "escort", "sunbathe", "haul", "headbutt", "fart", "intern",
        "apprentice", "diverge", "alight", "plow", "mulch", "graft", "mate", "roost",
        "whine", "whimper", "homeschool", "carjack", "trespass", "vandalize", "litter",
        "upcycle", "dredge", "tarmac", "gravel", "asphalt", "lacquer", "buff", "shuck",
        "distill", "bartend", "usher", "chauffeur", "chaperone", "reimburse", "repeal", "imprison",
        "deport", "exile", "shun", "plunder", "blockade", "retrieve", "orbit", "lurk",
        "snoop", "wiretap", "pinpoint", "mail", "courier", "chitchat", "resuscitate", "amble",
        "sear", "infuse", "curdle", "churn", "fumigate", "exterminate", "inoculate", "amputate",
        "sedate", "cremate", "wail", "decompress", "hallucinate", "fool", "swindle", "defraud",
        "embezzle", "peddle", "wholesale", "overhaul", "flunk", "ace", "downgrade", "revitalize",
        "bulldoze", "excavate", "fell", "rap", "rhyme", "solo", "audition", "gig",
        "loop", "serenade", "carol", "repent", "elope", "woo", "swaddle", "downsize",
        "freeload", "skive", "jackknife", "sideswipe", "crease", "crumple", "rumple", "muddle",
        "smooch", "nuzzle", "beckon", "stoop", "empathize", "jeer", "heckle", "groove",
        "boogie", "twerk", "sleet", "submerge", "crinkle", "pleat", "felt", "perm",
        "crimp", "plait", "dreadlock", "bob", "rebuff", "untangle", "unravel", "tingle",
        "quiver", "shudder", "twitch", "jerk", "wince", "scowl", "bulge", "gag",
        "drool", "scab", "clot", "rust", "germinate", "incubate", "molt", "arbitrate",
        "parole", "extradite", "besiege", "freight", "lug", "canter", "saunter", "percolate",
        "gawk", "gape", "ogle", "peruse", "pirouette", "precipitate", "inundate", "parch",
        "speckle", "fleck", "pulsate", "prickle", "convulse", "spasm", "grimace", "retch",
        "slobber", "convalesce", "regress", "decompose", "vaporize", "oxidize", "corrode", "tarnish",
        "abrade", "picket", "shuttle", "streak", "sieve", "quarry", "upskill", "childmind",
        "ladle", "spellcheck", "crosscheck", "coparent", "cohost",
        "coauthor", "cosign", "cofound", "flatshare", "panfry",
        "jobhunt", "iceskate", "rollerskate", "waterski", "jetski",
        "wakeboard", "kiteboard", "paddleboard", "bodyboard", "skimboard", "sandboard", "longboard", "snowshoe",
        "manicure", "splint", "cuff", "shield", "sandpaper", "chisel", "gouge", "rivet",
        "tack", "twine", "shackle", "winch", "wedge", "crank", "jab", "nickel",
        "combat", "position", "range", "stage", "style", "sum", "tone", "poll",
        "scheme",
            "photobomb", "annihilate", "convene", "emanate", "glisten", "jostle", "parse", "reel",
        "slump", "thwart", "crowdsource", "annul", "converge", "emancipate", "gloat", "jumble",
        "refract", "slur", "tinge", "crowdfund", "anoint", "corroborate", "embellish", "gloom",
        "jut", "partition", "refute", "slush", "tinker", "telecommute", "antagonize", "covet",
        "embody", "glorify", "juxtapose", "patent", "regurgitate", "smear", "tint", "backstab",
        "appall", "crave", "emulate", "gloss", "kowtow", "patronize", "reign", "smirk",
        "titillate", "badmouth", "appraise", "cripple", "encamp", "gnash", "lament", "pelt",
        "reinstate", "titrate", "apprehend", "critique", "encapsulate", "goad", "lampoon",
        "perforate", "reiterate", "smolder", "titter", "flowchart", "ascertain", "crucify", "encode",
        "goof", "languish", "perk", "rejoice", "smother", "toddle", "storyboard", "ascribe",
        "cue", "encompass", "grope", "lapse", "permeate", "rekindle", "smudge", "toggle",
        "prototype", "assail", "cull", "encroach", "grouch", "lather", "perpetrate", "relegate",
        "snag", "toil", "wireframe", "assault", "culminate", "encumber", "grudge", "leash",
        "perpetuate", "relinquish", "snarl", "topple", "squander", "assimilate", "curtail", "endanger",
        "grunt", "levitate", "perplex", "remedy", "sneer", "torment", "lag", "assort",
        "dabble", "endeavor", "guffaw", "levy", "persecute", "remit", "snicker", "torpedo",
        "glitch", "astonish", "daunt", "endow", "gurgle", "liaise", "persevere", "remonstrate",
        "snigger", "torture", "astound", "deaden", "engender", "gush", "liken", "pertain",
        "rendezvous", "snip", "totter", "attain", "decimate", "engrave", "gyrate", "liquidate",
        "perturb", "renounce", "snivel", "tout", "attest", "decipher", "engross", "habituate",
        "litigate", "pervade", "repel", "snog", "traipse", "dox", "augment", "decree",
        "engulf", "hamper", "loiter", "pest", "replenish", "snub", "transfigure", "phish",
        "authenticate", "deduct", "enlighten", "harpoon", "loll", "pester", "reproach", "snuff",
        "transfuse", "spoof", "backslide", "deem", "enliven", "harrow", "loom", "petrify",
        "repudiate", "snuffle", "transgress", "sext", "bale", "deface", "ennoble", "hash",
        "lop", "piggyback", "repute", "soar", "transmute", "hashtag", "balk", "default",
        "enrage", "hearken", "lubricate", "pillage", "rescind", "stymie", "transpire", "airbrush",
        "barge", "defer", "ensconce", "hearten", "lull", "ping", "resurrect", "sojourn",
        "bask", "defile", "enshrine", "heave", "lumber", "pique", "retaliate",
        "solicit", "transpose", "microblog", "bawl", "deflect", "enslave", "hector", "lurch",
        "plague", "retard", "sop", "traumatize", "hitch", "bead", "deform", "ensnare",
        "herald", "lure", "plod", "retract", "span", "traverse", "degrade",
        "ensue", "herd", "luxuriate", "plop", "revamp", "spawn", "trench",
        "beguile", "dehydrate", "entail", "hew", "lynch", "plummet", "revel", "speck",
        "trickle", "belie", "deign", "entangle", "hoax", "madden", "pluralize",
        "revenge", "spew", "trifle", "belittle", "deify", "enthrall", "hoist",
        "maim", "poise", "revert", "splatter", "triumph", "bemuse", "delineate",
        "entice", "hone", "malign", "portray", "revoke", "splay", "troop", "purge",
        "bequeath", "delve", "entitle", "hound", "mandate", "postulate", "revolt", "splice",
        "trounce", "drywall", "berate", "demarcate", "entomb", "huddle", "maneuver", "posture",
        "ridicule", "spook", "trump", "shingle", "bereave", "demean", "entrap", "hump",
        "mangle", "prank", "rig", "spool", "truncate", "solder", "demoralize", "entreat",
        "hunch", "manifest", "preclude", "rile", "spout", "tweak", "tote", "gel",
        "rasp", "scaffold",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها — منتظمة
        "circumcise", "ordain", "consecrate", "absolve", "proselytize", "evangelize", "exorcise", "excommunicate",
        "canonize", "christen", "recite", "abstain", "tithe", "atone", "redeem", "sanctify",
        "exalt", "venerate", "blaspheme", "intercede", "prostrate", "crusade", "martyr", "prophesy",
        "desecrate",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب — منتظمة
        "clone", "commence", "confer", "conform", "conserve", "constitute", "discern", "dispatch",
        "disperse", "distance", "doom", "entrust", "esteem", "exert", "feign", "flock",
        "forfeit", "fortify", "harness", "heed", "hurl", "hustle", "immerse", "impair",
        "impart", "impede", "implicate", "imprint", "incite", "incline", "indulge", "infringe",
        "ingest", "inhibit", "instigate", "insulate", "interchange", "interrogate", "intervene", "intrude",
        "inventory", "invoke", "jest", "jingle", "kindle", "leer", "mitigate", "bewilder",
        "bridle", "clothe", "compound", "conspire", "elongate", "elucidate", "enumerate", "envelop",
        "exude", "fatten", "flaunt", "gleam", "grapple", "impoverish", "incinerate", "interject",
        "irradiate", "jettison", "marshal", "marvel", "merit",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة — منتظمة
        "constrain", "presume", "prevail", "proclaim", "procure", "profess", "ratify", "rectify",
        "restrain", "retreat", "sanction", "speculate", "stipulate", "subdue", "supplement", "surpass",
        "vacate", "vindicate", "waive", "warrant", "wield", "moor", "muster", "oppress",
        "oscillate", "petition", "preside", "probe", "rage", "ransack", "recollect", "reverberate",
        "ripple", "rouse", "scorn", "scout", "secede", "sever", "shimmer", "slant",
        "sneak", "stifle", "subsist", "tally", "tamper", "tangle", "thrash", "thrill",
        "accentuate", "accrue", "adjudicate", "admonish", "adorn", "affiliate", "afflict", "aggregate",
        "alienate", "alleviate", "allure", "amalgamate", "amass", "ameliorate", "annex", "apportion",
        "arraign", "assuage", "barrage", "barter", "befriend", "bestow", "bias", "bicker",
        "bisect", "blaze", "bolster", "boom", "broach", "brood", "buck", "cajole",
        "unmute", "unfollow", "tether", "autocorrect", "cache", "configure",
        "kill", "record", "believe", "desire", "favour", "remark", "value", "reason",
        "publish", "gather", "sew", "sow", "light", "wake", "broadcast", "kneel",
        "hang", "shine", "strive", "weave",
        // المنتظمة من الأفعال المضافة، وqualify/can/dry/object لماضي ed.
        "interface", "demo", "unfriend", "unblock", "resize", "backspace", "indent", "cruise",
        "organise", "reheat", "recharge", "qualify", "can", "dry", "object",

    ) }

    // ------------------------------------------------------------
    // Verbs taking re- prefix
    // أفعال تقبل سابقة الإعادة re وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // أفعال تقبل re الإعادة وتُستخدم بها.
    private val reVerbs: Set<String> by lazy { setOf(
        "write", "read", "build", "do", "make", "take", "use", "play",
        "open", "start", "check", "consider", "enter", "join", "name", "place",
        "print", "sell", "send", "set", "think", "turn", "visit", "cover",
        "create", "design", "elect", "form", "gain", "install", "invent", "pay",
        "produce", "record", "tell", "try", "unite", "view", "arrange", "attach",
        "connect", "decorate", "discover", "examine", "paint", "tie", "train", "bind",
        "cast", "freeze", "weave", "wind", "activate", "allocate", "assemble", "assess",
        "book", "capture", "code", "compose", "construct", "define", "deploy", "distribute",
        "establish", "evaluate", "fill", "finance", "focus", "fund", "generate", "hire",
        "interpret", "issue", "launch", "locate", "mix", "negotiate", "organize", "process",
        "schedule", "shape", "trace", "weigh", "type", "map", "house", "plant",
        "pack", "wrap", "seat", "wire", "test", "boot", "draft", "label",
        "model", "price", "affirm", "align", "analyze",
        "animate", "assert", "awaken", "baptize",
        "bid", "blog", "bond", "brand", 
        "calibrate", "catalog", "dye", "embark", "emerge",
        "enact", "enroll", 
        "found", "frame", "grind", 
        "license", "log", 
        "pitch", "post", "queue", "scan",
        "submit", "target", 
        "circulate", "cycle", "phrase",
        "surface", "zone", 
        "subscribe", "list", "seal", "stream", 
        "fuel", "vaccinate", "rank", "stock", "tune", "acquaint", "index",
        "populate", "grade", "format", "mortgage", "tweet", "shuffle",
        "enlist",
        "watch", "wash", "fix", "plan", "drive", "teach", "learn", "close",
        "adapt", "address", "adopt", "appeal", "appoint", "approve", "arrest", "assign",
        "assume", "attempt", "boil", "edit", "hide", "release", "identify", "program",
        "listen", "ask", "answer", "look", "finish", "change", "move", "show",
        "hear", "meet", "say", "win", "catch", "buy", "find", "follow",
        "add", "offer", "raise", "pass", "report", "return", "explain", "develop",
        "break", "hit", "eat", "draw", "throw", "push", "save", "perform",
        "pick", "argue", "arrive", "laugh", "fight", "describe", "share", "sing",
        "deliver", "protect", "damage", "cross", "attack", "confirm", "invite", "repeat",
        "shake", "escape", "warn", "divide", "apply", "count", "measure", "clean",
        "cook", "publish", "employ", "instruct", "insure", "interview", "investigate", "monitor",
        "operate", "photograph", "polish", "propose", "purchase", "recommend", "recruit", "regulate",
        "render", "represent", "reserve", "restore", "revise", "select", "settle", "solve",
        "summarize", "tighten", "translate", "unlock", "upgrade", "upload", "verify",

    ) }

    // ------------------------------------------------------------
    // Verbs taking -able suffix
    // أفعال تقبل لاحقة القابلية able وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // أفعال تقبل able القابلية وتُستخدم بها.
    private val ableVerbs: Set<String> by lazy { setOf(
        "read", "write", "use", "love", "move", "accept", "avoid", "believe",
        "change", "compare", "consider", "control", "count", "depend", "desire", "enjoy",
        "notice", "prevent", "rely", "remark", "remove", "replace", "respect", "value",
        "wash", "work", "manage", "measure", "reason", "suit", "touch", "adapt",
        "afford", "assign", "break", "check", "choose", "clean", "clear", "collect",
        "complete", "connect", "correct", "drive", "fix", "avail", "comfort", "adore",
        "market", "tax", "rent", "book", "drink", "click",
        "scroll", "browse", "alter", "amend", "analyze", "archive", "attribute",
        "bail", "blend", 
        "cash", "condemn", 
        "endure", "envy", "forward", 
        "inflate", "license", "lick", "manipulate", "pardon", "patch", "peel",
        "penetrate", "perceive", "post", "prove", "quote", "recall", "refer", 
        "rotate", "tame", "target", "tilt", "tow", "veto", "weld",
        "conceive", "deflate", "quantify", "microwave",
        "resume", "seal", "spray", "steam", "steer", "stream", "surf", "flush",
        "mount", "skate", "track", "transfer", "tune", "undo", "dilute", "dissolve",
        "index", "perish", "substitute", "disagree", "hack", "binge", "compost", "transplant",
        "inhabit", "rip", "ferment", "summon", "photocopy", 
        
            "stack", 
        "reimburse", "deport", "retrieve", 
        "mail", "infuse", "decompress",
        
        "submerge",
        "unravel", 
        "arbitrate", "extradite", "lug", 
        
        "decompose", "vaporize", "oxidize", 
        
        
        
        
        
            
        "attain",
        "play", "watch", "live", "stop", "visit", "finish", "show", "set",
        "pay", "sell", "send", "build", "win", "catch", "buy", "find",
        "follow", "create", "allow", "add", "spend", "reach", "kill", "raise",
        "pass", "report", "decide", "pull", "return", "explain", "develop", "receive",
        "agree", "support", "hit", "eat", "draw", "place", "throw", "forget",
        "join", "suffer", "push", "pick", "wear", "argue", "laugh", "imagine",
        "describe", "search", "share", "sing", "deliver", "protect", "damage", "cross",
        "mention", "attack", "claim", "hide", "repair", "improve", "release", "repeat",
        "shake", "survive", "escape", "discover", "divide", "identify", "name", "print",
        "turn", "design", "elect", "form", "install", "record", "view", "predict",
        "paint", "cook", "farm", "hunt", "publish", "train", "achieve", "address",
        "admire", "adopt", "advise", "appeal", "appreciate", "approach", "approve", "attach",
        "blame", "block", "breathe", "calculate", "cancel", "charge", "chew", "chop",
        "climb", "commit", "communicate", "contain", "copy", "crush", "cure", "debate",
        "deny", "detect", "dial", "discuss", "display", "drag", "wipe", "zip",
        "zoom", "edit", "employ", "excite", "expand", "bear", "beat", "bend",
        "breed", "fly", "forgive", "freeze", "lend", "ride", "shrink", "spread",
        "steal", "tear", "sink", "sleep", "bet", "dig", "spin", "split",
        "program", "reduce", "admit", "arrest", "assume", "cheat", "compete", "delay",
        "educate", "entertain", "understand", "suggest", "produce", "introduce", "save", "recognize",
        "examine", "prefer",

    ) }

    // ------------------------------------------------------------
    // Verbs taking agent -er suffix
    // أفعال اسم فاعلها بلاحقة er ويُستخدم فعلاً.
    // ------------------------------------------------------------
    // أفعال اسم فاعلها بـ er ويُستخدم.
    private val agentErVerbs: Set<String> by lazy { setOf(
        "teach", "write", "drive", "dance", "run", "swim", "read", "learn",
        "speak", "listen", "talk", "call", "help", "work", "play", "sing",
        "build", "lead", "manage", "own", "paint", "print", "report", "sell",
        "send", "serve", "support", "travel", "visit", "wait", "win", "buy",
        "catch", "clean", "cook", "draw", "farm", "fight", "follow", "hunt",
        "keep", "kill", "make", "produce", "protect", "publish", "record", "repair",
        "save", "search", "start", "stop", "take", "think", "train", "use",
        "watch", "wear", "bake", "camp", "carry", "climb", "copy",
        "design", "develop", "discover", "dress", "examine", "perform", "spend", "walk",
        "wash", "mark", "charm", "comfort", "pray", "wander", "bank", "garden",
        "box", "ski", "trade", "vote", "joke", "whisper", "drum", "present",
        "review", "rescue", "sign", "strike", "supply", "taste", "test", "shop",
        "hate", "drink", "quit", "dig", "text", "click", "browse", "abuse",
        "analyze", "archive", "babysit", "baptize", "bat", "bathe", "batter", "betray",
        "bid", "blend", "blog", "blot", "bluff", "bomb", "brew", "bribe",
        "bust", "buzz", "campaign", "carve", "catalog", "cater", "chant", "chill",
        "clip", "collide", "commute", "conceal", "contend", "dampen", "dine", "dip",
        "dump", "dust", "dye", "emit", "enchant", "endorse", "evade", "fasten",
        "fertilize", "flatter", "forecast", "forward", "found", "frame", "gamble", "glide",
        "grind", "grip", "harass", "howl", "improvise", "induce", "invade", "jail",
        "jam", "knit", "lecture", "loan", "log", "lounge", "nurture", "paddle",
        "peel", "pitch", "plunge", "pop", "pose", "post", "preach", "refer",
        "roast", "scan", "skip", "sniff", "spin", "split", "spoil", "submit",
        "tackle", "tag", "tame", "tease", "toast", "trim", "weld", "sweeten",
        "avenge", "condense", "diffuse", "quantify", "reap", "revolve",
        "synthesize", "stiffen", "whiten", "freshen", "compute", "quiz", "tile", "mug",
        "backpack", "plaster", "flag", "saddle", "tank", "gut", "pan",
        "purse", "dice", "silence", "subscribe", "score", "scrub", "seal", "shave",
        "slice", "snore", "spray", "steam", "stream", "suck", "surf", "grill",
        "scrape", "groom", "row", "stalk", "bang", "blast", "brag", "choke",
        "dash", "debug", "decode", "fiddle", "flip",
        "hike", "hop", "jog", "juggle", "pace", "patrol", 
        "puzzle", "rally", "relieve", "riot", "sample", "scoop", "shred", "skate",
        "slash", "smuggle", "soften", "sparkle", "sprinkle", "stock", "straighten", "strain",
        "stroll", "tan", "tape", "tattoo", "thicken", "tick", "track", "tune",
        "wade", "worship", "zap", "overeat", "overthink", "uninstall", "sharpen",
        "discount", "experiment", "divert", "fumble", "hijack", "hoard", "index", "inhale",
        "mourn", "mow", "optimize", "pierce", "seduce", "slaughter", "stem", "thrust",
        "transmit", "sprint", "squat", "grade", "stutter", "poach", "hack", "spam",
        "scam", "livestream", "vlog", "tweet", "dodge", "hurdle", "vault", "rave",
        "daydream", "fence", "underperform", "outbid", "transcribe", "multitask", "profile",
        "trek", "sleepwalk", "gobble", "guzzle", "refurbish", "console", "rip", "cuddle",
        "snuggle", "dwell", "pave", "research", "raid", "loot", "haggle", "rustle",
        "flap", "enrol", "strangle", "summon", "mill", "forage", "photocopy", "proofread",
        "shear", "freelance", "snowboard", "network", "shoplift", "hitchhike", "jaywalk", "podcast",
        "troubleshoot", "carpool", "tailgate", "husk", "chatter", "mingle",
            "stack", "sunbathe", "haul", "plow", "mulch", "graft", "homeschool", "housesit",
        "petsit", "sightsee", "carjack", "trespass", "upcycle", "dredge", "buff",
        "shuck", "distill", "bartend", "plunder", "retrieve", "lurk", "snoop", "wiretap",
        "mail", "fumigate", "exterminate", "swindle",
        "embezzle", "peddle", "wholesale", "bulldoze",
        "excavate", "fell", "rap", "rhyme", "loop", "serenade", "carol",
        "freeload", "skive", "joyride", 
        "heckle", 
        "germinate", "incubate", "arbitrate", "besiege",
        "freight", "percolate", "gawk", 
        "pulsate", "regress",
        "decompose", "vaporize", "oxidize", "picket", "streak", 
        "quarry", "dogsit", "catsit", "childmind", 
        "spellcheck", "cosleep", "cosign", "cofound",
        "ghostwrite", "jobhunt",
        "iceskate", "rollerskate", "waterski", "jetski", "wakeboard", "kiteboard", "paddleboard", "bodyboard",
        "skimboard", "sandboard", "longboard", "snowshoe",
            "photobomb", "crowdfund", "telecommute", "storyboard", 
        "phish", "spoof", "sext", "airbrush",
        "drywall",
        "solder", "object",
        "fix", "open", "close", "answer", "like", "give", "find", "provide",
        "pass", "decide", "return", "explain", "break", "receive", "hit", "eat",
        "choose", "throw", "prepare", "join", "suffer", "announce", "push", "worry",
        "pick", "argue", "share", "reduce", "deliver", "attack", "hide", "improve",
        "handle", "invite", "repeat", "shake", "pretend", "connect", "complain", "divide",
        "identify", "gain", "install", "view", "count", "measure", "achieve", "admire",
        "adopt", "advise", "approve", "arrange", "attach", "blame", "block", "boil",
        "borrow", "bounce", "breathe", "cancel", "challenge", "charge", "chase", "cheat",
        "chop", "command", "comment", "commit", "complete", "contain", "correct", "crack",
        "crash", "crush", "debate", "destroy", "wipe", "wrestle", "zip", "drift",
        "drill", "earn", "employ", "enable", "engage", "enhance", "entertain", "expand",
        "bear", "beat", "bend", "bind", "bite", "blow", "breed", "broadcast",
        "cast", "creep", "feed", "fly", "forgive", "freeze", "hang", "hold",
        "lay", "lend", "ride", "ring", "sew", "shoot", "slide", "sow",
        "spread", "sweep", "swing", "weave", "wind", "deal", "light", "rise",
        "sink", "stick", "sleep", "shut", "wring", "program", "cross", "refuse",
        "address", "implement", "inform", "insure", "interview", "manufacture", "murder", "organize",
        "persuade", "photograph", "polish", "pollute", "preserve", "promote", "propose", "purchase",
        "pursue", "recommend", "recruit", "reflect", "reform", "reject", "remind", "render",
        "resist", "resolve", "respond", "restore", "retain", "revise", "satisfy", "schedule",
        "settle", "shape", "shift", "solve", "specify", "summarize", "sustain", "tighten",
        "trace", "transform", "upgrade", "upload", "verify", "weigh", "yield", "recognize",
        "create", "educate", "edit", "govern", "illustrate", "imitate", "instruct", "investigate",
        "operate", "possess", "practice", "regulate", "restrict", "select", "separate", "tolerate",
        "translate", "calculate", "communicate", "compete", "detect", "beg",
        // ثغرات er: lover/believer/consumer.
        "love", "believe", "consume",

    ) }

    // ------------------------------------------------------------
    // SECTION 2: COUNTABLE NOUNS
    // قسم الأسماء المعدودة: للجمع والملكية فقط، وغير المعدود وغير منتظم الجمع خارجها.
    // ------------------------------------------------------------
    // ===== قسم الأسماء المعدودة =====
    // للجمع والملكية فقط؛ ما يصلح فعلاً بنفس اللفظ نُقل إلى الأفعال.
    // غير المعدود وغير المنتظم الجمع خارجها.
    private val countableNouns: List<String> by lazy { listOf(
        "life", "job", "kind", "brain", "breath", "chief", "current", "debt",
        "duty", "effort", "error", "event", "expert", "female", "future", "hat",
        "heart", "joy", "junior", "middle", "moral", "native", "patient", "plain",
        "representative", "resident", "secret", "skill", "speech", "standard", "success", "sweet",
        "thought", "uniform", "accident", "actor", "actress", "adult", "adventure", "affair",
        "afternoon", "agent", "agreement", "album", "ankle", "anniversary", "apartment", "appointment",
        "army", "arrangement", "arrow", "article", "artist", "aspect", "assistant", "athlete",
        "attitude", "audience", "autumn", "year", "day", "way", "thing", "world",
        "family", "student", "country", "problem", "week", "government", "night", "area",
        "story", "fact", "month", "business", "hour", "member", "car", "city",
        "community", "idea", "office", "door", "morning", "girl", "boy", "moment",
        "policy", "nation", "college", "death", "development", "role", "son", "relationship",
        "town", "road", "technology", "sister", "hospital", "language", "song", "example",
        "evening", "choice", "opportunity", "failure", "opinion", "belief", "emotion", "character",
        "university", "dollar", "victory", "crime", "marriage", "goal", "memory", "soul",
        "daughter", "brother", "uncle", "aunt", "customer", "enemy", "employee", "king",
        "president", "God", "grandmother", "grandfather", "lady", "animal", "cat", "elephant",
        "island", "mountain", "river", "lake", "sea", "ocean", "village", "kitchen",
        "bathroom", "bedroom", "hotel", "restaurant", "airport", "library", "church", "window",
        "street", "magazine", "website", "photo", "ear", "apple", "banana", "orange",
        "lemon", "meal", "dinner", "vegetable", "desk", "lamp", "engine", "newspaper",
        "shirt", "jacket", "glove", "society", "religion", "science", "lesson", "exam",
        "theory", "flight", "temperature", "length", "height", "width", "treatment", "injury",
        "material", "quality", "quantity", "authority", "spring", "dictionary", "basket", "bean",
        "blade", "bullet", "camera", "candle", "canvas", "capital", "chest", "cigarette",
        "citizen", "client", "colleague", "column", "comedy", "component", "concept", "concert",
        "conference", "congress", "context", "cookie", "council", "county", "cousin", "critic",
        "decade", "degree", "department", "deputy", "device", "diamond", "disease", "domain",
        "dove", "dozen", "drama", "element", "elevator", "elite", "envelope", "sleeve",
        "art", "defence", "law", "company", "system", "scientist", "sky", "path",
        "century", "episode", "cell", "chapter", "word", "mother", "father", "bone",
        "fruit", "joint", "mouth", "purpose", "spoon", "weight", "journey", "school",
        "case", "room", "game", "minute", "body", "war", "effect", "image",
        "dog", "letter", "birth", "resource", "spirit", "sex", "husband", "neighbour",
        "guest", "queen", "lawyer", "bird", "horse", "chicken", "monkey", "rabbit",
        "roof", "sun", "moon", "forest", "nose", "tongue", "neck", "finger",
        "leg", "knee", "beard", "egg", "cake", "breakfast", "bed", "cup",
        "glass", "plate", "machine", "plane", "truck", "shoe", "sock", "collar",
        "culture", "course", "sport", "ball", "gift", "fate", "clue", "tool",
        "noise", "bell", "berry", "brick", "calendar", "carpet", "castle", "clerk",
        "couch", "crew", "curtain", "diagram", "dialogue", "dimension", "doll", "sorrow",
        "lot", "industry", "nature", "officer", "product", "director", "situation", "republic",
        "movie", "prince", "princess", "mayor", "governor", "senator", "pupil", "professor",
        "secretary", "tourist", "passenger", "stranger", "victim", "prisoner", "detective", "jury",
        "prison", "punishment", "weapon", "gun", "danger", "sympathy", "anxiety", "pleasure",
        "tradition", "custom", "habit", "population", "economy", "environment", "climate", "energy",
        "protein", "vitamin", "mineral", "earthquake", "valley", "hill", "grape", "strawberry",
        "cherry", "onion", "carrot", "lamb", "sauce", "salad", "pizza", "recipe",
        "ingredient", "menu", "vision", "nightmare", "rhythm", "poem", "novel", "theatre",
        "festival", "scene", "musician", "editor", "visitor", "passport", "vehicle", "forehead",
        "cheek", "chin", "lip", "jaw", "throat", "eyebrow", "waist", "hip",
        "heel", "palm", "thumb", "muscle", "nerve", "vein", "lung", "liver",
        "kidney", "skull", "toe", "fever", "virus", "allergy", "symptom", "vaccine",
        "surgery", "therapy", "clinic", "pharmacy", "dentist", "surgeon", "physician", "pill",
        "headache", "strength", "friendship", "membership", "stair", "sofa", "scandal", "oven",
        "fridge", "television", "sector", "laptop", "scope", "keyboard", "battery", "towel",
        "toothbrush", "necklace", "pattern", "stadium", "gym", "medal", "birthday", "wedding",
        "funeral", "ceremony", "parliament", "democracy", "kingdom", "empire", "session", "tension",
        "mood", "goat", "pig", "lion", "tiger", "fox", "rat", "frog",
        "turtle", "shark", "whale", "dolphin", "penguin", "owl", "eagle", "butterfly",
        "bee", "ant", "spider", "mosquito", "insect", "monster", "angel", "devil",
        "planet", "rainbow", "alphabet", "vocabulary", "certificate", "percentage", "achievement", "advantage",
        "advertisement", "argument", "candidate", "category", "dad", "mum", "guy", "item",
        "method", "period", "region", "section", "status", "task", "title", "topic",
        "union", "unit", "version", "volume", "zoo", "hall", "hole", "gate",
        "fee", "loss", "manner", "museum", "occasion", "option", "origin", "outcome",
        "panel", "passion", "penny", "piano", "portion", "principle", "priority", "procedure",
        "profession", "property", "reaction", "recovery", "seminar", "remainder", "replacement", "reputation",
        "requirement", "response", "revenue", "revolution", "rose", "routine", "salary", "sale",
        "fright", "insight", "talent", "pond", "shore", "frost", "tide", "fantasy",
        "melody", "tragedy", "statue", "monument", "witch", "fairy", "dragon", "terrace",
        "jug", "tray", "kite", "flute", "socket", "tram", "meadow", "canal",
        "lyric", "sculpture", "souvenir", "wizard", "zombie", "electrician", "artery", "eyelid",
        "nostril", "shin", "buttock", "skeleton", "crutch", "fibre", "scent", "odour",
        "seam", "Bible", "globe", "structure", "technique", "shade", "string", "convention",
        "exception", "colony", "craze", "symbol", "wife", "piece", "bit", "second",
        "quarter", "gap", "depth", "district", "suburb", "territory", "cinema", "mosque",
        "temple", "supermarket", "mall", "playground", "cereal", "noodle", "sandwich", "biscuit",
        "tomato", "potato", "pepper", "cucumber", "cabbage", "peach", "pear", "melon",
        "pineapple", "mango", "coconut", "avocado", "pea", "cow", "wolf", "knife",
        "leaf", "volcano", "hero", "teenager", "toddler", "infant", "girlfriend", "boyfriend",
        "nephew", "niece", "grandson", "granddaughter", "twin", "bride", "widow", "orphan",
        "ancestor", "immigrant", "refugee", "foreigner", "sir", "madam", "fellow",
        "companion", "roommate", "classmate", "teammate", "opponent", "spectator", "goalkeeper", "midfielder",
        "league", "trophy", "breast", "thigh", "rib", "wrist", "fist", "eyelash",
        "moustache", "sole", "spine", "organ", "gene", "atom", "tablet", "ambulance",
        "wheelchair", "appetite", "calorie", "ceiling", "basement", "pillow", "sheet", "wallet",
        "suitcase", "umbrella", "guitar", "smartphone", "motor", "tyre", "van", "mystery",
        "proof", "horror", "terror", "architect", "mechanic", "carpenter", "chef", "waitress",
        "cashier", "priest", "saint", "poet", "bucket", "stove", "toilet", "cottage",
        "palace", "tent", "cathedral", "warehouse", "factory", "feather", "horn", "trunk",
        "stomachache", "toothache", "backache", "cent", "era", "essay", "expense", "fabric",
        "fortune", "gallery", "genius", "hobby", "horizon", "hurricane", "incident", "instrument",
        "journal", "ladder", "lane", "legend", "lens", "lid", "limb", "luxury",
        "maid", "mammal", "margin", "metre", "midnight", "miracle", "mission", "mode",
        "myth", "navy", "norm", "notion", "obstacle", "olive", "opera",
        "penalty", "pie", "platform", "portrait", "prejudice", "prospect", "province", "pudding",
        "pyramid", "rail", "ratio", "ray", "realm", "receipt", "rectangle", "refuge",
        "ribbon", "ridge", "robe", "robot", "rod", "rumour", "satellite", "sausage",
        "segment", "senate", "sequence", "servant", "shaft", "shot", "sibling", "sphere",
        "spouse", "squad", "steak", "stool", "strategy", "studio", "suicide", "suite",
        "summit", "sweater", "sword", "tale", "telescope", "tenant", "theft", "thorn",
        "thousand", "throne", "tissue", "today", "tomb", "tomorrow", "tornado", "tortoise",
        "trait", "treaty", "tribe", "turkey", "verb", "verdict", "vessel", "veteran",
        "vine", "virgin", "visa", "vowel", "warrior", "wig", "yard", "yarn",
        "yesterday", "avenue", "barrel", "bush", "charity", "continent", "core", "cushion",
        "dessert", "diary", "disk", "embassy", "estate", "grocery", "helmet", "herb",
        "household", "jelly", "jewel", "lap", "lawn", "pedestrian", "plum", "nut",
        "paragraph", "notebook", "folder", "password", "username", "corridor", "staircase", "balcony",
        "chimney", "fireplace", "attic", "cupboard", "wardrobe", "mattress", "rug", "perfume",
        "razor", "needle", "handbag", "scarf", "sandal", "slipper", "bracelet", "earring",
        "pearl", "violin", "trumpet", "headphone", "microphone", "bulb", "lorry", "subway",
        "railway", "helicopter", "motorcycle", "pavement", "sidewalk", "pub", "cliff", "jungle",
        "waterfall", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
        "one", "two", "three", "four", "five", "six", "seven", "eight",
        "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen", "twenty", "thirty", "forty", "fifty", "sixty",
        "seventy", "eighty", "ninety", "hundred", "million", "billion", "classroom", "grandma",
        "grandpa", "descendant", "firefighter", "plumber", "politician", "journalist", "photographer", "merchant",
        "scholar", "sailor", "specialist", "lord", "pilot", "belly", "scar", "knuckle",
        "armpit", "eyeball", "gum", "bladder", "intestine", "fingernail", "toenail", "blouse",
        "vest", "apron", "swimsuit", "sneaker", "mitten", "hoodie", "jumper", "bikini",
        "hood", "raincoat", "bra", "crab", "burger", "pancake", "waffle", "candy",
        "soda", "fig", "almond", "walnut", "peanut", "chestnut", "raisin", "raspberry",
        "blueberry", "blackberry", "watermelon", "lime", "kiwi", "cauliflower", "pumpkin", "chilli",
        "milkshake", "smoothie", "curry", "kebab", "beverage", "snake", "crocodile", "giraffe",
        "zebra", "kangaroo", "panda", "camel", "donkey", "hen", "rooster", "pigeon",
        "sparrow", "crow", "kitten", "puppy", "octopus", "snail", "worm", "squirrel",
        "hamster", "gorilla", "koala", "swan", "pony", "bull", "bug", "lobster",
        "radio", "telephone", "mirror", "armchair", "bookcase", "cabinet", "kettle", "torch",
        "hallway", "porch", "patio", "lobby", "villa", "mansion", "hut", "cabin",
        "barn", "workshop", "duvet", "quilt", "saucepan", "tin", "packet", "carton",
        "pot", "thread", "rope", "cord", "lipstick", "broom", "dustbin", "bin",
        "napkin", "chopstick", "teaspoon", "tablespoon", "bath", "bathtub", "textbook", "ruler",
        "crayon", "diploma", "scholarship", "kindergarten", "timetable", "deadline", "lifetime", "sunrise",
        "sunset", "compass", "roundabout", "bakery", "salon", "motel", "hostel", "port",
        "tunnel", "vacation", "airplane", "neighbourhood", "highway", "lighthouse", "dam", "bay",
        "tulip", "sunflower", "daisy", "oak", "pine", "cactus", "fern", "glacier",
        "pebble", "crystal", "gem", "universe", "galaxy", "atmosphere", "peak", "career",
        "income", "disaster", "emergency", "agenda", "threat", "prize", "bounty", "woe",
        "investment", "disappointment", "apology", "asset", "background", "barrier", "bonus", "boundary",
        "substance", "pension", "destiny", "badge", "band", "basin", "beast", "brow",
        "campus", "catalogue", "cemetery", "chamber", "clause", "club", "committee", "consequence",
        "conversation", "crown", "destination", "dilemma", "dinosaur", "employer", "scalp", "dimple",
        "freckle", "mole", "wart", "pimple", "blister", "fingertip", "kneecap", "navel",
        "nipple", "heartbeat", "migraine", "earache", "ointment", "thermometer", "syringe", "sling",
        "denture", "deodorant", "tampon", "dummy", "nappy", "fringe", "ponytail", "bun",
        "bum", "appendix", "tonsil", "hormone", "germ", "nosebleed", "chemist", "ward",
        "coma", "lentil", "chickpea", "cashew", "hazelnut", "apricot", "tangerine", "grapefruit",
        "pomegranate", "leek", "beetroot", "aubergine", "courgette", "yolk", "omelette", "prawn",
        "oyster", "clam", "squid", "falafel", "dumpling", "pastry", "croissant", "muffin",
        "cupcake", "doughnut", "cola", "espresso", "latte", "cappuccino", "cocktail", "brunch",
        "supper", "bagel", "scone", "baguette", "pitta", "naan", "tortilla", "cheesecake",
        "brownie", "mousse", "tiramisu", "meatball", "refrigerator", "hob", "dishwasher", "pantry",
        "spatula", "teapot", "lunchbox", "thermos", "tablecloth", "dishcloth", "dustpan", "breadboard",
        "platter", "teacup", "beaker", "flask", "serviette", "rucksack", "holdall", "keyring",
        "doorstep", "keyhole", "peephole", "beanbag", "hammock", "pushchair", "pram", "briefcase",
        "driveway", "doorbell", "doorknob", "letterbox", "mailbox", "windowsill", "radiator", "thermostat",
        "lampshade", "chandelier", "ashtray", "bookshelf", "cot", "crib", "bedsheet", "pillowcase",
        "bedspread", "doormat", "vase", "ornament", "hairdryer", "loofah", "flannel", "lawnmower",
        "chainsaw", "axe", "trowel", "hosepipe", "wheelbarrow", "stepmother", "stepfather", "stepsister",
        "stepbrother", "stepdaughter", "stepson", "godmother", "godfather", "fiance", "fiancee", "bridesmaid",
        "flatmate", "housemate", "landlord", "landlady", "coworker", "schoolmate", "nanny", "housekeeper",
        "hairdresser", "barber", "florist", "pharmacist", "vet", "fisherman", "postman", "bartender",
        "barista", "shopkeeper", "salesperson", "receptionist", "librarian", "retiree", "cyclist", "guitarist",
        "pianist", "violinist", "novelist", "nun", "monk", "imam", "rabbi", "bishop",
        "pope", "teen", "competitor", "grandparent", "inspector", "sergeant", "bodyguard", "lifeguard",
        "solicitor", "gymnast", "clown", "magician", "comedian", "soprano", "tenor", "playwright",
        "cartoonist", "cameraman", "janitor", "caretaker", "physiotherapist", "nutritionist", "zookeeper", "shepherd",
        "jockey", "weightlifter", "bodybuilder", "sweatshirt", "cardigan", "fleece", "overcoat", "blazer",
        "miniskirt", "nightdress", "bathrobe", "wetsuit", "beanie", "beret", "shawl", "wellington",
        "loafer", "handkerchief", "wristwatch", "headband", "satin", "nylon", "polyester", "stripe",
        "buttonhole", "shoelace", "turtleneck", "cloak", "necktie", "locket", "bangle", "anklet",
        "stud", "kilt", "sarong", "jumpsuit", "playsuit", "romper", "bodysuit", "leotard",
        "catsuit", "snowsuit", "tracksuit", "garter", "sundress", "nightgown", "pinafore", "lifejacket",
        "armband", "parasol", "sunshade", "windbreak", "semester", "workbook", "worksheet", "whiteboard",
        "blackboard", "stapler", "calculator", "nursery", "preschool", "syllabus", "stairwell", "cafeteria",
        "canteen", "gymnasium", "laboratory", "dormitory", "headteacher", "paramedic", "researcher", "inventor",
        "pencilcase", "notepad", "sketchbook", "transcript", "detergent", "greenhouse", "cellar", "loft",
        "lamppost", "postbox", "kiosk", "cheque", "bookshop", "newsagent", "grocer", "trolley",
        "postcard", "alley", "crosswalk", "junction", "intersection", "motorway", "carpark", "metro",
        "fare", "conductor", "cab", "trailer", "caravan", "motorbike", "scooter", "seatbelt",
        "bonnet", "windscreen", "headlight", "indicator", "departure", "terminal", "runway", "ferry",
        "yacht", "canoe", "kayak", "neighborhood", "plaza", "skyscraper", "arena", "peninsula",
        "iceberg", "escalator", "painkiller", "antibiotic", "campfire", "bonfire", "snorkel", "surfboard",
        "sailboat", "lifeboat", "downpour", "thunderstorm", "blizzard", "drought", "heatwave", "comet",
        "meteor", "breeze", "monsoon", "avalanche", "tsunami", "wildfire", "shrub", "lily",
        "daffodil", "ivy", "pasture", "straw", "papaya", "mule", "piglet", "windmill",
        "chick", "duckling", "robin", "hawk", "ostrich", "peacock", "flamingo", "parrot",
        "seagull", "crane", "woodpecker", "hedgehog", "otter", "raccoon", "buffalo", "llama",
        "hippopotamus", "rhinoceros", "leopard", "cheetah", "jaguar", "hyena", "chimpanzee", "orangutan",
        "jellyfish", "starfish", "seahorse", "slug", "wasp", "caterpillar", "ladybird", "dragonfly",
        "grasshopper", "cricket", "scorpion", "cockroach", "flea", "firefly", "toad", "lizard",
        "chameleon", "python", "cobra", "alligator", "fossil", "cub", "pup", "tadpole",
        "cocoon", "burrow", "den", "hive", "scale", "fin", "beak", "hoof",
        "mane", "willow", "maple", "delta", "marsh", "swamp", "savanna", "rainforest",
        "orchard", "ranch", "lodge", "aquarium", "spa", "circus", "treasurer", "accountant",
        "operator", "hotline", "helpline", "gang", "orchestra", "choir", "chorus", "songwriter",
        "bookseller", "therapist", "counselor", "stopwatch", "millennium", "weekday", "fortnight", "webcam",
        "earphone", "headset", "voicemail", "ringtone", "webpage", "homepage", "app", "inbox",
        "attachment", "icon", "cursor", "touchscreen", "joystick", "tournament", "marathon", "rink",
        "hoop", "racket", "shuttlecock", "domino", "crossword", "sudoku", "jigsaw", "arcade",
        "seesaw", "trampoline", "teddy", "puppet", "costume", "desktop", "stylus", "modem",
        "tripod", "chatbot", "audiobook", "smartwatch", "hourglass", "cartoon", "comic", "ballet",
        "carnival", "referendum", "ballot", "leaflet", "brochure", "statement", "licence", "volleyball",
        "cane", "appetizer", "aroma", "texture", "chunk", "pistachio", "groin",
        "forearm", "collarbone", "ribcage", "pelvis", "backbone", "disc", "foal", "mare",
        "ember", "web", "moth", "beetle", "knob", "syrup", "toothpick", "paintbrush",
        "stepladder", "screwdriver", "daytime", "bedtime", "lunchtime", "trial",
        "hardship", "playroom", "washroom", "sauna", "login", "logout", "checkout", "handstand",
        "timer",
            "hairbrush", "pedicure", "haircut", "hairstyle", "sideburn", "capsule", "stethoscope", "manhole",
        "trashcan", "dumpster", "kennel", "coop", "gulf", "vineyard", "prairie", "bog",
        "cavern", "closet", "crate", "pouch", "toolbox", "schoolbag", "coffeepot", "wok",
        "colander", "clothesline", "mat", "bunkbed", "futon", "trenchcoat", "waistcoat",
        "bowtie", "brooch", "pendant", "cufflink", "cranberry", "gooseberry", "currant", "nectarine",
        "cantaloupe", "honeydew", "passionfruit", "lychee", "yam", "radish", "turnip", "artichoke",
        "springroll", "samosa", "casserole", "quiche", "burrito", "taco", "quesadilla", "enchilada",
        "fajita", "ferret", "panther", "hippo", "rhino", "bison", "stallion", "fawn",
        "spruce", "cedar", "birch", "elm", "beech", "crayfish", "mussel",
        "scallop", "louse", "bedbug", "termite", "hornet", "locust", "tube", "pickup",
        "tricycle", "skateboard", "rollerblade", "raft", "submarine", "aeroplane", "jet", "academy",
        "institute", "safari", "census", "questionnaire", "plaque", "psychologist", "psychiatrist", "counsellor",
        "instructor", "cello", "clarinet", "saxophone", "trombone", "tuba", "bugle", "harmonica",
        "accordion", "banjo", "ukulele", "harp", "tambourine", "cymbal", "gong", "turntable",
        "earbud", "mic", "router", "hub", "gamepad", "netball", "handball", "softball",
        "triathlon", "discus", "javelin", "slalom", "spanner",
        "hacksaw", "handsaw", "pulley", "ramp", "axle", "cog", "piston", "cylinder",
        "valve", "gearbox", "muffler", "alternator", "sparkplug", "ignition", "pullover", "kimono",
        "cape", "poncho", "balaclava", "sweatband", "wristband", "midwife", "optician", "fishmonger",
        "greengrocer", "delicatessen", "bistro", "depot", "coastguard", "courthouse", "hypermarket", "outlet",
        "infirmary", "hospice", "inn", "guesthouse", "campsite", "asylum", "rehab", "chapel",
        "abbey", "monastery", "convent", "synagogue", "masjid", "shrine", "sanctuary", "aisle",
        "nightclub", "disco", "casino", "showroom", "pawnshop", "bookmaker", "amphitheatre",
        "jacuzzi", "tub", "zipline", "racetrack", "circuit", "venue", "pistol", "hairline",
        "goatee", "iris", "eardrum", "earlobe", "palate", "diaphragm", "biceps", "triceps",
        "jawbone", "cheekbone", "breastbone", "tailbone", "hipbone", "shinbone", "thighbone", "windpipe",
        "molar", "fang", "tusk", "antler", "talon", "gill", "antenna",
        "tentacle", "snout", "muzzle", "crest", "udder", "thumbprint", "fingerprint", "footprint",
        "handprint", "pawprint", "birthmark", "callus", "blackhead", "whitehead", "abscess", "cyst",
        "lump", "ulcer", "hernia", "hangover", "fungus", "parasite", "tapeworm", "leech",
        "maggot", "grub", "centipede", "millipede", "tarantula", "ladybug", "beaver", "weasel",
        "lynx", "coyote", "jackal", "hare", "chipmunk", "porcupine", "armadillo", "anteater",
        "sloth", "wombat", "possum", "skunk", "porpoise", "orca", "stingray", "eel",
        "goldfish", "clownfish", "sardine", "anchovy", "mackerel", "trout", "haddock", "halibut",
        "blackbird", "thrush", "finch", "skylark", "wren", "nightingale", "rook", "jay",
        "gull", "fir", "hawthorn", "juniper", "poplar", "mandarin", "clementine", "satsuma",
        "orchid", "jasmine", "hibiscus", "magnolia", "pansy", "bluebell", "snowdrop",
        "dandelion", "peppermint", "rosehip",
        "nettle", "eucalyptus", "aloe", "risotto", "paella", "ramen", "udon",
        "shawarma", "doner", "gyro", "baklava", "nougat", "marzipan", "meringue", "eclair",
        "macaron", "flapjack", "shortbread", "gingerbread", "fruitcake", "chowder", "minestrone", "gazpacho",
        "americano", "mocha", "tonic", "liqueur", "tequila", "bourbon", "whiskey", "cognac",
        "sherry", "prosecco", "sake", "soju", "limeade", "orangeade", "stockpot",
        "corkscrew", "firepit", "downpipe", "drainpipe", "toolshed", "glasshouse", "sunroom", "cloakroom",
        "larder", "playhouse", "summerhouse", "staffroom", "restroom", "guestroom", "penthouse", "townhouse",
        "farmhouse", "banister", "handrail", "nightlight", "stairgate", "threshold", "doorway", 
        "aspirin", "penicillin", "ambassador", "diplomat", "locksmith", "cowboy", "cowgirl",
        "butler", "milkman", "binman", "postwoman", "chairwoman", "headmaster", "mason", "constable",
        "superintendent", "coroner", "graveyard", "gravestone", "coffin", "bouquet", "raffle", "scratchcard",
        "charade", "sitcom", "padlock", "guava", "persimmon", "plantain",
        "jackfruit", "dragonfruit", "starfruit", "eggplant", "zucchini", "marmalade", "faucet",
        "worktop", "bungalow", "houseboat", "treehouse", "lanyard", "bib", "playpen", "highchair",
        "tuxedo", "gown", "kaftan", "abaya", "thobe", "sari", "turban", "hijab",
        "veil", "bandana", "scrunchie", "hairpin", "easel", "atlas", "thesaurus",
        "encyclopedia", "goalpost", "crossbar", "mouthguard", "scoreboard", "leaderboard", "sandpit",
        "sandcastle", "chalkboard", "noticeboard", "pinboard", "clipboard", "forklift", "tractor",
        "campervan", "motorhome", "speedboat", "lifebuoy", "buoy", "dodgeball", "pickleball",
        "sapphire", "mom", "assignment", "selfie", "emoji", "playlist",
        "bowel", "colon", "vagina", "penis", "womb", "fracture", "buffet",
        "debit", "warranty", "euro", "diagnosis", "sim", "atm", "workout", "fountain",
        "bunch", "grain", "gender", "genre", "hazard", "interval", "landscape", "laser",
        "missile", "phenomenon", "scenario", "utility", "vendor", "criterion", "circumstance", "commission",
        "emphasis", "facility", "framework", "incentive", "mechanism", "participant", "passage", "variety",
        "instance", "entry",
            "shutdown", "anthropologist", "pediatrician", "egret", "cornet", "firestorm",
        "taillight", "emu", "cardiologist", "elk", "daycare", "flugelhorn", "duststorm",
        "opossum", "dermatologist", "gazelle", "internship", "euphonium", "sandstorm",
        "escargot", "neurologist", "gecko", "externship", "sousaphone", "squall",
        "airbag", "elderberry", "orthodontist", "gerbil", "practicum", "timpani", "whiteout",
        "hubcap", "huckleberry", "optometrist", "gibbon", "fellowship", "xylophone", "blackout",
        "fender", "boysenberry", "ophthalmologist", "gopher", "apprenticeship", "marimba", "brownout",
        "grille", "loganberry", "veterinarian", "grouse", "journeyman", "vibraphone", "outage",
        "accelerator", "sultana", "hardhat", "biologist", "heron", "craftsman", "glockenspiel", 
        "gearshift", "breadfruit", "physicist", "hog", "artisan", "cowbell", "staycation",
        "handbrake", "mangosteen", "mathematician", "honeybee", "guild", "woodblock", "sabbatical",
        "tamarind", "knapsack", "filmmaker", "hummingbird", "accreditation", "claves", "honeymoon",
        "quince", "daypack", "choreographer", "iguana", "credential", "maracas", "babymoon",
        "loquat", "sculptor", "kestrel", "bachelor", "guiro", "commencement",
        "glovebox", "kumquat", "illustrator", "kingfisher", "doctorate", "cabasa", "homecoming",
        "pomelo", "bookbag", "animator", "koi", "auditorium", "castanets", "prom",
        "armrest", "analyst", "krill", "lab", "concertina", "gala",
        "headrest", "consultant", "lark", "theater", "melodica", "banquet",
        "sunroof", "billfold", "shareholder", "lemming", "fife", "recital", "minivan",
        "yuzu", "cardholder", "stakeholder", "lemur", "mezzanine", "bagpipes", "symphony", "hatchback",
        "bergamot", "investor", "loon", "podium", "airfield", "ensemble", "sedan",
        "citron", "entrepreneur", "macaw", "lectern", "airstrip", "quartet", "coupe",
        "fannypack", "startup", "magpie", "bulletin", "helipad", "quintet", "wagon",
        "unicorn", "mallard", "corkboard", "heliport", "trio", "limousine",
        "advisor", "manatee", "projector", "seaplane", "duo", "firetruck",
        "shoulderbag", "headmistress", "mantis", "visualizer", "spaceport", "duet",
        "camisole", "satchel", "dean", "marmot", "portfolio", "taxiway", "nightstand", "schoolbus",
        "provost", "meerkat", "concourse", "bedside", "towtruck",
        "chancellor", "minnow", "ballpoint", "jetway", "headboard", "excavator",
        "trustee", "mite", "checkpoint", "footboard", "crepe", "henley",
        "guardian", "mockingbird", "rollerball", "cradle", "omelet",
        "governess", "mollusk", "watercolor", "airliner", "salami",
        "attorney", "mongoose", "acrylic", "monocle", "pepperoni",
        "barrister", "narwhal", "doorframe", "prosciutto", "magistrate",
        "newt", "turboprop", "doorhandle", "meatloaf", "bandeau", "juror", "ocelot",
        "propeller", "doorstop", "hamburger", "bralette", "defendant", "oriole",
        "keychain", "cheeseburger", "plaintiff", "osprey", "protractor", "autogyro",
        "deadbolt", "hotdog", "prosecutor", "pangolin", "triangle", "gyrocopter",
        "crowbar", "panini", "bailiff", "parakeet", "template", "sailplane",
        "souvlaki", "stenographer", "pelican", "stencil", "paraglider", "moussaka",
        "acacia", "paralegal", "piranha", "yardstick", "paramotor", "workbench", "lasagna",
        "alder", "notary", "puffin", "caliper", "parachute", "vice", 
        "registrar", "puma", "micrometer", "ultralight", "candlestick", 
        "anemone", "archivist", "ram", "barometer", "microlight", "candleholder", 
        "curator", "rattlesnake", "hygrometer", "locomotive", "matchbox", "jambalaya",
        "aspen", "historian", "salamander", "anemometer", "streetcar", "mantel", "gumbo",
        "aster", "archaeologist", "sandpiper", "seismograph", "funicular",
        // كلمات الجغرافيا العامة المعدودة: تأخذ الجمع والملكية بدوالها.
        "latitude", "longitude", "hemisphere", "meridian", "coastline", "shoreline", "canyon", "plateau",
        "dune", "estuary", "fjord", "lagoon", "reef", "atoll", "archipelago", "isthmus",
        "strait", "harbor", "landmark", "frontier", "municipality", "steppe", "wilderness", "terrain",
        "altitude", "elevation", "foothill", "crater", "landslide", "watershed", "reservoir", "brook",
        "creek", "plantation", "tropic", "pole", "location", "route",
        // كلمات مهمة من قاموس الكيبورد السابق: أسماء معدودة بدوالها.
        "association", "collection", "construction", "movement", "edition", "capacity", "communication", "distribution",
        "selection", "constitution", "creation", "championship", "partnership", "assessment", "establishment",
        "institution", "alliance", "enterprise", "exhibition", "impression", "compensation", "legacy", "summary",
        "forum", "regulation", "user", "mile", "perspective", "interior", "color", "center",
        "favorite",
        // المعدات وأدوات البناء وما في الشارع: أسماء معدودة تأخذ الجمع والملكية بدوالها.
        "heater", "freezer", "dryer",
        "toaster", "blender", "mixer", "juicer",
        "boiler", "generator", "compressor", "turbine",
        "transformer", "charger", "flashlight", "sander", "grinder",
        "welder", "pickaxe", "jackhammer", "bulldozer",
        "washer", "bracket", "sawhorse", "joist", "rafter", "truss",
        "pillar", "footing", "gutter", "downspout",
        "pipe", "showerhead", "bidet", "urinal", "countertop", "backsplash",
        "shutter", "intercom",
        "sensor", "inverter", "breaker", "fuse",
        "adapter", "converter", "kerb",
        "streetlight",
        "pothole", "sewer",
        "freeway", "expressway",
        "overpass", "underpass", "boulevard", "footpath",
        "median", "guardrail", "bollard", "flowerbed", "billboard", "poster",
        "shopfront", "storefront", "awning", "canopy", "rooftop",
        "substation", "detour",
        "tower", "dome", "minaret", "appliance", "gadget",
        "kit", "fixture", "fitting",
        // مكوّنات مفردة من عبارات محذوفة: أسماء معدودة بدوالها.
        "conditioner", "fryer", "detector", "extinguisher",
        "hydrant", "meter", "cone", "booth",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها
        "prophet", "apostle", "disciple", "missionary", "pilgrim", "pastor", "chaplain", "cardinal",
        "archbishop", "friar", "hermit", "guru", "brahmin", "lama", "mufti", "ayatollah",
        "mullah", "caliph", "muezzin", "evangelist", "theologian", "atheist", "pagan", "heretic",
        "shaman", "mystic", "fundamentalist", "patriarch", "basilica", "pagoda", "stupa", "gurdwara",
        "ashram", "madrasa", "parish", "diocese", "denomination", "sect", "cult", "congregation",
        "demon", "deity", "goddess", "idol", "altar", "sermon", "hymn", "psalm",
        "scripture", "surah", "baptism", "rosary", "crucifix", "menorah", "mantra", "sutra",
        "doctrine", "jihad", "sacrament", "liturgy",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب
        "funnel", "carousel", "hangar", "carriage", "container", "bumper", "jeep", "hearse",
        "unicycle", "tandem", "spoke", "rim", "algorithm", "database", "ecosystem", "habitat",
        "landfill", "viola", "mandolin", "piccolo", "oboe", "bassoon", "alto", "baritone",
        "palette", "mosaic", "fresco", "mural", "tapestry", "concerto", "sonata", "aria",
        "overture", "interlude", "finale", "encore", "premium", "deductible", "copay", "merger",
        "tariff", "deed", "lien", "easement", "covenant", "trademark", "copyright", "lawsuit",
        "felony", "misdemeanor", "infraction", "penitentiary", "hatchet", "machete", "sickle", "scythe",
        "pail", "skillet", "tumbler", "goblet", "stein", "tankard", "carafe", "decanter",
        "bento", "tiffin", "flint", "agate", "amethyst", "garnet", "pecan", "parsnip",
        "truffle", "caper", "oat", "pita", "wonton", "pakora", "herring", "bass",
        "perch", "quail", "pheasant", "partridge", "caribou", "filet", "shallot", "scallion",
        "chive", "clove", "nutmeg", "kohlrabi", "rutabaga", "rambutan", "durian", "lingonberry",
        "cornea", "retina", "cartilage", "tendon", "ligament", "capillary", "aorta", "trachea",
        "esophagus", "rectum", "pancreas", "gallbladder", "spleen", "thyroid", "neuron", "enzyme",
        "antibody", "antigen", "platelet", "sunburn", "concussion", "seizure", "cataract", "tumor",
        "polyp", "hemorrhoid", "scalpel", "defibrillator", "ventilator", "incubator", "catheter", "biopsy",
        "autopsy", "tunic", "corset", "girdle", "petticoat", "burqa", "dishdasha", "fez",
        "fedora", "bowler", "ascot", "cravat", "stole", "parka", "anorak", "gilet",
        "frock", "abacus", "custodian", "undergraduate", "postgraduate", "freshman", "sophomore", "midterm",
        "thesis", "dissertation", "recess", "auditor", "broker", "foreman", "contractor", "surveyor",
        "machinist", "technician", "farrier", "cooper", "jeweler", "seamstress", "cobbler", "beautician",
        "manicurist", "masseuse", "masseur", "hostess", "concierge", "sheriff", "trooper", "ranger",
        "copilot", "navigator", "steward", "stewardess", "hygienist", "audiologist", "radiologist", "pathologist",
        "anesthesiologist", "obstetrician", "oncologist", "geriatrician",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة
        "democrat", "bureaucrat", "oligarchy", "monarchy", "federation", "confederation", "legislature", "ministry",
        "township", "borough", "prefecture", "plebiscite", "franchise", "filibuster", "lobbyist", "activist",
        "dissident", "insurgent", "rebellion", "coup", "junta", "militia", "paramilitary", "guerrilla",
        "mercenary", "ceasefire", "pact", "coalition", "bloc", "siege", "stereotype", "migrant",
        "quota", "subsidy", "deficit", "surplus", "bailout", "dividend", "bondholder", "creditor",
        "debtor", "recession", "extremist", "oligarch", "reflex", "heuristic", "fallacy", "syllogism",
        "premise", "paradigm", "archdiocese", "caliphate", "sultanate", "emirate", "abbot", "abbess",
        "abdomen", "aberration", "abortion", "absentee", "accessory", "accolade", "accomplice", "accord",
        "accretion", "acorn", "acre", "acrobat", "acronym", "actuary",
        "vibration", "font", "sticker", "reminder", "widget", "shortcut", "toolbar", "banner",
        "popup", "tab", "pixel", "megapixel", "processor", "chipset", "gyroscope", "accelerometer",
        "earpiece", "token", "protocol", "firewall", "trojan", "hotspot", "spreadsheet", "powerbank",
        "trackpad", "controller", "protector", "holder", "translator", "magnifier", "launcher", "guideline",
        "violation", "caption", "subtitle", "timezone", "passcode", "passkey", "barcode", "authenticator",
        "gigabyte", "megabyte", "kilobyte", "terabyte", "watt", "volt", "ampere", "orientation",
        "timeout", "setup", "rollback", "config", "admin", "kernel", "acknowledgement", "plugin",
        "addon", "proxy",
        "maximum", "medium", "minimum", "potential", "hair", "faith", "mercy", "truth",
        "youth", "history", "medicine", "behaviour", "behavior", "meat", "food", "liquid",
        "freedom", "soup", "juice", "person", "grass", "bread", "cheese", "pasta",
        "chocolate", "coffee", "tea", "beer", "wine", "cafe", "flu", "cancer",
        "childhood", "football", "basketball", "baseball", "heaven", "hell", "earth", "soil",
        "wood", "metal", "plastic", "cloth", "leather", "cotton", "wool", "grammar",
        "geography", "philosophy", "psychology", "justice", "fiction", "friction", "percent", "mess",
        "powder", "haze", "honey", "cream", "yoghurt", "lettuce", "misery", "enthusiasm",
        "fur", "tuna", "ink", "laundry", "toothpaste", "makeup", "ham", "lemonade",
        "mint", "mustard", "dough", "yeast", "custard", "cocoa", "bamboo", "moss",
        "copper", "silk", "denim", "clay", "timber", "carbon", "coral", "space",
        "wit", "retirement", "entertainment", "growth", "coal", "jealousy", "mouthwash", "sunscreen",
        "lotion", "margarine", "cheddar", "mozzarella", "salsa", "lasagne", "champagne", "whisky",
        "vodka", "gin", "rum", "rainfall", "snowfall", "dusk", "twilight", "seaweed",
        "cashmere", "charcoal", "slime", "foam", "woodland", "wetland", "vinyl", "insomnia",
        "norovirus", "granite", "slate", "mortar", "porcelain", "broth", "lava", "magma",
        "vapour", "limestone", "sandstone", "shale", "basalt", "obsidian", "jade", "bronze",
        "staff", "folk", "agave", "thatch", "adobe", "stucco", "veneer", "hardwood",
        "softwood", "mahogany", "cork", "alpaca", "sherpa", "mink", "sheepskin", "lambskin",
        "goatskin", "deerskin", "snakeskin", "brocade", "damask", "fatigue", "tundra", "taiga",
        "security", "pressure", "infrastructure", "liberty", "glory", "absence", "fraud", "labor",
        "honor", "favor", "resin", "epoxy", "silicone", "sealant", "adhesive", "lubricant",
        "coolant", "fertilizer", "pesticide", "herbicide", "insecticide", "apparatus", "incarnation", "blasphemy",
        "heresy", "apostasy", "communion", "penance", "cassava", "sourdough", "brioche", "brisket",
        "sirloin", "chorizo", "celeriac", "sage", "mace", "serum", "plasma", "cargo",
        "lichen", "bureaucracy", "judiciary", "electorate", "candidacy", "incumbency", "impeachment", "stigma",
        "equity", "inequality", "disparity", "privilege", "diaspora", "naturalization", "citizenship", "jurisdiction",
        "sovereignty", "autonomy", "theocracy", "workforce", "bandwidth", "latency", "usage", "beauty",
        "meaning", "prayer", "flaw", "defense", "child",
        // أسماء معدودة ناقصة، وصيغ مولّدة أُسندت للجمع فقط (في generatedOnlyForms فلا تُحسب أصولاً)، وأصول موجودة أُسندت للجمع.
        "payment", "transaction", "signature", "airline", "complaint", "inquiry", "coupon", "voucher",
        "romance", "documentary", "thriller", "exposure", "dashboard", "timeline", "avatar", "meme",
        "outbox", "keypad", "spacebar", "memo", "checklist", "todo", "header", "footer",
        "alignment", "engagement", "subscription", "administrator", "marketplace", "influencer", "referral", "promo",
        "gateway", "portal", "captcha", "dataset", "node", "beginner", "bookstore", "microscope",
        "touchpad", "thumbnail", "soundtrack", "ebook", "panorama", "voiceover", "foreground", "lockscreen",
        "homescreen", "webinar", "blockchain", "itinerary", "dialer", "timelapse", "equalizer", "motherboard",
        "amplifier", "ad", "announcement", "creature", "disadvantage", "kilometre", "measurement", "offence",
        "programme", "rubber", "traveller", "object", "poison", "lifestyle", "ambition", "headline",
        "improvement", "slave", "characteristic", "commitment", "criticism", "judgment", "offense", "kilogram",
        "gram", "liter", "litre", "centimeter", "centimetre", "ton", "tonne", "ounce",
        "fraction", "eraser", "drugstore", "barbershop", "workplace", "workload", "applicant", "supervisor",
        "salesman", "loser", "explorer", "taxpayer", "renter", "motorist", "fireman", "miner",
        "trucker", "robber", "burglar", "milestone", "hybrid", "windshield", "transmission", "layoff",
        "burnout", "workflow", "snowstorm", "rainstorm", "cyclone", "typhoon", "velocity", "snowflake",
        "neighbor", "kilometer", "corporation", "curriculum", "graph", "economist", "enrollment", "shipment",
        "payroll", "paycheck", "trainee", "seaport", "condo", "fortress", "outfit", "chore",
        "errand", "surname", "nickname", "diaper", "pacifier", "formula", "condom", "reunion",
        "adolescence", "heir", "beneficiary", "lifespan", "checkup", "banknote", "cellphone", "landline",
        "lottery", "workspace", "pathway", "handbook", "footstep", "handshake", "handout", "suntan",
        "snowball", "snowman", "saucer", "carbohydrate", "cookbook", "donut", "soybean", "drumstick",
        "utensil", "washcloth", "pore", "mustache", "butt", "arch", "treadmill", "dumbbell",
        "miscarriage", "cesarean", "probiotic", "laxative", "antihistamine", "antidepressant", "headscarf", "heavyweight",
        "mama", "papa", "granny", "granddad", "playmate", "soulmate", "mistress", "widower",
        "housewife", "livelihood", "backyard", "entryway", "furnace", "footstool", "superstition", "bankruptcy",
        "bazaar", "roster", "demotion", "resignation", "stairway", "walkway", "passageway", "storeroom",
        "courtroom", "newsroom", "boardroom", "bookclub", "yearbook", "scrapbook", "phonebook", "guidebook",
        "storybook", "picturebook", "footnote", "handyman", "sunhat", "raincheck", "raindrop", "snowmobile",
        "planner", "countdown", "cleanup", "foyer", "courtyard", "placemat", "whitelist", "autocomplete",
        "strikethrough", "hyperlink", "playback", "fiber", "dialog", "thong", "direction", "instruction",
        "subscriber", "viewer", "listener", "reader", "writer", "creator", "celebrity", "saving",
        "stocking", "trainer", "drawer", "refund", "relation", "other", "flat", "crisp",
        "total", "relative", "quiz", "ash",

    ).distinct() }

    // ------------------------------------------------------------
    // Uncountable and irregular-plural nouns
    // أسماء غير معدودة أو جمعها غير منتظم: أصول بلا دالة جمع.
    // ------------------------------------------------------------
    // أسماء غير معدودة أو جمعها غير منتظم: أصول بلا دالة جمع.
    private val plainNouns: List<String> by lazy { listOf(
        "worth", "deer", 
        "peace", 
        "tooth", "magic", "sugar", 
        "blood", "people", "woman", "man", "money", "health", "foot",
        "data", "news", "music", "north", "south", "east", "west", "half",
        "thief", "courage", "gratitude", "guilt", "relief", "excitement", "agriculture", "traffic",
        "wealth", "poverty", "furniture", "equipment", "luggage", "homework", "knowledge", "advice",
        "lightning", "rice", "beef", "pork", "flour",
        "alcohol", 
        "laughter", "literature", "poetry", "calf", "diabetes", "asthma",
        "shelf", "mouse", "soap", "jewellery", "underwear", "clothes", 
        "tennis", "golf", "sheep", "sunshine",
        "dirt", 
        "gold", "silver", "steel", "mathematics", "biology",
        "chemistry", "physics", "economics", "politics", "luck",
        "oxygen", "privacy", "internet", "remorse", "tact", "mud", 
        "awe", "wrath", "bacteria", "logic", 
        "ice", "might", "fuzz", "police", 
        "garlic", "ginger", "corn", "wheat", "vinegar", "policeman", "policewoman",
        "gentleman", "hunger", "thirst", "nutrition", "wisdom", "grief", "greed",
        "leisure", "rubbish", "soccer", "tobacco", 
        "welfare", "wildlife", "flesh", "garbage", "jazz", 
        "scissors", "sunglasses", "chess", "January", "February", "April", 
        "June", "July", "August", "September", "October", "November", "December", "weather",
        "children", "men", "women", "feet", "teeth", "mice", "grandchild", "offspring",
        "businessman", "businesswoman", "chairman", "jeans", "trousers", "shorts", "pyjamas", "leggings",
        "tights", "bacon", "shrimp", "salmon", "spinach", "broccoli",
        "basil", "cinnamon", "vanilla", "ketchup", "mayonnaise", 
        "porridge", "oats", "goose", "cattle", "chalk",
        "northeast", "northwest", "southeast", "southwest", "crossroads", 
        "aluminium", "gravity",
        "media", "basis", "series", "species", "self", "deceit",
        "spite", "glee", "mirth", "employment", "unemployment", "management",
        "leadership", "analysis", "baggage", "petrol", "empathy", "compassion",
        "contempt", "boredom", "apathy", "bulk", "crisis", "acne", "saliva",
        "urine", "nausea", "diarrhoea", "heartburn", "tweezers", "stubble",
        "earwax", "eczema", "dandruff", "lice", "cholesterol", "insulin", "influenza", "menopause",
        "puberty", "tofu", "sweetcorn", "turmeric", "parsley", "coriander", "rosemary",
        "thyme", "parmesan", "hummus", "spaghetti",
        "sushi", "muesli",
        "granola", "veal", "cutlery", "clingfilm", "tinfoil", "underpants", "knickers", "dungarees",
        "stationery", "diesel", "oasis", "dew", "sunlight", "moonlight",
        "cement", "hay", "algae", "wifi", "software",
        "hardware", "gymnastics", "yoga", "vertebra", "binoculars", "tongs",
        "pliers", "geese", "aircraft", "froth", "sweatpants", "jeggings",
        "olympics", "celsius", "fahrenheit", "asparagus", "cod", "moose", "reindeer", "rugby",
        "judo", "karate", "archery", "hockey", "oatmeal", "henna", "suede", "mascara",
        "eyeliner", "eyeshadow", "aftershave", "tuition", "broadband",
            "cologne", "gauze", "velcro", "kale", "celery", "barley",
        "rye", "macaroni", "penne", "ravioli", "nachos", "guacamole", "acrobatics", "parkour",
        "skateboarding", "rollerblading", "draughts", "backgammon", "latex", "appendicitis",
        "tonsillitis", "bronchitis", "pneumonia", "epilepsy", "salmonella",
        "covid", "housework", "paperwork", "coursework", "teamwork", "firewood", "hydrogen",
        "nitrogen", "helium", "chlorine", "iodine", "sulphur", "potassium", "sodium", "calcium",
        "magnesium", "zinc", "mercury", "paraffin", "kerosene", "propane", "butane", "methane",
        "ozone", "seafood", "shellfish", "livestock",
        "poultry", "dishwater", "bathwater", "seawater", "freshwater", "saltwater", "rainwater", "groundwater",
        "wastewater", "tapwater", "rosewater", "bouillon", "childcare", "healthcare", "skincare",
        "dementia", "soot", "peat", "turf", "topsoil", "manure",
        "menthol", "camphor",
        "miso", "kimchi", "polenta", "snooker", "billiards",
        "polo", "daylight", "warmth", "maize", "millet",
        "quinoa", "couscous", "bulgur", "venison", 
        "pumice", "goggles", "brass", "platinum", "aqua",
        "neon", "maths", "English", "Arabic", "recycling", "constipation", "popcorn",
        "tourism", "malware", "countryside", "chaos", "consensus",
            "tempera", "gouache", "graphite", "calligraphy", "grout",
        "sauerkraut", "coleslaw", "mayo", "molasses", "stevia", 
        "plywood", "particleboard", 
        "teak", "linoleum", "fiberglass",
        "mohair", "angora", "nubuck", "pleather", "corduroy",
        "velour", "chiffon", "organza", "tulle", "mesh", "spandex", "elastane", "rayon",
        "viscose", "hemp", "jute", "burlap", "muslin", "cheesecloth", 
        "broadcloth", 
        "malaise", "lethargy", "vertigo", "syncope", "diarrhea", "reflux",
        "bloating", "flatulence",
        // غير معدودة بلا جمع ولا less: جغرافيا ومواد وكلمات مهمة.
        "cartography", "topography", "navigation", "outskirts",
        "highlands", "lowlands", "wetlands", 
        "outback", "evidence",
        "intelligence", "personnel", "headquarters",
        "statistics", "architecture", "commerce",
        "corruption", "fame", 
        "heritage", 
        "cardboard",
        "aluminum", "chromium", "titanium", "silicon",
        "sulfur", "phosphorus", "uranium", "quartz",
        "tar", "pottery", 
        "melamine", "styrofoam", "polystyrene",
        "insulation", "plasterboard",
        "roofing", "scaffolding", "sewage", "gasoline",
        "ethanol", "methanol", "ammonia", 
        "antifreeze", 
        "machinery", 
        "blinds", "flooring", "rebar", "formwork",
        // مكوّنات مفردة من مركّبات مخترعة محذوفة.
        "glasses",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها
        "clergy", "piety", "reverence", "nirvana", "karma", "dharma", "halal", "haram",
        "sharia", "zakat", "wudu", "adhan", "dhikr", 
        "idolatry", "monotheism", "polytheism", "atheism", "agnosticism", "secularism", "mysticism",
        "witchcraft", "enlightenment", "salvation", "purgatory",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب
        "arugula", "okra", "tempeh", "bran", "farro", "sorghum", 
        "soba", "tzatziki", "soy", "mutton", "pancetta",
        "mortadella", "tripe", "fennel", "dill", "tarragon", "marjoram",
        "saffron", "paprika", "cumin", "cardamom", "allspice", "caraway",
        "fenugreek", "glucose", "adrenaline", "cortisol", "testosterone", "estrogen", "progesterone", "serotonin",
        "dopamine", "melatonin", "histamine", "hemoglobin", "psoriasis", "dermatitis",
        "tuberculosis", "hepatitis", "cirrhosis", "gastritis", "sinusitis", "otitis", "conjunctivitis", "glaucoma",
        "myopia", "hyperopia", "astigmatism", "paralysis", "hypertension", "hypotension", "anemia", "leukemia",
        "lymphoma", "melanoma", "carcinoma", "sarcoma", "arthritis", "osteoporosis", "gout", "rheumatism",
        "fibromyalgia", "apnea", "narcolepsy", "schizophrenia", "autism", "dyslexia", "dialysis", "overalls",
        "briefs", "boxers", "panties", "chinos", "khakis", "corduroys", "bermudas", "capris",
        "culottes", "reconnaissance", "ballast", "kelp", "musk", "biodiversity",
        "forceps", "frostbite", "lacrosse", "racquetball",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة
        "diplomacy", "suffrage", 
        "activism", "insurgency", "conscription", "annexation", "secession", "separatism", "nationalism", "patriotism",
        "chauvinism", "xenophobia", "racism", "segregation", "apartheid", "discrimination", "marginalization",
        "oppression", "suppression", "repression", "immigration",
        "emigration", "statelessness", 
        "legitimacy", "accountability", "nepotism", "cronyism", "patronage", "populism", "propaganda", "censorship",
        "surveillance", "espionage", "terrorism", "extremism", "radicalism", "fundamentalism", "capitalism",
        "socialism", "communism", "liberalism", "conservatism", "deflation", "underemployment", "proletariat",
        "bourgeoisie",
        "storage", "feedback", "audio", "firmware", "tethering", "encryption",
        "spyware", "ransomware", "wellbeing", "personalization", "baseband",
        "badminton", "kickboxing", "taekwondo", "weightlifting", "bingo", "blackjack", "roulette", "gnocchi",
        "liquorice", "lemongrass", "nori", "oregano", "fettuccine", "linguine", "alfalfa", "anise",
        "legislation", "bruxism", "citrus", "mistletoe", "clover", "spearmint", "chamomile", "paracetamol",
        "ibuprofen", "antivirus", "nighttime", "dinnertime", "midday", "noon", "mister", "bliss",
        "plenty",
        // أسماء غير معدودة ناقصة بلا دالة جمع.
        "coverage", "photography", "gaming", "analytics", "cashback", "merchandise", "anime", "manga",
        "saturation", "haptics", "crypto", "mindfulness", "treble", "dubbing", "graphics", "goods",
        "patience", "involvement", "encouragement", "ownership", "disability", "affection", "amusement", "artwork",
        "availability", "confusion", "convenience", "importance", "violence", "tolerance", "instinct", "intuition",
        "distraction", "disagreement", "forgiveness", "rumor", "overtime", "yogurt", "chili", "custody",
        "ancestry", "kin", "junk", "embroidery", "ceramics", "trivia", "poker", "sunblock",
        "cilantro", "gluten", "dairy", "lactose", "takeout", "caramel", "toffee", "marshmallow",
        "silverware", "moisturizer", "disinfectant", "sanitizer", "digestion", "inflammation", "indigestion", "acupuncture",
        "physiotherapy", "aerobics", "cardio", "contraception", "childbirth", "anesthesia", "sportswear", "swimwear",
        "lingerie", "tweed", "motherhood", "fatherhood", "willpower", "rivalry", "fidelity", "infidelity",
        "sexuality", "significance", "ecommerce", "lodging", "postage", "turnover", "teatime", "summertime",
        "springtime", "housekeeping", "leftovers", "ethics", "jewelry", "pajamas",

    ).distinct() }

    // ------------------------------------------------------------
    // Nouns taking -ful suffix
    // أسماء تقبل لاحقة ful وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // أسماء تقبل ful وless أو أحدهما وتُستخدم به.
    private val fulNouns: Set<String> by lazy { setOf(
        "beauty", "hope", "care", "help", "use", "wonder", "power", "thank",
        "pain", "peace", "joy", "play", "skill", "success", "thought", "truth",
        "waste", "mercy", "pity", "plenty", "duty", "harm", "meaning", "purpose",
        "respect", "shame", "taste", "trust", "cheer", "delight", "doubt", "event",
        "faith", "fear", "force", "grace", "hand", "mouth", "need", "rest",
        "spoon", "stress", "watch", "youth", "bliss", "boast", "colour", "disgrace",
        "dread", "fruit", "hate", "sorrow", "resource", "soul", "master", "fate",
        "prayer", "pride", "will", "law", "fright", "insight", "remorse", "tact",
        "awe", "wrath", "fist", "bucket", "deceit", "spite", "bounty", "glee",
        "mirth", "woe",
            "tub", "sloth",
        "art", "bash", "cup", "glass", "arm", "bowl", "ear", "fancy",
        "flavour", "forget", "gain", "health", "heed", "hurt", "lust", "mind",
        "mourn", "neglect", "regret", "resent", "revenge", "right", "scorn", "sin",
        "tear", "wake", "wish", "zest", "cap", "fork", "hat", "lung",
        "pocket", "pot", "shovel", "teaspoon", "tablespoon", "fit", "distrust", "bag",
        "basket", "bottle", "box", "house", "plate", "room",

    ) }
    // ------------------------------------------------------------
    // Nouns taking -less suffix
    // أسماء تقبل لاحقة less وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    private val lessNouns: Set<String> by lazy { setOf(
        "letter", "pocket",
        "hope", "care", "help", "use", "power", "pain", "home", "job",
        "meaning", "purpose", "shame", "taste", "thought", "value", "weight", "wire",
        "worth", "end", "fear", "harm", "heart", "land", "life", "limit",
        "mind", "name", "need", "point", "rest", "sense", "sleep", "speech",
        "spot", "time", "word", "effort", "flaw", "hair", "law", "child",
        "friend", "sleeve", "tooth", "air", "art", "blood", "bone", "brain",
        "breath", "cloud", "colour", "comfort", "defence", "doubt", "faith", "feature",
        "flavour", "form", "fruit", "head", "paper", "price", "voice", "state",
        "number", "eye", "house", "car", "back", "parent", "door", 
        "death", "class", "drug", "son", "road", "tree", "song",
        "emotion", "character", "dream", "goal", "memory", "spirit", "soul",
        "sex", "shadow", "horse", "flower", "window", "roof",
        "edge", "top", "bottom", "ground", "sun", "moon", "star", "wind",
        "gas", "ear", "tongue", "finger",
        "leg", "skin", "beard", "egg", "sugar", "salt", "meat",
        "key", "shirt", "shoe", "button", 
        "sock", "collar", "flight", "ticket",
        "humour", "border", "clue", "mask", "stone", "tail", "wing",
        "path", "noise", "root", "seed", "guilt", "remorse", "tact", "talent",
        "scent", "odour", "friction", "seam", "spine", "feather", "horn",
        "mirror", "cord", "carbon", "wit", "self", "mirth",
            "antler", "grain", "gender",
        "defense",
        "age", "aim", "arm", "base", "blame", "bound", "cease", "change",
        "cheer", "date", "father", "fault", "God", "grace", "joy", "leaf",
        "light", "love", "luck", "match", "measure", "mother", "regard", "shape",
        "sin", "skill", "smoke", "snow", "sound", "stain", "stress", "tear",
        "thank", "tire", "touch", "trace", "track", "water", "work",

    ) }

    // ------------------------------------------------------------
    // SECTION 2B: PLAIN BASIC WORDS
    // قسم الكلمات الأساسية العادية: ضمائر وأدوات سؤال وحروف جر وروابط وتحيات، كلمات عادية بلا دوال، وتُقترح كما هي.
    // ------------------------------------------------------------
    private val plainWords: List<String> by lazy { listOf(
        "the", "a", "an", "hello", "hi", "goodbye", "bye", "thanks",
        "yes", "no", "okay", "I", "you", "he", "she", "it",
        "we", "they", "me", "him", "her", "us", "them", "my",
        "your", "his", "its", "our", "their", "mine", "yours", "hers",
        "ours", "theirs", "myself", "yourself", "himself", "herself", "itself", "ourselves",
        "themselves", "this", "that", "these", "those", "someone", "something", "anyone",
        "anything", "everyone", "everything", "nobody", "nothing", "each", "what", "who",
        "whom", "whose", "which", "where", "when", "why", "how", "in",
        "on", "at", "to", "from", "with", "without", "for", "of",
        "about", "under", "over", "between", "behind", "beside", "below", "above",
        "across", "through", "during", "before", "after", "since", "until", "against",
        "among", "within", "into", "out", "up", "down", "around", "along",
        "towards", "by", "as", "and", "but", "or", "because", "so",
        "if", "then", "than", "although", "unless", "while", "nor", "yet",
        "both", "either", "neither", "here", "there", "very", "too", "also",
        "not", "now", "always", "often", "sometimes", "usually", "never", "already",
        "again", "together", "maybe", "perhaps", "really", "quite", "rather", "almost",
        "nearly", "especially", "probably", "actually", "finally", "recently", "soon", "away",
        "apart", "abroad", "everywhere", "somewhere", "anywhere", "nowhere",
        "can", "could", "shall", "should", "would", "must", "ought", "cannot",
        "am", "are", "was", "were", "been", "had", "did", "tonight",
        "ever", "off", "despite", "whether", "though", "any", "some", "every",
        "all", "none", "somebody", "anybody", "everybody", "once", "twice", "per",
        "via", "etc", "indeed", "wow", "yeah", "oh", "ah", "oops",
        "ouch", "hooray", "bravo", "alright", "upon", "onto", "ahead", "indoors",
        "outdoors", "instead", "however", "therefore", "meanwhile", "otherwise", "besides", "moreover",
        "furthermore", "nevertheless", "seldom", "eleventh", "twelfth", "thirteenth", "fourteenth", "fifteenth",
        "sixteenth", "seventeenth", "eighteenth", "nineteenth", "twentieth", "thirtieth", "fortieth", "fiftieth",
        "sixtieth", "seventieth", "eightieth", "ninetieth", "hundredth", "thousandth", "mr", "mrs",
        "ms", "dr", "onward", "afterward", "afterwards", "beforehand", "meantime", "thus",
        "hence", "aside", "such", "likewise", "nonetheless", "consequently", "accordingly", "undoubtedly",
        "presumably", "beyond", "beneath", "underneath", "whereas", "whatever", "whoever", "whichever",
        "whenever", "wherever", "trillion", "versus", "congratulations", "yourselves", "cheers",
            "Facebook", "WhatsApp", "Instagram", "TikTok", "Snapchat",
            "Gemini", "Claude", "ChatGPT", "YouTube", "Telegram", "Gmail", "Chrome", "Android",
        "iPhone", "Samsung", "Netflix", "Spotify", "Discord", "LinkedIn", "Reddit", "Amazon",
        "Microsoft", "Twitter", "Skype", "Uber", "Pinterest", "Firefox",
        "Outlook", "PayPal", "eBay", "PlayStation", "Xbox", "Nintendo", "Wikipedia", "Viber",
        "Messenger", "CapCut", "Canva", "Photoshop", "Excel", "PowerPoint", "Windows",
        "Linux", "iPad", "MacBook", "AirPods",
            "yay", "uh", "um", "hmm", "shh", "aha", "yikes", "whoa",
        "huh", "oneself", "toward", "amid", "amongst", "whilst", "plus", "minus",
        "somewhat", "nowadays", "someday", "sometime", "anytime", "forever", "elsewhere", "sideways",
        "anyway", "anyhow", "congrats", "hurrah", "phew", "ugh", "yum", "yuck",
        "gosh", "heck", "whoops", "onboard", "ashore", "adrift", "astray", "awry",
        "throughout", "till", "eastward", "westward", "northward", "southward", "straightaway", "ago",
        "else", "hopefully", "unfortunately",
            "alas", "drat", "eek", "eureka", "gee", "geez", "golly", "hiya",
        "howdy", "humph", "hurray", "ick", "jeez", "kudos", "nay", "nope",
        "okey", "ow", "presto", "psst", "tsk", "tut", "ahem", "ahoy",
        "amen", "anew", "anon", "anymore", "apiece", "atop", "barefoot", "hereby",
        "herein", "hereafter", "thereby", "therein", "thereafter", "thereabouts", "thereof", "thereupon",
        "whereof", "whither", "henceforth", "thenceforth", "forthwith", "albeit", "whomever", "whatsoever",
        "notwithstanding", "aboard", "backstage",
            "Yemen", "Egypt", "Sudan", "Iraq", "Syria", "Lebanon", "Jordan", "Palestine",
        "Israel", "Kuwait", "Qatar", "Bahrain", "Oman", "Morocco", "Algeria", "Tunisia",
        "Libya", "Somalia", "America", "England", "Britain", "Scotland", "Wales", "Ireland",
        "France", "Spain", "Portugal", "Italy", "Germany", "Netherlands", "Belgium", "Switzerland",
        "Austria", "Poland", "Greece", "Russia", "Ukraine", "China", "Japan", "India",
        "Pakistan", "Bangladesh", "Indonesia", "Malaysia", "Thailand", "Vietnam", "Philippines", "Australia",
        "Canada", "Mexico", "Brazil", "Argentina", "Chile", "Peru", "Colombia", "Venezuela",
        "Nigeria", "Kenya", "Ethiopia", "Ghana", "Angola", "Cameroon", "Uganda", "Zambia",
        "Zimbabwe", "Senegal", "Mali", "Chad", "Guinea", "Rwanda", "Togo", "Liberia",
        "Eritrea", "Gambia", "Botswana", "Namibia", "Gabon", "Mauritius", "Iran", "Afghanistan",
        "Nepal", "Myanmar", "Cambodia", "Laos", "Singapore", "Taiwan", "Mongolia", "Kazakhstan",
        "Uzbekistan", "Azerbaijan", "Georgia", "Armenia", "Belarus", "Lithuania", "Latvia", "Estonia",
        "Finland", "Sweden", "Norway", "Denmark", "Iceland", "Hungary", "Romania", "Bulgaria",
        "Serbia", "Croatia", "Slovenia", "Slovakia", "Albania", "Montenegro", "Macedonia", "Moldova",
        "Cyprus", "Malta", "Luxembourg", "Monaco", "Bolivia", "Paraguay", "Uruguay", "Ecuador",
        "Guatemala", "Honduras", "Nicaragua", "Panama", "Cuba", "Jamaica", "Haiti", "Bahamas",
        "Fiji", "Samoa", "Tonga", "London", "Paris", "Rome", "Madrid", "Berlin",
        "Vienna", "Amsterdam", "Brussels", "Stockholm", "Oslo", "Copenhagen", "Helsinki", "Dublin",
        "Lisbon", "Athens", "Warsaw", "Prague", "Budapest", "Bucharest", "Sofia", "Zagreb",
        "Belgrade", "Bratislava", "Tallinn", "Riga", "Vilnius", "Cairo", "Riyadh", "Jeddah",
        "Mecca", "Medina", "Dubai", "Doha", "Muscat", "Manama", "Sanaa", "Aden",
        "Baghdad", "Damascus", "Beirut", "Amman", "Jerusalem", "Gaza", "Khartoum", "Tripoli",
        "Tunis", "Algiers", "Rabat", "Casablanca", "Marrakech", "Istanbul", "Ankara", "Tehran",
        "Kabul", "Islamabad", "Delhi", "Mumbai", "Karachi", "Lahore", "Dhaka", "Bangkok",
        "Hanoi", "Jakarta", "Manila", "Beijing", "Shanghai", "Tokyo", "Osaka", "Kyoto",
        "Seoul", "Sydney", "Melbourne", "Perth", "Brisbane", "Auckland", "Wellington", "Toronto",
        "Vancouver", "Montreal", "Ottawa", "Calgary", "Chicago", "Houston", "Phoenix",
        "Dallas", "Austin", "Seattle", "Denver", "Boston", "Portland", "Miami", "Atlanta",
        "Nashville", "Detroit", "Minneapolis", "Honolulu", "Havana", "Lagos", "Nairobi", "Accra",
        "Luanda", "Dakar", "Bamako", "French", "Spanish", "German", "Italian", "Portuguese",
        "Russian", "Chinese", "Japanese", "Korean", "Hindi", "Urdu", "Turkish", "Persian",
        "Hebrew", "Greek", "Latin", "Dutch", "Swedish", "Norwegian", "Finnish", "Czech",
        "Hungarian", "Romanian", "Bulgarian", "Ukrainian", "Vietnamese", "Thai", "Indonesian", "Malay",
        "Swahili", "Bengali", "Tamil", "Punjabi", "Pashto", "Kurdish", "Mongolian", "Burmese",
        "Khmer", "Georgian", "Armenian", "Albanian", "Serbian", "Croatian", "Slovenian", "Slovak",
        "Lithuanian", "Latvian", "Estonian", "Icelandic", "Irish", "Welsh", "Catalan", "March",
        "May", "Polish", "Turkey", "Christmas", "Easter", "Ramadan", "Islam", "Muslim",
        "Christian", "Jewish", "Hindu", "Buddhist", "Allah", "Quran", "Africa", "Asia",
        "Europe", "Antarctica", "Arctic", "Pacific", "Atlantic", "Mediterranean", "Sahara", "Nile",
        "Everest",
        // كلمات مهمة من قاموس الكيبورد السابق: اختصارات وأسماء علم وكلمات عادية بلا تصريف.
        "it's", "don't", "i'm", "you're", "that's", "can't",
        "i've", "didn't", "he's", "there's", "doesn't", "they're",
        "i'll", "isn't", "we're", "won't", "she's", "you'll",
        "i'd", "what's", "wouldn't", "let's", "wasn't", "haven't",
        "couldn't", "aren't", "you've", "we've", "here's", "we'll",
        "ain't", "who's", "you'd", "shouldn't", "they've", "hasn't",
        "weren't", "it'll", "he'd", "he'll", "we'd", "they'd",
        "hadn't", "would've", "gonna", "wanna", "gotta", "kinda",
        "ok", "hey", "lol", "tv", "UK", "USA",
        "BBC", "FBI", "NBA", "NFL", "PC", "CEO",
        "DNA", "EU", "vs", "pm", "info", "tech",
        "math", "auto", "mini", "pro", "anti", "non",
        "pre", "mid", "semi", "multi", "ex", "dude",
        "bro", "yep", "nah", "yo", "tho", "damn",
        "crap", "according", "except", "somehow", "alongside", "forth",
        "behalf", "American", "British", "European", "Australian", "Indian",
        "African", "Canadian", "Asian", "Mexican", "Israeli", "Arab",
        "Islamic", "Catholic", "Roman", "Soviet", "Scottish", "California",
        "Texas", "Florida", "Virginia", "Ohio", "Michigan", "Colorado",
        "Illinois", "Arizona", "Kansas", "Wisconsin", "Pennsylvania",
        "Manchester", "Liverpool", "Moscow", "Philadelphia",
        "Cambridge", "Oxford", "Hollywood", "Disney", "Korea", "York",
        "John", "David", "James", "Michael", "George", "Paul",
        "William", "Robert", "Thomas", "Jack", "Chris", "Mike",
        "Richard", "Joe", "Charles", "Henry", "Martin", "Harry",
        "Steve", "Ben", "Sam", "Alex", "Daniel", "Jim",
        "Adam", "Andrew", "Kevin", "Matt", "Dan", "Tim",
        "Eric", "Sarah", "Simon", "Brian", "Elizabeth", "Jason",
        "Alan", "Jane", "Anthony", "Arthur", "Alexander", "Francis",
        "Gary", "Roger", "Anna", "Kate", "Maria", "Matthew",
        "Patrick", "Walter", "Ann", "Bruce", "Josh", "Chelsea",
        // الأشياء الجغرافية: دول وبحار ومحيطات وقطبان وقارات وأنهار وجبال وصحارٍ وجزر ومدن كبرى، بحرفها الكبير كما تُكتب وبلا تصريف.
        "Czechia",
        "Mozambique",
        "Tanzania", "Madagascar", "Seychelles", "Comoros",
        "Djibouti", "Burundi", "Malawi", "Lesotho",
        "Eswatini", "Congo",
        "Guinea-Bissau", "Benin", "Niger",
        "Mauritania", "Turkmenistan", "Tajikistan",
        "Kyrgyzstan", "Bhutan", "Maldives", "Brunei",
        "Vanuatu", "Kiribati",
        "Micronesia", "Palau", "Nauru",
        "Barbados", "Grenada", "Antigua",
        "Dominica", "Belize", "Guyana", "Suriname",
        "Andorra", "Liechtenstein", "Vatican",
        "Gibraltar", "Jersey",
        "Guernsey", "Kosovo",
        "Oceania", "Eurasia",
        "Scandinavia", "Balkans", "Siberia", "Caucasus",
        "Himalayas", "Alps", "Andes",
        "Pyrenees", "Carpathians", "Urals",
        "Bosphorus", "Dardanelles",
        "Equator",
        "Danube", "Thames",
        "Seine", "Rhine", "Volga", "Mississippi",
        "Missouri", "Yangtze",
        "Ganges", "Indus", "Brahmaputra", "Mekong",
        "Irrawaddy", "Zambezi",
        "Limpopo", "Euphrates", "Tigris",
        "Orinoco", "Parana", "Murray",
        "Yukon", "Mackenzie", "Lena", "Yenisei",
        "Amur", "Dnieper", "Elbe", "Oder",
        "Vistula", "Loire", "Tagus", "Ebro",
        "Hudson", "Kilimanjaro",
        "Matterhorn", "Elbrus", "Aconcagua",
        "Denali",
        "Vesuvius", "Etna", "Krakatoa",
        "Gobi", "Kalahari", "Namib", "Atacama",
        "Mojave", "Sonora",
        "Taklamakan", "Thar", "Greenland",
        "Borneo", "Sumatra", "Sulawesi",
        "Honshu", "Hokkaido", "Kyushu", "Shikoku",
        "Sicily", "Sardinia", "Corsica", "Crete",
        "Azores", "Madeira", "Shetland",
        "Orkney", "Hispaniola", "Trinidad",
        "Tobago", "Galapagos", "Hawaii",
        "Maui", "Oahu", "Guam", "Tahiti",
        "Zanzibar", "Socotra",
        "Washington",
        "Santiago",
        "Lima", "Bogota", "Caracas", "Quito",
        "Montevideo", "Asuncion",
        "Johannesburg", "Pretoria", "Durban",
        "Kampala", "Kigali", "Kinshasa",
        "Brazzaville", "Abidjan", "Ouagadougou", "Conakry",
        "Freetown", "Monrovia", "Mogadishu", "Asmara",
        "Juba", "Lusaka", "Harare", "Maputo",
        "Antananarivo", "Windhoek", "Gaborone", "Lilongwe",
        "Maseru", "Alexandria", "Luxor", "Aswan",
        "Giza", "Hurghada", "Aqaba",
        "Irbid", "Aleppo", "Homs", "Latakia",
        "Mosul", "Basra", "Erbil", "Kirkuk",
        "Najaf", "Karbala", "Tabriz", "Isfahan",
        "Shiraz", "Mashhad", "Herat", "Kandahar",
        "Peshawar", "Quetta", "Faisalabad", "Multan",
        "Rawalpindi", "Hyderabad", "Chennai", "Bengaluru",
        "Kolkata", "Ahmedabad", "Pune", "Jaipur",
        "Lucknow", "Kanpur", "Nagpur", "Surat",
        "Patna", "Indore", "Bhopal", "Kochi",
        "Colombo", "Kathmandu", "Thimphu", "Yangon",
        "Mandalay", "Vientiane",
        "Dili", "Suva", "Apia",
        "Anchorage", "Edmonton", "Winnipeg",
        "Halifax", "Reykjavik", "Bergen", "Gothenburg",
        "Malmo", "Aarhus", "Tampere", "Turku",
        "Tartu", "Kaunas", "Minsk", "Kyiv",
        "Lviv", "Odesa", "Kharkiv", "Chisinau",
        "Cluj", "Timisoara", "Plovdiv", "Varna",
        "Rijeka", "Ljubljana", "Sarajevo",
        "Podgorica", "Skopje", "Tirana", "Pristina",
        "Thessaloniki", "Heraklion", "Nicosia", "Valletta",
        "Milan", "Naples", "Turin", "Palermo",
        "Genoa", "Bologna", "Florence", "Venice",
        "Verona", "Bari", "Catania", "Barcelona",
        "Valencia", "Seville", "Zaragoza", "Malaga",
        "Bilbao", "Alicante", "Cordoba", "Granada",
        "Palma", "Porto", "Braga", "Coimbra",
        "Faro", "Marseille", "Lyon", "Toulouse",
        "Nantes", "Strasbourg", "Montpellier", "Bordeaux",
        "Lille", "Rennes", "Reims", "Grenoble",
        "Dijon", "Hamburg", "Munich", "Frankfurt",
        "Stuttgart", "Dusseldorf", "Dortmund", "Essen",
        "Leipzig", "Bremen", "Dresden", "Hanover",
        "Nuremberg", "Bonn", "Karlsruhe", "Mannheim",
        "Augsburg", "Wiesbaden", "Freiburg", "Heidelberg",
        "Potsdam", "Mainz", "Rostock", "Kassel",
        "Heilbronn", "Ulm", "Wurzburg", "Regensburg",
        "Ingolstadt", "Paderborn", "Darmstadt", "Osnabruck",
        "Oldenburg", "Leverkusen", "Solingen", "Herne",
        "Neuss",
        // مكوّنات مفردة من أسماء مركبة محذوفة: كل كلمة وحدها بحرفها الكبير وبلا تصريف.
        "Carolina", "Hong", "Kong", "Saudi",
        "Arabia", "Emirates", "Zealand", "Sri",
        "Lanka", "Bosnia", "Herzegovina", "Dominican",
        "Costa", "Rica", "El", "Salvador",
        "Puerto", "Rico", "Burkina", "Faso",
        "Sierra", "Leone", "Equatorial", "Papua",
        "Solomon", "Marshall", "Lucia", "San",
        "Marino", "Faroe", "Isle", "Arabian",
        "Caspian", "Baltic", "Caribbean", "Bering",
        "Tasman", "Adriatic", "Aegean", "Ionian",
        "Tyrrhenian", "Marmara", "Azov", "Barents",
        "Labrador", "Sargasso", "Philippine", "Java",
        "Andaman", "Bengal", "Suez", "Hormuz",
        "Capricorn", "Antarctic", "Rio", "Grande",
        "Lawrence", "Fuji", "Mont", "Blanc",
        "Sinai", "Ararat", "Olympus", "Mauna",
        "Kea", "Loa", "Rainier", "Syrian",
        "Canary", "Falkland", "Los", "Angeles",
        "Francisco", "Las", "Vegas", "Sao",
        "Paulo", "de", "Janeiro", "Buenos",
        "Aires", "La", "Paz", "Addis",
        "Ababa", "Dar", "es", "Salaam",
        "Sharm", "Sheikh", "Phnom", "Penh",
        "Kuala", "Lumpur", "Moresby", "Quebec",
        "Novi",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها
        "Jesus", "Christ", "Muhammad", "Moses", "Abraham", "Noah", "Eve", "Mary",
        "Joseph", "Isaac", "Jacob", "Gabriel", "Satan", "Lucifer", "Buddha", "Krishna",
        "Vishnu", "Shiva", "Brahma", "Ganesha", "Jehovah", "Messiah", "Christianity", "Judaism",
        "Buddhism", "Hinduism", "Sikhism", "Jainism", "Taoism", "Confucianism", "Shinto", "Zoroastrianism",
        "Bahai", "Protestant", "Evangelical", "Anglican", "Lutheran", "Methodist", "Baptist", "Presbyterian",
        "Pentecostal", "Mormon", "Adventist", "Coptic", "Sunni", "Shia", "Sufi", "Druze",
        "Yazidi", "Salafi", "Wahhabi", "Sikh", "Zen", "Torah", "Talmud", "Hadith",
        "Gospel", "Psalms", "Genesis", "Exodus", "Vedas", "Gita", "Tripitaka", "Eid",
        "Hajj", "Ashura", "Muharram", "Lent", "Advent", "Epiphany", "Pentecost", "Hanukkah",
        "Passover", "Shabbat", "Diwali", "Holi", "Vesak", "Kaaba", "Bethlehem", "Trinity",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب
        "Bluetooth", "Ethernet", "Medicare", "Medicaid", "Zumba", "CrossFit", "Scrabble", "Monopoly",
        "Lego", "Barbie", "Pokemon", "Minecraft", "Fortnite", "Roblox", "Valorant", "Wordle",
        "Duolingo", "Coursera", "Udemy", "Kwanzaa", "Thanksgiving", "Halloween", "Valentine", "Juneteenth",
        "Sanskrit",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة
        "Nowruz", "Oktoberfest", "Jain", "Taoist", "Confucian", "Zoroastrian", "Amharic", "Somali",
        "Hausa", "Yoruba", "Igbo", "Zulu", "Xhosa", "Afrikaans", "Yiddish", "Esperanto",
        "GitHub", "Huawei", "Xiaomi", "Lenovo", "Sony", "Toyota", "Tesla", "Boeing",
        "Airbus", "UNESCO", "UNICEF", "FIFA",
        "settings", "impulse", "defect", "harmony", "notifications", "speakers", "browsers", "servers", "applications", "connections", "permissions",
        "preferences", "recordings", "developers", "automations", "extensions", "resolutions", "ratings", "translations",
        "followers", "antennas", "printers", "scanners", "trackers", "histories", "configurations", "hackers",
        "sent", "signin", "signup", "hertz", "standby", "USB", "GPS", "NFC",
        "VPN", "URL", "URLs", "PDF", "GIF", "eSIM", "iOS", "macOS",
        "QR", "OTP", "IMEI", "CPU", "GPU", "ROM", "SD", "microSD",
        "GB", "MB", "KB", "TB", "mAh", "SMS", "AI", "5G",
        "4G", "LTE", "Siri", "Bing", "Yahoo", "Dropbox", "iCloud", "OneDrive",
        "Hotmail", "Oppo", "Vivo", "Realme", "OnePlus", "Nokia", "Motorola", "LG",
        "Ubuntu",
        "may",
        // ظروف واختصارات وكلمات عادية ناقصة بلا دوال (aloud ظرف).
        "aloud", "altogether", "could've", "should've", "must've", "might've", "she'll", "they'll",
        "she'd", "where's", "when's", "why's", "how's", "there'll", "that'll", "what'll",
        "mustn't", "sorta", "dunno", "FAQ", "ASAP", "FYI", "BTW", "OMG",
        "IDK", "TBH", "IMO", "HD", "VR", "AR", "HDMI", "VAT",
        "UTC", "GMT", "UAE", "DIY", "max", "ID", "BMI", "nightly",
        "sooner", "repeatedly", "continually", "presently",

    ).distinct() }

    // ------------------------------------------------------------
    // SECTION 3: ADJECTIVES
    // قسم الصفات: أصول الصفات، وكل صفة في دوالها التي تقبلها وتُستخدم فيها فقط.
    // ------------------------------------------------------------
    // ===== قسم الصفات =====
    // صفات قصيرة قابلة للتفضيل بـ er/est.
    // ما يصلح فعلاً أو اسماً وصفة معاً (clean وkind وmagic) لا يُكرر هنا،
    // بل يوضع مرة واحدة في قسم الفعل أو الاسم وتبقى صيغه الوصفية من قوائم دوالها أدناه.
    private val gradableAdjectives: List<String> by lazy { listOf(
        "big", "small", "happy", "quick", "slow", "fast", "hard", "hot",
        "cold", "warm", "cool", "new", "old", "young", "long", "short",
        "high", "low", "strong", "weak", "rich", "poor", "busy", "free",
        "ready", "early", "late", "sad", "hungry", "thirsty", "pretty", "heavy",
        "dark", "bright", "soft", "loud", "quiet", "polite", "simple", "gentle",
        "true", "large", "great", "good", "near", "deep", "wide", "narrow",
        "thick", "thin", "fat", "tall", "full", "empty", "safe", "dangerous",
        "famous", "serious", "important", "different", "similar", "special", "general", "local",
        "normal", "regular", "popular", "necessary", "responsible", "obvious", "previous", "various",
        "curious", "nervous", "jealous", "conscious", "delicious", "anxious", "certain", "possible",
        "whole", "basic", "public", "final", "real", "able", "likely", "aware",
        "afraid", "alive", "alone", "absent", "absolute", "accurate", "actual", "acute",
        "adequate", "appropriate", "approximate", "arbitrary", "artificial", "automatic", "awful", "awkward",
        "bitter", "blank", "bold", "brave", "brief", "brilliant", "broad", "broken",
        "capable", "casual", "cautious", "cheap", "civil", "classic", "clever", "collective",
        "commercial", "common", "compact", "complex", "confident", "consistent", "constant", "content",
        "continuous", "convenient", "conventional", "crazy", "crucial", "cruel", "cute", "damp",
        "deaf", "decent", "definite", "delicate", "democratic", "dense", "dependent", "desperate",
        "difficult", "dim", "direct", "discrete", "distinct", "diverse", "dizzy", "domestic",
        "dominant", "dramatic", "dry", "dull", "eager", "economic", "efficient", "elastic",
        "elegant", "enormous", "enthusiastic", "entire", "equal", "essential", "ethical", "evident",
        "exact", "excellent", "exceptional", "expensive", "explicit", "external", "extreme", "faint",
        "fair", "false", "familiar", "fancy", "fantastic", "favourite", "feeble", "fierce",
        "fine", "first", "fit", "flat", "flexible", "fluent", "fond", "foolish",
        "foreign", "fortunate", "fragile", "frequent", "fresh", "frozen", "furious", "generous",
        "genuine", "glad", "global", "glorious", "gorgeous", "grateful", "greedy", "grim",
        "harsh", "hidden", "holy", "honest", "horrible", "huge", "human", "humble",
        "identical", "idle", "ignorant", "illegal", "immediate", "immense", "impatient", "implicit",
        "impressive", "independent", "individual", "inevitable", "informal", "inherent", "innocent", "innovative",
        "insane", "insecure", "instant", "intellectual", "intelligent", "intense", "intensive", "internal",
        "international", "intimate", "invisible", "ironic", "just", "keen", "known", "lame",
        "last", "lazy", "lean", "legal", "legitimate", "little", "loose", "loyal",
        "mad", "main", "major", "manual", "marginal", "massive", "mental", "mere",
        "merry", "mild", "military", "minor", "miserable", "abnormal", "abrupt", "absurd",
        "abstract", "accessible", "additional", "adventurous", "affectionate", "aggressive", "alternative", "ambitious",
        "ample", "ancient", "annual", "apparent", "arrogant", "artistic", "ashamed", "asleep",
        "athletic", "attentive", "bad", "bare", "bizarre", "black", "blue", "brown",
        "brutal", "childish", "clumsy", "conservative", "contemporary", "courageous", "dead", "double",
        "dumb", "electric", "energetic", "eventual", "extraordinary", "far", "grey", "impossible",
        "improbable", "incredible", "irregular", "irrelevant", "logical", "magnificent", "male", "marvellous",
        "mature", "messy", "mistaken", "modern", "modest", "moist", "mortal", "mysterious",
        "naive", "naked", "nasty", "neat", "negative", "nice", "noble", "nuclear",
        "numerous", "obedient", "odd", "only", "opposite", "optimistic", "ordinary", "organic",
        "other", "outstanding", "overall", "pale", "particular", "passionate", "perfect", "permanent",
        "pessimistic", "pleasant", "positive", "precious", "precise", "pregnant", "premature", "primary",
        "principal", "private", "probable", "profound", "prominent", "proper", "proud", "pure",
        "purple", "radical", "random", "rapid", "rare", "raw", "realistic", "recent",
        "reckless", "relative", "religious", "reluctant", "remote", "ridiculous", "rigid", "ripe",
        "romantic", "rough", "round", "royal", "rude", "rural", "same", "satisfactory",
        "scientific", "secondary", "selfish", "senior", "severe", "shallow", "sharp", "shy",
        "sick", "significant", "silent", "silly", "single", "skilled", "slight", "slim",
        "smart", "smooth", "solid", "sore", "sorry", "sour", "specific", "spicy",
        "stable", "steady", "steep", "stiff", "still", "straight", "strange", "strict",
        "stupid", "substantial", "subtle", "sudden", "super", "sure", "suspicious", "swift",
        "sympathetic", "technical", "temporary", "tender", "tense", "terrible", "thorough", "tidy",
        "tight", "tiny", "tough", "tragic", "transparent", "tremendous", "trustworthy", "ugly",
        "ultimate", "unique", "universal", "urban", "urgent", "usual", "vague", "valid",
        "vast", "vertical", "violent", "virtual", "visible", "vital", "vivid", "vulnerable",
        "weird", "well", "white", "wild", "willing", "wise", "worthwhile", "wrong",
        "yellow", "lone", "elder", "red", "wet", "violet", "green", "pink",
        "golden", "soggy", "bland", "stale", "rotten", "crisp", "blunt", "square",
        "crooked", "plump", "chubby", "muscular", "bald", "spiky", "teenage", "gloomy",
        "grumpy", "sociable", "dishonest", "sincere", "disloyal", "stingy", "tolerant", "intolerant",
        "lenient", "diligent", "humorous", "witty", "handsome", "ill", "drowsy", "sober",
        "mute", "envious", "superb", "splendid", "fake", "former", "punctual", "prompt",
        "gradual", "sufficient", "scarce", "abundant", "sparse", "hollow", "coarse", "greasy",
        "muddy", "sandy", "icy", "foggy", "frosty", "humid", "opaque", "yummy",
        "northern", "southern", "eastern", "western", "upper", "inner", "outer", "front",
        "left", "nearby", "distant", "indoor", "outdoor", "luxurious", "filthy", "impure",
        "sensible", "illogical", "irrational", "sane", "impolite", "outgoing", "inactive", "mighty",
        "obese", "overweight", "even", "triangular", "rectangular", "horizontal", "diagonal", "parallel",
        "stuck", "lukewarm", "fragrant", "stinky", "antique", "immature", "eternal", "infrequent",
        "atypical", "indefinite", "ambiguous", "incorrect", "inaccurate", "incomplete", "total", "triple",
        "multiple", "extra", "inadequate", "insufficient", "giant", "miniature", "creamy", "crunchy",
        "chewy", "edible", "inedible", "silky", "numb", "stubborn", "insensitive", "indecisive",
        "progressive", "ineffective", "inefficient", "deficient", "gracious", "vicious", "tedious", "fabulous",
        "tropical", "ethnic", "historic", "patriotic", "compulsory", "mandatory", "voluntary", "imaginary",
        "legendary", "literary", "relevant", "moderate", "fashionable", "vacant", "alike", "due",
        "concrete", "deliberate", "dissimilar", "contrary", "subsequent", "supreme", "insignificant", "trivial",
        "inaccessible", "inconvenient", "inappropriate", "improper", "imperfect", "incapable", "irresponsible", "immoral",
        "inhuman", "next", "fun", "academic", "mutual", "lush", "portable", "electronic",
        "digital", "durable", "sturdy", "robust", "overnight", "overdue", "newborn", "gay",
        "bankrupt", "profitable", "allergic", "chronic", "immune", "frank", "indirect", "disobedient",
        "rebellious", "stylish", "trendy", "scruffy", "shabby", "glamorous", "nutritious", "vegetarian",
        "itchy", "sustainable", "renewable", "recyclable", "fleshy", "bushy", "slender", "cosy",
        "spacious", "rusty", "glossy", "sparkly", "fuzzy", "fluffy", "spongy", "waxy",
        "grainy", "lumpy", "knowledgeable", "literate", "illiterate", "bilingual", "multilingual", "liberal",
        "secular", "divine", "sacred", "evil", "wicked", "invalid", "festive", "naughty",
        "bossy", "homesick", "sarcastic", "hilarious", "poetic", "sentimental", "nostalgic", "dynamic",
        "online", "offline", "mobile", "waterproof", "everyday", "furry", "translucent", "matte",
        "drab", "wily", "devious", "altruistic", "benevolent", "colossal", "minuscule", "copious",
        "oblique", "cubic", "spiral", "jagged", "lofty", "sunken", "faraway", "offshore",
        "provincial", "peripheral", "foremost", "transient", "perennial", "prehistoric", "bogus", "phony",
        "pristine", "atrocious", "obnoxious", "wretched", "lonesome", "strenuous", "painstaking", "meticulous",
        "intricate", "impractical", "plausible", "tentative", "provisional", "hypothetical", "tangible", "fanatical",
        "several", "federal", "past", "third", "latter", "fourth", "fifth", "adjacent",
        "authentic", "grand", "gross", "drunk", "lost", "bent", "bound", "apt",
        "prone", "liable", "exempt", "sheer", "void", "nude", "utmost", "prime",
        "consecutive", "simultaneous", "upcoming", "ongoing", "finite", "infinite", "obscure", "equivalent",
        "coherent", "concise", "candid", "earnest", "solemn", "grave", "stern", "sceptical",
        "cynical", "pragmatic", "monotonous", "frail", "audible", "inaudible", "blurry", "arid",
        "distinctive", "drastic", "hostile", "obligatory", "underground", "unlike", "chaotic", "idealistic",
        "anonymous", "unanimous", "written", "spoken", "oral", "literal", "symbolic", "controversial",
        "racist", "sexist", "terrorist", "serene", "tranquil", "frantic", "brisk", "hasty",
        "tardy", "amicable", "cordial", "jolly", "bleak", "dreary", "tiresome", "bulky",
        "petite", "lethal", "fertile", "sterile", "masculine", "feminine", "juvenile", "adolescent",
        "toxic", "brittle", "wooden", "ceramic", "marble", "velvet", "linen", "beige",
        "blond", "astute", "shrewd", "savvy", "cunning", "sly", "sneaky", "crafty",
        "gullible", "sluggish", "lethargic", "perky", "mellow", "easygoing", "carefree", "impartial",
        "neutral", "insincere", "discreet", "diplomatic", "crude", "vulgar", "savage", "ruthless",
        "compassionate", "empathetic", "considerate", "inconsiderate", "observant", "vigilant", "wary", "prudent",
        "rash", "spontaneous", "involuntary", "hardworking", "gigantic", "microscopic", "cramped", "meagre",
        "scant", "scanty", "lavish", "extravagant", "frugal", "thrifty", "dear", "oval",
        "spherical", "perpendicular", "superficial", "inland", "overseas", "indigenous", "exotic", "continental",
        "suburban", "metropolitan", "municipal", "civic", "worldwide", "nationwide", "rear", "belated",
        "momentary", "immortal", "medieval", "counterfeit", "terrific", "awesome", "spectacular", "sensational",
        "phenomenal", "eminent", "renowned", "impeccable", "pathetic", "negligible", "petty", "paramount",
        "solitary", "feasible", "credible", "dubious", "hesitant", "tribal", "hereditary", "genetic",
        "innate", "intrinsic", "illegitimate", "ritual", "orthodox", "constitutional", "bureaucratic", "colonial",
        "sovereign", "fiscal", "retail", "corporate", "lucrative", "affluent", "stagnant", "lunar",
        "thermal", "atomic", "statistical", "dental", "therapeutic", "nutritional", "vegan", "homemade",
        "handmade", "complimentary", "husky", "illegible", "ambivalent", "apathetic", "apologetic", "charismatic",
        "ecstatic", "desolate", "broke", "immaculate", "grubby", "grimy", "gritty", "flaky",
        "tacky", "pungent", "radiant", "vibrant", "shrill", "linguistic", "empirical", "experimental",
        "analytical", "devout", "pious", "agnostic", "militant", "unruly", "rowdy", "boisterous",
        "turbulent", "jittery", "uptight", "hysterical", "neurotic", "paranoid", "acid", "amateur",
        "backward", "breezy", "amiable", "straightforward", "viable", "adamant", "adept", "agile",
        "alien", "lucid", "rustic", "stringent", "sublime", "succinct", "tacit", "vile",
        "eligible", "susceptible", "redundant", "persistent", "resistant", "prevalent", "mythical", "fictional",
        "sixth", "seventh", "eighth", "ninth", "tenth", "premier", "forthcoming", "temperate",
        "genial", "sulky", "sullen", "morose", "glum", "dismal", "hefty",
        "chunky", "queasy", "swollen", "barren", "potent", "impotent", "tangy", "nutty",
        "mouldy", "musty", "rancid", "gray", "better", "best", "worse", "worst",
        "farther", "further", "farthest", "furthest", "many", "few", "much", "more",
        "most", "less", "least", "enough", "another", "teal", "maroon", "turquoise",
        "magenta", "lavender", "brunette", "overcast", "timid", "vain", "courteous", "peculiar",
        "intact", "adverse", "marine", "objective", "subjective", "static", "synthetic", "superior",
        "inferior", "intermediate", "novice", "excess", "captive", "notable", "notorious", "infamous",
        "competent", "negligent", "insistent", "accountable", "uncomfortable", "unsuitable", "unavailable", "ineligible",
        "incompetent", "talented", "gifted", "intermittent", "countless", "humane", "mischievous", "honourable",
        "prosperous", "unsuccessful", "mediocre", "unbelievable", "questionable", "unhelpful", "advantageous", "incomparable",
        "autonomous", "pertinent", "noteworthy", "unlawful", "vigorous", "victorious", "disastrous", "outrageous",
        "poisonous", "hazardous", "eccentric", "heroic", "iconic", "magnetic", "majestic", "systematic",
        "strategic", "customary", "monetary", "complementary", "supplementary", "nonstop", "nonprofit", "overactive",
        "underage", "undercover", "underwater", "uphill", "downhill", "upstairs", "downstairs", "inside",
        "outside", "upfront", "upbeat", "widespread", "lifelong", "firsthand", "secondhand", "seasick",
        "carsick", "contagious", "infectious", "nauseous", "wholesome", "troublesome", "fearsome", "gruesome",
        "inward", "outward", "upward", "downward", "clockwise", "anticlockwise", "childlike", "lifelike",
        "businesslike", "ladylike", "warlike", "reddish", "greenish", "bluish", "yellowish", "greyish",
        "brownish", "pinkish", "purplish", "blackish", "whitish", "woollen", "brazen", "docile",
        "futile", "tactile", "versatile", "volatile", "exquisite", "subordinate", "degenerate", "verbose",
        "grandiose", "servile", "aesthetic", "picturesque", "revolutionary", "selfless", "resolute", "unreasonable",
        "unreliable", "virtuous", "triumphant", "defiant", "compliant", "flamboyant", "exuberant", "proficient",
        "executive", "favourable", "memorable", "noticeable", "preferable", "recognisable", "understandable", "wearable",
        "adjustable", "admirable", "agreeable", "applicable", "bearable", "charitable", "compatible", "convertible",
        "disposable", "foreseeable", "forgivable", "identifiable", "imaginable", "immutable", "impassable", "inexcusable",
        "inexplicable", "inflexible", "inhospitable", "insatiable", "inseparable", "intangible", "intelligible", "interchangeable",
        "intolerable", "invincible", "invulnerable", "irreconcilable", "irreplaceable", "irresistible", "irreversible", "irrevocable",
        "justifiable", "legible", "liveable", "navigable", "negotiable", "observable", "passable", "payable",
        "perceptible", "permissible", "predictable", "recoverable", "tertiary", "requisite",
        "vintage", "retro", "feverish", "bloated", "constipated", "frizzy", "takeaway", "windproof",
        "padded", "creased", "introverted", "extroverted", "cowardly", "underweight", "fatigued", "tart",
        "gooey", "succulent", "draughty", "dingy", "downtown", "congested", "pastel", "polar",
        "extinct", "venomous", "nocturnal", "prior", "obsolete", "handheld", "robotic", "olympic",
        "overpriced", "savoury", "appetizing", "tepid", "aromatic", "parched", "lilac", "ivory",
        "burgundy", "khaki", "blonde", "hazel", "amber", "emerald", "ruby", "crimson",
        "scarlet", "famished", "ravenous", "rundown", "groggy", "nimble", "elated", "melancholy",
        "uneasy", "bipolar", "lovesick", "airsick", "mammoth", "monstrous", "primitive", "outdated",
        "resilient", "slack", "taut", "thunderous", "fuchsia", "mauve", "indigo", "peckish",
        "coy", "meek", "manic", "sheepish", "wistful", "diabetic", "asthmatic", "epileptic",
        "arthritic", "malnourished", "flabby", "gaunt", "stout", "burly", "lanky", "scrumptious",
        "mouthwatering", "appetising", "tasty", "funny",
            "sweltering", "balmy", "blustery", "placid", "fizzy", "revolting", "snug", "symmetrical",
        "topaz", "opal", "livid", "downcast", "irate", "jubilant", "despondent", "indignant",
        "euphoric", "apprehensive", "buoyant", "quarrelsome", "cranky", "argumentative", "bemused", "irritable",
        "prickly", "contemptuous", "awestruck", "repentant", "malicious", "vindictive", "barbaric", "inhumane",
        "steadfast", "tenacious", "wilful", "perilous", "burnt", "alcoholic", "nonalcoholic", "sombre",
        "ablaze", "aglow", "afire", "cyan", "azure", "cobalt",
            "acidic", "birdlike", "byzantine", "sleazy", "acrid", "blameworthy", "cacophonous", "grungy",
        "advisory", "blasphemous", "cadaverous", "ragged", "aloof", "blatant", "calamitous", "tattered",
        "alpha", "blazing", "callous", "threadbare", "ancestral", "bleary", "callow", "checkered",
        "anguished", "blemished", "caloric", "plaid", "antagonistic", "blithe", "cancerous", "paisley",
        "aquatic", "bloodcurdling", "canine", "geometric", "archaic", "bloodshot", "canonical", "sequined",
        "ardent", "bloodstained", "cantankerous", "beaded", "assorted", "bloodthirsty", "capacious", "spiked",
        "astonishing", "blotchy", "capricious", "tasseled", "asymmetrical", "bluesy", "cardiac", "ruffled",
        "atmospheric", "bodacious", "carnal", "insulated", "auspicious", "bohemian", "carnivorous", "unlined",
        "austere", "bombastic", "cartoonish", "reversible", "authoritarian", "bonny", "cascading", "zippered",
        "averse", "bookish", "catastrophic", "thrilled", "avid", "booming", "catatonic", "jovial",
        "babyish", "boorish", "daft", "gratified", "baleful", "boozy", "dampish", "indebted",
        "barbed", "born", "Danish", "stunning", "baroque", "bosomy", "dank", "captivating",
        "bawdy", "bothersome", "dapper", "hypnotic", "beatific", "bourgeois", "enraged", "spellbinding",
        "bedraggled", "bovine", "outraged", "breathtaking", "befuddled", "bowlegged", "shaggy", "resplendent",
        "beguiling", "boyish", "sloppy", "luminous", "behavioral", "brackish", "slovenly", "shimmering",
        "beleaguered", "brash", "unkempt", "glistening", "belligerent", "bratty", "disheveled", "gleaming",
        "beloved", "breakneck", "saggy", "burnished", "benign", "broadminded", "droopy", "somber",
        "bereaved", "brokenhearted", "shriveled", "deplorable", "bereft", "bronchial", "moldy", "lamentable",
        "besotted", "brooding", "mildewy", "unlucky", "bespoke", "broody",
            "amphibious",
        // أديان وأشياءها: أسماء علم وأعياد وكتب بلا تصريف، وعامة في دوالها
        "impious", "reverent", "irreverent", "occult", "supernatural", "paranormal", "celestial", "ecumenical",
        "interfaith", "ascetic", "monastic", "pastoral", "mystical", "prophetic", "messianic", "dogmatic",
        "theological", "scriptural", "biblical", "quranic", "monotheistic", "polytheistic", "atheistic", "theistic",
        "shamanic",
        // مجالات يومية وعلمية ومهن وأطعمة وأمراض وأسماء برامج وألعاب
        "cozy", "creepy", "cuddly", "dainty", "deadly", "dire", "eerie", "eloquent",
        "elusive", "enigmatic", "epic", "erratic", "evasive", "excessive", "exemplary", "covert",
        "exhilarating", "acoustic", "angular", "banal", "berserk", "binary", "bodily", "burdensome",
        "cagey", "contingent", "contrite", "convex", "chic", "chipper", "cosmic", "clandestine",
        "clammy", "clownish", "clunky", "cogent", "cohesive", "collateral", "comatose", "communist",
        "composite", "concave", "concurrent", "congenial", "congenital", "conscientious", "consensual", "consonant",
        "conspicuous", "contiguous",
        // مجتمع وسياسة واقتصاد ولغات وشركات وأفعال وصفات مستعملة
        "cognitive", "collaborative", "conditional", "contentious", "consultative", "cryptic", "culinary", "cumbersome",
        "cyclical", "deceptive", "definitive", "delinquent", "delirious", "delusional", "demure", "detrimental",
        "deviant", "dexterous", "didactic", "diffident", "disadvantageous", "disciplinary", "discordant", "alkaline",
        "alpine", "ambient", "amenable", "arduous", "asymmetric", "audacious", "bicultural", "biennial",
        "bigoted", "bipartisan", "bisexual", "botanical", "bridal", "brusque", "budgetary", "bulletproof",
        "haptic", "incognito", "muted", "assistive", "regulatory", "dual", "beta",
        "faux",
        // صفات ناقصة بلا دوال إضافية (menstrual/herbal صفتان).
        "unlimited", "prepaid", "postpaid", "menstrual", "herbal", "unread", "seen", "fullscreen",
        "neural", "savory", "lightweight", "oversized", "impending", "mountainous", "rechargeable",

    ).distinct() }

    // ------------------------------------------------------------
    // Adjectives taking comparative -er and superlative -est
    // صفات قصيرة قابلة للتفضيل بـ er وest فقط؛ الطويلة بلا تفضيل ملتصق.
    // ------------------------------------------------------------
    // صفات التفضيل بـ er/est فقط، لا الطويلة التي تأخذ more/most.
    private val erEstAdjectives: Set<String> by lazy { setOf(
        "big", "small", "happy", "quick", "slow", "fast", "hard", "hot",
        "cold", "warm", "cool", "new", "old", "young", "long", "short",
        "high", "low", "strong", "weak", "rich", "poor", "clean", "busy",
        "free", "ready", "early", "late", "sad", "hungry", "thirsty", "pretty",
        "heavy", "light", "dark", "bright", "soft", "loud", "quiet", "polite",
        "simple", "gentle", "large", "great", "near", "deep", "wide", "narrow",
        "thick", "thin", "fat", "tall", "full", "empty", "safe", "brave",
        "brief", "broad", "calm", "cheap", "clear", "clever", "close", "cruel",
        "cute", "damp", "dry", "dull", "fair", "fierce", "fine", "firm",
        "flat", "fond", "fresh", "glad", "grim", "harsh", "kind", "lame",
        "lean", "mad", "mild", "true", "bare", "black", "blue",
        "brown", "clumsy", "dumb", "grey", "messy", "moist", "nasty", "neat",
        "nice", "noble", "odd", "pale", "proud", "pure", "rare", "raw",
        "ripe", "rough", "round", "rude", "shallow", "sharp", "shy",
        "sick", "silly", "slight", "slim", "smart", "smooth", "sore", "sorry",
        "sour", "spicy", "steady", "steep", "stiff", "straight", "strange",
        "strict", "stupid", "subtle", "sure", "swift", "tense", "tidy", "tight",
        "tiny", "tough", "ugly", "vague", "vast", "weird", "white", "wild",
        "wise", "yellow", "red", "wet", "green", "pink", "soggy", "bland",
        "stale", "crisp", "blunt", "square", "plump", "chubby", "bald", "spiky",
        "gloomy", "grumpy", "stingy", "witty", "drowsy", 
        "scarce", "sparse", "hollow", "coarse", "greasy", "muddy", "sandy", "icy",
        "foggy", "frosty", "yummy", "filthy", "sane", "mighty", "stinky", "creamy",
        "crunchy", "chewy", "silky", "lush", "sturdy", "gay", "frank", "trendy",
        "scruffy", "shabby", "itchy", "fleshy", "bushy", "cosy", "rusty",
        "glossy", "sparkly", "fuzzy", "fluffy", "spongy", "waxy", "grainy", "lumpy",
        "wicked", "naughty", "bossy", "furry", "drab", "wily",
        "lofty", "phony", "grand", "gross", "drunk", 
        "grave", "stern", "frail",
        "blurry", "arid", "brisk", "hasty", "jolly", "bleak",
        "dreary", "bulky", "blond", "shrewd", "savvy", "sly", "sneaky",
        "crafty", "perky", "mellow", "crude", "wary", "rash", 
        "scanty", "thrifty", "dear", "petty", "husky", "grubby", "grimy", "gritty",
        "flaky", "tacky", "shrill", "rowdy", "jittery", "breezy", "vile",
        "sulky", "glum", "hefty", "chunky", "queasy", "tangy",
        "nutty", "mouldy", "musty", "gray", "few", "vain",
        "tart", "frizzy", "dingy", "draughty", "groggy", "nimble", "uneasy", "slack",
        "taut", "coy", "meek", "flabby", "gaunt", "stout", "burly", "lanky",
        "tasty", "funny",
            "balmy", "fizzy", "snug", "cranky", "prickly",
            "sleazy", "bleary", 
        "bonny", "daft", "boozy", "dank",
        "bawdy", "shaggy", "sloppy", "brash", "bratty", "saggy", 
        "droopy", "moldy",
        "achy", "airy", "angry", "bitter", "blank", "blind", "bloody", "blotchy",
        "bluesy", "bold", "bony", "bouncy", "brainy", "broody", "bubbly", "bumpy",
        "cagey", "catchy", "chatty", "cheeky", "cheery", "cheesy", "chic", "chilly",
        "choosy", "clammy", "classy", "clingy", "cloudy", "clunky", "common", "cozy",
        "crazy", "creepy", "crinkly", "cuddly", "curly", "curvy", "dainty", "deadly",
        "deaf", "dense", "dim", "dire", "dirty", "dizzy", "dreamy", "dressy",
        "dusky", "dusty", "earthy", "easy", "edgy", "eerie", "faint", "fancy",
        "fatty", "faulty", "feeble", "fiery", "fishy", "fit", "foamy", "frothy",
        "fruity", "fussy", "glassy", "gooey", "grassy", "greedy", "groovy", "grungy",
        "guilty", "hairy", "handy", "heady", "healthy", "hearty", "hilly", "holy",
        "homely", "huge", "humble", "idle", "jerky", "juicy", "jumpy", "keen",
        "knobby", "lazy", "lengthy", "little", "lively", "loopy", "loose", "lovely",
        "lucky", "merry", "milky", "minty", "moody", "needy", "noisy", "nosy",
        "oily", "pasty", "patchy", "picky", "piggy", "pimply", "pricey", "pushy",
        "rainy", "risky", "rocky", "roomy", "rosy", "runny", "salty", "saucy",
        "scabby", "scaly", "scary", "seedy", "severe", "shaky", "shiny", "skinny",
        "sleepy", "slimy", "slippery", "smelly", "smoky", "snappy", "snoopy", "snowy",
        "sooty", "speedy", "spotty", "springy", "stagy", "starry", "steely", "sticky",
        "still", "stony", "stormy", "streaky", "stripy", "stuffy", "sugary", "sunny",
        "swampy", "sweaty", "tender", "toothy", "touchy", "tricky", "twitchy", "unlucky",
        "warty", "watery", "wavy", "wealthy", "weary", "webby", "weighty", "windy",
        "wintry", "woody", "woolly", "worthy", "wrinkly",

    ) }

    // ------------------------------------------------------------
    // Adjectives taking adverb -ly suffix
    // صفات تقبل لاحقة ly ظرفاً وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // صفات تقبل ly ظرفاً وتُستخدم به.
    private val lyAdjectives: Set<String> by lazy { setOf(
        "quick", "happy", "slow", "sad", "heavy", "light", "bright", "soft",
        "loud", "quiet", "polite", "simple", "gentle", "true", "whole", "basic",
        "public", "possible", "important", "different", "similar",
        "special", "general", "local", "normal", "regular", "popular", "necessary", "dangerous",
        "serious", "obvious", "previous", "various", "famous", "curious", "nervous", "jealous",
        "conscious", "delicious", "anxious", "strong", "weak", "clean", "busy", "free",
        "ready", "deep", "wide", "safe", "full",
        "empty", "absolute", "accurate", "active", "actual", "acute", "adequate", "appropriate",
        "approximate", "arbitrary", "artificial", "automatic", "awful", "bitter", "blank",
        "blind", "bold", "brave", "brief", "brilliant", "broad", "calm", "capable",
        "casual", "cautious", "cheap", "civil", "classic", "clear", "clever", "close",
        "collective", "commercial", "common", "complete", "complex", "comprehensive", "confident", "consistent",
        "constant", "continuous", "convenient", "conventional", "correct", "creative", "crucial", "cruel",
        "current", "decent", "definite", "delicate", "democratic", "dense", "dependent", "desperate",
        "difficult", "direct", "distinct", "diverse", "domestic", "dominant", "dramatic", "dry",
        "eager", "economic", "effective", "efficient", "elegant", "enormous", "enthusiastic", "entire",
        "equal", "essential", "ethical", "evident", "exact", "excellent", "exceptional", "exclusive",
        "expensive", "explicit", "extensive", "external", "extreme", "fair", "false", "familiar",
        "fantastic", "fierce", "fine", "firm", "first", "flexible", "fluent",
        "foolish", "foreign", "fortunate", "frequent", "fresh", "furious", "generous", "genuine",
        "glad", "global", "glorious", "grateful", "greedy", "grim", "harsh", "honest",
        "horrible", "huge", "human", "humble", "identical", "ignorant", "illegal", "immediate",
        "immense", "impatient", "implicit", "impressive", "abnormal", "abrupt", "absurd", "abstract",
        "accessible", "additional", "administrative", "adventurous", "affectionate", "aggressive", "alternative", "ambitious",
        "ample", "annual", "apparent", "arrogant", "artistic", "athletic", "attentive", "bad",
        "bizarre", "brutal", "childish", "clumsy", "competitive", "conservative", "courageous", "decisive",
        "defensive", "double", "electric", "energetic", "eventual", "extraordinary", "impossible",
        "improbable", "incredible", "irregular", "irrelevant", "logical", "magnificent", "marvellous", "mature",
        "messy", "mistaken", "modest", "mortal", "mysterious", "naive", "naked",
        "nasty", "neat", "negative", "nice", "noble", "obedient", "odd",
        "offensive", "optimistic", "ordinary", "organic", "outstanding", "pale", "particular", "passionate",
        "passive", "perfect", "permanent", "pessimistic", "pleasant", "positive", "precious", "precise",
        "premature", "primary", "principal", "private", "probable", "productive", "profound", "prominent",
        "proper", "protective", "proud", "pure", "radical", "random", "rapid", "rare",
        "realistic", "recent", "reckless", "relative", "religious", "reluctant", "remote",
        "ridiculous", "rigid", "romantic", "rough", "round", "royal", "rude",
        "satisfactory", "scientific", "secondary", "secure", "selfish", "sensitive", "separate", "severe",
        "shallow", "sharp", "significant", "silent", "silly", "slight", "slim",
        "smart", "smooth", "solid", "sour", "specific", "stable",
        "steady", "steep", "stiff", "strange", "strict", "stupid", "substantial", "subtle",
        "sudden", "suspicious", "swift", "sympathetic", "technical", "temporary", "tender",
        "tense", "terrible", "thorough", "tidy", "tight", "tragic", "transparent", "tremendous",
        "ultimate", "unique", "universal", "urgent", "usual", "vague", "valid", "vast",
        "vertical", "violent", "virtual", "visible", "vital", "vivid", "vulnerable", "weird",
        "wild", "willing", "wise", "wrong", "cost", "day", "friend", "live",
        "lone", "love", "curl", "elder", "bland", "crisp", "blunt",
        "square", "crooked", "gloomy", "grumpy", "dishonest", "sincere", "disloyal", "stingy",
        "tolerant", "intolerant", "lenient", "diligent", "imaginative", "humorous", "witty", "handsome",
        "drowsy", "sober", "mute", "envious", "superb", "splendid", "former", "punctual",
        "prompt", "gradual", "sufficient", "abundant", "sparse", "coarse", "icy",
        "distant", "luxurious", "filthy", "sensible", "illogical",
        "irrational", "sane", "impolite", "inactive", "mighty", "even", "horizontal", "diagonal",
        "immature", "eternal", "infrequent", "atypical", "indefinite", "ambiguous", "incorrect",
        "inaccurate", "incomplete", "total", "inadequate", "insufficient", "numb", "stubborn", "insensitive",
        "supportive", "expressive", "inclusive", "indecisive", "progressive", "ineffective", "inefficient", "deficient",
        "gracious", "vicious", "tedious", "fabulous", "ethnic", "historic", "patriotic", "compulsory",
        "voluntary", "relevant", "moderate", "fashionable", "vacant", "concrete", "deliberate", "dissimilar",
        "subsequent", "supreme", "insignificant", "trivial", "inconvenient", "inappropriate", "improper", "imperfect",
        "irresponsible", "immoral", "inhuman", "academic", "mutual", "electronic", "digital",
        "sturdy", "robust", "profitable", "chronic", "frank", "indirect", "secretive", "assertive",
        "submissive", "disobedient", "rebellious", "stylish", "trendy", "scruffy", "shabby", "glamorous",
        "sustainable", "cosy", "spacious", "knowledgeable",
        "liberal", "divine", "evil", "wicked", "naughty",
        "possessive", "sarcastic", "hilarious", "poetic", "sentimental", "nostalgic", "dynamic",
        "devious", "altruistic", "benevolent", "colossal", "copious", "oblique",
        "lofty", "provincial", "peripheral", "transient", "perennial", "atrocious",
        "obnoxious", "wretched", "strenuous", "painstaking", "meticulous", "intricate", "impractical", "plausible",
        "tentative", "provisional", "hypothetical", "tangible", "fanatical", "federal", "third", "authentic",
        "grand", "gross", "apt", "consecutive", "simultaneous", "infinite", "obscure",
        "equivalent", "coherent", "concise", "candid", "earnest", "solemn", "grave", "stern",
        "sceptical", "cynical", "pragmatic", "monotonous", "audible", "inaudible", "blurry", "arid",
        "distinctive", "drastic", "obligatory", "chaotic", "idealistic", "anonymous", "unanimous", "oral",
        "literal", "symbolic", "controversial", "serene", "tranquil", "frantic", "brisk", "hasty",
        "amicable", "cordial", "bleak", "dreary", "lethal", 
        "wooden", "astute", "shrewd", "cunning", "sly", "sneaky", "crafty",
        "sluggish", "lethargic", "impartial", "neutral", "insincere", "discreet", "diplomatic",
        "crude", "vulgar", "savage", "ruthless", "compassionate", "empathetic", "considerate", "inconsiderate",
        "observant", "vigilant", "wary", "prudent", "rash", "spontaneous", "involuntary", 
        "microscopic", "scanty", "lavish", "extravagant", "frugal", "dear", "spherical",
        "superficial", "exotic", "belated", "momentary", "terrific",
        "awesome", "spectacular", "sensational", "phenomenal", "eminent", "impeccable", "pathetic", "negligible",
        "petty", "credible", "dubious", "hesitant", "genetic", "innate", "intrinsic",
        "illegitimate", "ritual", "constitutional", "bureaucratic", "fiscal", "lucrative", 
        "thermal", "statistical", "therapeutic", "nutritional", "husky", "ambivalent", "apathetic", "apologetic",
        "charismatic", "ecstatic", "desolate", "immaculate", 
        "pungent", "radiant", "vibrant", "shrill", "linguistic", "empirical", "experimental",
        "analytical", "devout", "pious", "militant", "boisterous", "turbulent", "hysterical",
        "breezy", "amiable", "straightforward", "adamant", "adept", "lucid",
        "stringent", "sublime", "succinct", "tacit", "redundant", "persistent",
        "resistant", "prevalent", "mythical", "fictional", "temperate", "genial", "sulky", "sullen",
        "morose", "glum", "dismal", "potent", "impotent", "timid", "vain",
        "courteous", "peculiar", "adverse", "objective", "subjective", "static", "synthetic", "notable",
        "notorious", "infamous", "competent", "negligent", "insistent", "uncomfortable", "unsuitable", "incompetent",
        "intermittent", "figurative", "comparative", "humane", "impulsive", "mischievous", "honourable",
        "prosperous", "unsuccessful", "unbelievable", "questionable", "unhelpful", "advantageous", "incomparable", "autonomous",
        "pertinent", "unlawful", "vigorous", "victorious", "disastrous", "outrageous", "poisonous", "hazardous",
        "eccentric", "heroic", "iconic", "magnetic", "majestic", "systematic", "strategic", "customary",
        "contagious", "infectious", "wholesome", 
        "gruesome", "inward", "outward", "upward", "downward", "brazen", 
        "exquisite", "verbose", "grandiose", 
        "aesthetic", "picturesque", "revolutionary", "selfless", "resolute", "unreasonable", "unreliable", "virtuous",
        "triumphant", "defiant", "compliant", "flamboyant", "exuberant", "proficient", "constructive", "descriptive",
        "inventive", "persuasive", "reflective", "responsive", "selective", "communicative", "informative", "authoritative",
        "repetitive", "addictive", "destructive", "instructive", "defective", "respective", "prospective", "legislative",
        "favourable", "memorable", "noticeable", "preferable", "recognisable", "understandable", "admirable", "agreeable",
        "bearable", "charitable", "compatible", "foreseeable", "forgivable", "identifiable", "imaginable", "immutable",
        "inexcusable", "inexplicable", "inflexible", "inhospitable", "insatiable", "inseparable", "intangible",
        "intelligible", "interchangeable", "intolerable", "invincible", "irreconcilable", "irreplaceable", "irresistible",
        "irreversible", "irrevocable", "justifiable", "legible", "observable", "passable", "perceptible", "permissible",
        "predictable", "week", "month", "year", "hour",
        "feverish", "tart", "venomous", "robotic", "appetizing",
        "aromatic", "ravenous", "groggy", "nimble", "elated", "uneasy", "monstrous",
        "primitive", "resilient", "slack", "taut", "thunderous", "coy", "meek", "manic",
        "sheepish", "wistful", "stout", "appetising", 
        "funny",
            "sweltering", "placid", "revolting", "snug", "symmetrical",
        "irate", "despondent", "indignant", "euphoric", "apprehensive", "buoyant", 
        "cranky", "argumentative", "bemused", "irritable", "malicious", "vindictive", "barbaric",
        "inhumane", "steadfast", "tenacious", "wilful", "perilous", 
            "sleazy", "acrid", 
        "blasphemous", "ragged", "aloof", "blatant", "calamitous", "blazing",
        "callous", "ancestral", "bleary", 
        "antagonistic", "blithe", "cancerous", 
        "geometric", "archaic", "canonical", "ardent", 
        "cantankerous", "astonishing", "capricious",
        "asymmetrical", "atmospheric", 
        "auspicious", "austere", "bombastic", 
        "bonny", "bookish", "catastrophic",
        "avid", "jovial", "boorish", "daft",
        "baleful", "stunning", 
        "captivating", "bawdy", "bothersome", "dapper", "hypnotic", 
        "spellbinding", "breathtaking", 
        "resplendent", "beguiling", "boyish", "sloppy", "luminous", "behavioral",
        "brash", "belligerent",
        "benign",
        "somber", "deplorable", 
        "lamentable", "brooding", "unlucky",
        "abusive", "acceptable", "accidental", "accountable", "acid", "acoustic", "adaptable", "adaptive",
        "adjacent", "adjustable", "adolescent", "adorable", "affirmative", "affordable", "agnostic", "agricultural",
        "airy", "alcoholic", "alkaline", "allergic", "alphabetical", "alpine", "ambient", "amenable",
        "angry", "angular", "applicable", "appreciative", "arduous", "artless", "ascetic", "ashamed",
        "assignable", "asymmetric", "atheistic", "atomic", "attainable", "attractive", "audacious", "autumnal",
        "available", "avoidable", "awkward", "backward", "bald", "banal", "bare", "barren",
        "beautiful", "behavioural", "believable", "beneficial", "biblical", "bicultural", "biennial", "bigoted",
        "bilingual", "biological", "bisexual", "blissful", "bloated", "bloodless", "bloody", "boastful",
        "bogus", "boneless", "botanical", "bouncy", "bountiful", "brainless", "breathless", "brusque",
        "burdensome", "bushy", "cagey", "carefree", "careful", "careless", "categorical", "celestial",
        "central", "ceremonial", "changeable", "characterless", "chatty", "cheeky", "cheerful", "cheery",
        "cheesy", "chemical", "chic", "childless", "chunky", "circular", "circumstantial", "civic",
        "clammy", "clandestine", "classical", "classless", "classy", "clerical", "clinical", "cloudy",
        "clownish", "clueless", "clunky", "cogent", "cognitive", "cohesive", "cold", "collaborative",
        "collateral", "colonial", "colourful", "colourless", "comfortable", "comfortless", "comical", "communal",
        "compact", "comparable", "complimentary", "composite", "concave", "conceivable", "conceptual", "conclusive",
        "concurrent", "conditional", "confidential", "congenial", "congenital", "congressional", "conscientious", "consensual",
        "considerable", "consonant", "conspicuous", "constipated", "consultative", "contemptuous", "contentious", "contextual",
        "contiguous", "contingent", "contrary", "contrite", "convertible", "convex", "cool", "cooperative",
        "corporate", "cosmic", "countable", "counterfeit", "covert", "cozy", "cramped", "crazy",
        "creamy", "creepy", "criminal", "critical", "crunchy", "cryptic", "cubic", "culinary",
        "cultural", "cumbersome", "cute", "cyclical", "dainty", "deathless", "deceitful", "deceptive",
        "decorative", "defenceless", "defenseless", "definitive", "deliberative", "delightful", "delinquent", "delirious",
        "delusional", "demonstrative", "demure", "dental", "departmental", "dependable", "desirable", "detrimental",
        "developmental", "deviant", "dexterous", "diagnostic", "didactic", "differential", "diffident", "dim",
        "dimensional", "diminutive", "dire", "directional", "dirty", "disadvantageous", "disciplinary", "discordant",
        "discrete", "disgraceful", "dismissive", "disposable", "divisive", "dizzy", "dogmatic", "doubtful",
        "doubtless", "draughty", "dreadful", "dreamless", "dreamy", "dull", "durable", "dusky",
        "dusty", "dutiful", "earthy", "easy", "economical", "ecumenical", "edgeless", "edgy",
        "editorial", "educational", "eerie", "effortless", "eighth", "elastic", "elective", "electoral",
        "electrical", "elementary", "eligible", "eloquent", "elusive", "emotional", "emotionless", "emphatic",
        "endless", "enigmatic", "enjoyable", "enviable", "environmental", "epic", "erratic", "evasive",
        "eventful", "evocative", "excessive", "executive", "exemplary", "exhilarating", "existential", "expansive",
        "explosive", "extinct", "extroverted", "facial", "faint", "faithful", "faithless", "fancy",
        "fatal", "fateful", "faulty", "fearful", "fearless", "featureless", "feeble", "feminine",
        "fertile", "fiery", "fifth", "financial", "flat", "flavourless", "flawless", "fleshy",
        "focal", "foggy", "fond", "forceful", "formal", "formless", "fourth", "friendless",
        "frightful", "frizzy", "fruitful", "fruitless", "fruity", "functional", "fundamental", "fussy",
        "generational", "generative", "geographical", "gifted", "gleeful", "gooey", "gorgeous", "governmental",
        "graceful", "grainy", "grammatical", "greasy", "groovy", "groundless", "guiltless", "guilty",
        "gullible", "habitual", "handheld", "handy", "harmful", "harmless", "hateful", "heady",
        "healthy", "heartless", "hearty", "hefty", "helpful", "helpless", "hereditary", "hopeless",
        "hostile", "hot", "humid", "humourless", "hungry", "ideal", "idle", "illegible",
        "illiterate", "illustrative", "imaginary", "imitative", "imperial", "impious", "inaccessible", "incapable",
        "independent", "indicative", "individual", "inductive", "industrial", "ineligible", "inevitable", "inferior",
        "influential", "informal", "inherent", "initial", "innocent", "innovative", "insane", "insecure",
        "insightful", "instant", "intact", "intellectual", "intelligent", "intense", "intensive", "interactive",
        "intermediate", "internal", "international", "interpretive", "intimate", "introverted", "invasive", "investigative",
        "invisible", "ironic", "irreverent", "itchy", "jerky", "jittery", "joyful", "jubilant",
        "judicial", "juicy", "jumpy", "just", "juvenile", "keen", "lame", "last",
        "latter", "lawful", "lawless", "lazy", "legal", "legendary", "legitimate", "legless",
        "lengthy", "letterless", "liable", "lifeless", "limitless", "literary", "literate", "liveable",
        "lonesome", "loose", "lovable", "loyal", "lucky", "lukewarm", "lumpy", "mad",
        "magical", "main", "manageable", "mandatory", "manipulative", "marginal", "marine", "marital",
        "masculine", "maskless", "massive", "masterful", "maternal", "mathematical", "maximal", "meagre",
        "meaningful", "meaningless", "measurable", "mechanical", "medical", "medieval", "mediocre", "mellow",
        "memorial", "memoryless", "mental", "merciful", "mere", "merry", "messianic", "methodical",
        "mild", "military", "mindless", "minimal", "minuscule", "mirthful", "mirthless", "miserable",
        "monastic", "monotheistic", "moody", "moonless", "mouldy", "muddy", "multilingual", "muscular",
        "musical", "musty", "muted", "mystical", "nameless", "nasal", "national", "natural",
        "navigable", "needless", "needy", "negotiable", "new", "ninth", "noiseless", "noisy",
        "nonalcoholic", "nosy", "noteworthy", "numberless", "numerical", "nutty", "obsolete", "occasional",
        "occult", "odourless", "official", "olympic", "operational", "opposite", "optional", "original",
        "orthodox", "outgoing", "painful", "painless", "paperless", "paramount", "paranormal", "pardonable",
        "parentless", "partial", "pastoral", "patchy", "paternal", "pathless", "payable", "peaceful",
        "perceivable", "perceptive", "periodical", "personal", "petite", "pharmaceutical", "philosophical", "phony",
        "physical", "pitiful", "pivotal", "playful", "plentiful", "pocketless", "pointless", "political",
        "polytheistic", "portable", "powerful", "powerless", "practical", "prayerful", "predictive", "prehistoric",
        "presidential", "pretty", "preventable", "preventive", "pricey", "prideful", "prior", "pristine",
        "professional", "prophetic", "proportional", "provable", "psychological", "purposeful", "purposeless", "pushy",
        "quranic", "racial", "rancid", "rational", "readable", "reasonable", "recoverable", "rectangular",
        "recyclable", "regional", "regulatory", "reliable", "remarkable", "remorseful", "remorseless", "renewable",
        "repentant", "residential", "resourceful", "respectable", "respectful", "restful", "restless", "restrictive",
        "reverent", "risky", "rocky", "roomy", "rootless", "rosy", "rotten", "rural",
        "rusty", "saucy", "savoury", "savvy", "scant", "scarce", "scary", "scriptural",
        "seamless", "seasonal", "secular", "seedy", "senseless", "seventh", "several", "sexual",
        "shadowless", "shaky", "shamanic", "shameful", "shameless", "sheer", "shiny", "silky",
        "sixth", "skillful", "sleepless", "sleepy", "slender", "slimy", "slippery", "slothful",
        "smoky", "snappy", "sociable", "social", "solitary", "sorrowful", "sorry", "soulful",
        "soulless", "sovereign", "speechless", "speedy", "spineless", "spiritless", "spiritual", "spiteful",
        "spongy", "spotless", "spotty", "springy", "stale", "sticky", "stony", "stormy",
        "stressful", "stuffy", "successful", "suitable", "superior", "supernatural", "supplementary", "surgical",
        "susceptible", "tactful", "tactless", "talented", "talkative", "tangy", "tasteful", "tasteless",
        "technological", "tenth", "terminal", "thankful", "theatrical", "theistic", "theological", "theoretical",
        "thirsty", "thoughtful", "thoughtless", "timeless", "toothless", "topical", "touchy", "traditional",
        "transformative", "triangular", "tribal", "tricky", "triple", "tropical", "trustful", "truthful",
        "tutorial", "typical", "unavailable", "usable", "useful", "useless", "vaginal", "versatile",
        "viable", "viral", "visual", "vocal", "voiceless", "volatile", "warm", "wasteful",
        "watchful", "watery", "waxy", "wealthy", "wearable", "weary", "weightless", "weighty",
        "widespread", "willful", "wily", "windy", "wireless", "witless", "woeful", "wonderful",
        "wordless", "worthless", "worthy", "wrathful", "youthful",
        // ثغرات ly: certainly/hardly/highly/largely/mostly/surely/partly/increasingly.
        "certain", "hard", "high", "large", "most", "sure", "part", "increasing",

    ) }

    // ------------------------------------------------------------
    // Adjectives taking -ness noun suffix
    // صفات تقبل لاحقة ness مصدراً وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // صفات تقبل ness مصدراً وتُستخدم به.
    private val nessAdjectives: Set<String> by lazy { setOf(
        "happy", "sad", "kind", "dark", "weak", "ready", "busy", "heavy",
        "aware", "bitter", "blind", "bold", "calm", "clever", "close", "cold",
        "cool", "correct", "crazy", "damp", "deaf", 
        "dim", "dry", "eager", "empty", "fair", "false", "fat", "fierce",
        "firm", "fit", "flat", "fond", "foolish", "fresh", "full", "gentle",
        "glad", "good", "great", "grim", "hard", "harsh", "hot", "humble",
        "idle", "keen", "lame", "large", "late", "lazy", "lean",
        "light", "likely", "loud", "mad", "mild", "narrow", "nervous",
        "new", "old", "polite", "quick", "quiet", "rich",
        "serious", "slow", "small", "soft", "thick",
        "thin", "thirsty", "young", "absolute",
        "acute", "alert", "awkward",
        "blank", "brief", "bright", "broad", "cautious",
        "cheap", "compact", "complete", "conscious",
        "definite", "delicate", 
        "desperate", "direct", "discrete", "distinct", "dizzy", 
        "dull", "effective", "enormous", "exact",
        "explicit", "faint", "fancy",
        "feeble", "fine", "foreign", "free", 
        "gorgeous", "greedy", "high", "holy",
        "horrible", "huge", "human", "immense", 
        "abrupt", "abstract", "adventurous", "aggressive", "ambitious", "ample", "attentive", "bad",
        "bare", "black", "blue", "brown", "childish", "clumsy", "competitive", "dead",
        "decisive", "dumb", "grey", "male", "messy", "moist", "mysterious", "naive",
        "naked", "nasty", "neat", "nice", "noble", "odd", "offensive",
        "ordinary", "pale", "passive", "pleasant", "precise", 
        "pure", "purple", "random", "rapid", "rare", "raw",
        "reckless", "religious", "remote", "ridiculous", "ripe", "rough", "round",
        "rude", "same", "selfish", "separate", "shallow", "sharp",
        "sick", "silly", "slight", "slim", "smart", "smooth",
        "sore", "sour", "spicy", "steady", "steep", "stiff",
        "still", "straight", "strange", "strict", "sudden", "sure",
        "suspicious", "swift", "temporary", "tender", "thorough", "tidy", "tight",
        "tiny", "tough", "trustworthy", "ugly", "unique", "vague",
        "vast", "vivid", "weird", "well", "white", "wild", "willing",
        "wrong", "yellow", "red", "wet", "green", "pink", "soggy",
        "bland", "stale", "rotten", "crisp", "blunt", "square", "crooked", "plump",
        "chubby", "bald", "spiky", "gloomy", "grumpy", "stingy", "talkative", 
        "handsome", "ill", "drowsy", "mute", "prompt", "gradual",
        "sparse", "hollow", "coarse", "greasy", "muddy", "sandy", "icy",
        "foggy", "frosty", "opaque", "filthy", "sensible", "sane",
        "impolite", "mighty", "even", "stinky", "indefinite", "incorrect", "incomplete",
        "creamy", "crunchy", "chewy", "silky", "numb", "stubborn", "supportive", "expressive",
        "inclusive", "indecisive", "ineffective", "gracious", "vicious", "tedious", "moderate",
        "concrete", "deliberate", "inappropriate", "lush", "sturdy", "robust", 
        "frank", "indirect", "secretive", "assertive", "submissive", "rebellious", "stylish", "trendy",
        "scruffy", "shabby", "itchy", "fleshy", "bushy", "slender", "cosy",
        "spacious", "rusty", "glossy", "fuzzy", "fluffy", "spongy", "waxy",
        "grainy", "lumpy", "sacred", "wicked", "naughty",
        "bossy", "possessive", "homesick", "drab", "wily",
        "devious", "copious", "oblique", "jagged", "lofty", "phony",
        "obnoxious", "wretched", "lonesome", "meticulous", "tentative",
        "gross", "apt", "prone", "sheer", "void", "finite", "concise",
        "candid", "earnest", "stern", "blurry",
        "arid", "distinctive", "unlike", "brisk", "hasty", "tardy",
        "amicable", "cordial", "jolly", "bleak", "dreary", "bulky", 
        "brittle", "wooden", "astute", "shrewd", "savvy", "cunning", "sly",
        "sneaky", "crafty", "sluggish", "perky", "mellow", "carefree", 
        "discreet", "crude", "savage", "ruthless", "considerate", "inconsiderate", "wary", "rash",
        "cramped", "meagre", "scant", "scanty", "lavish", 
        "thrifty", "dear", "awesome", "petty",
        "solitary", "dubious", "husky", "desolate", "immaculate", "grubby",
        "grimy", "gritty", "flaky", "tacky", "shrill", "devout", "pious", "unruly",
        "rowdy", "boisterous", "jittery", "backward", "breezy", "amiable",
        "straightforward", "succinct", "tacit", "vile", "temperate",
        "sulky", "sullen", "morose", "glum", "dismal", "hefty", "chunky",
        "queasy", "swollen", "barren", "tangy", "nutty", "mouldy", "musty", "rancid",
        "gray", "timid", "courteous", "intact", "notorious", "infamous", "uncomfortable", "unsuitable",
        "gifted", "humane", "impulsive", "mischievous", "unhelpful", "noteworthy", "unlawful", "outrageous",
        "overactive", "upfront", "seasick", "carsick", "wholesome", "troublesome", "fearsome", "gruesome",
        "inward", "outward", "childlike", "lifelike", 
        "brazen", "exquisite",
        "picturesque", "selfless", "resolute", "unreasonable", "virtuous", "constructive", "descriptive", "inventive",
        "persuasive", "reflective", "responsive", "selective", "communicative", "informative", "authoritative", "repetitive",
        "addictive", "destructive", "instructive", "defective", "agreeable", "feverish", "frizzy", "tart",
        "gooey", "dingy", "savoury", "groggy", "nimble",
        "uneasy", "monstrous", "primitive", "outdated", "slack", "taut", 
        "coy", "meek", "sheepish", "wistful", "flabby", "gaunt", "stout", "burly",
        "lanky", "cowardly", "bloated", "draughty", "tasty", "funny",
            "fizzy", "revolting", "snug", 
        "apprehensive", "quarrelsome", "cranky", "prickly", "malicious", "vindictive",
        "steadfast", "wilful", 
            "sleazy", "ragged", "aloof", "bleary", "blithe",
        "daft", "boozy", "dank",
        "bawdy", "shaggy", "sloppy", "brash", "bratty", "saggy", 
        "droopy", "moldy",
        "abusive", "accidental", "achy", "adaptive", "affectionate", "airy", "alive", "alone",
        "ancient", "anxious", "artless", "attractive", "awful", "beautiful", "big", "bizarre",
        "blissful", "bloodless", "bloody", "boastful", "bony", "bouncy", "bountiful", "brainless",
        "brainy", "breathless", "bubbly", "bumpy", "careful", "careless", "catchy", "changeable",
        "chatty", "cheeky", "cheerful", "cheery", "cheesy", "childless", "chilly", "choosy",
        "classless", "classy", "clingy", "cloudy", "clueless", "colourful", "colourless", "comical",
        "compassionate", "comprehensive", "compulsory", "conclusive", "contrary", "cooperative", "courageous", "crinkly",
        "curly", "curvy", "cute", "deathless", "deceitful", "decorative", "defenceless", "defenseless",
        "defensive", "delicious", "delightful", "demonstrative", "dependable", "desirable", "diminutive", "dirty",
        "disgraceful", "dismissive", "divisive", "doubtful", "doubtless", "dreadful", "dreamless", "dreamy",
        "dressy", "dusky", "dusty", "dutiful", "early", "earthy", "easy", "edgy",
        "effortless", "elementary", "emotionless", "endless", "energetic", "entire", "eventful", "evocative",
        "expansive", "explosive", "extensive", "extraordinary", "faithful", "faithless", "fake", "fashionable",
        "fast", "fatty", "faulty", "fearful", "fearless", "featureless", "fiery", "fishy",
        "flawless", "foamy", "forceful", "formless", "friendless", "frightful", "frothy", "frozen",
        "fruitful", "fruitless", "fruity", "fussy", "genuine", "glassy", "gleeful", "graceful",
        "grand", "grassy", "groovy", "groundless", "guiltless", "guilty", "hairy", "handy",
        "harmful", "harmless", "hateful", "heady", "healthy", "heartless", "hearty", "helpful",
        "helpless", "hilly", "homeless", "homely", "hopeful", "hopeless", "hostile", "humourless",
        "illiterate", "imaginary", "imaginative", "immoral", "improper", "inaccessible", "incapable", "inconvenient",
        "infinite", "inhuman", "insightful", "interactive", "invasive", "irresponsible", "jerky", "jobless",
        "joyful", "juicy", "jumpy", "just", "knobby", "landless", "lawful", "lawless",
        "lengthy", "lifeless", "limitless", "literate", "little", "lively", "lone", "loopy",
        "loose", "lovable", "lovely", "lucky", "lukewarm", "magical", "manageable", "manipulative",
        "massive", "masterful", "mature", "meaningful", "meaningless", "merciful", "merry", "milky",
        "mindless", "minty", "mirthful", "mirthless", "miserable", "moody", "musical", "nameless",
        "natural", "near", "needless", "needy", "negative", "noiseless", "noisy", "nosy",
        "numberless", "obedient", "obvious", "oily", "opposite", "optimistic", "outgoing", "painful",
        "painless", "painstaking", "parentless", "passionate", "pasty", "patchy", "pathless", "peaceful",
        "perceptive", "permanent", "pessimistic", "petite", "physical", "picky", "piggy", "pimply",
        "pitiful", "playful", "plentiful", "pointless", "positive", "powerful", "powerless", "prayerful",
        "predictive", "pretty", "preventive", "pricey", "prideful", "private", "proper", "protective",
        "purposeful", "purposeless", "pushy", "rainy", "reasonable", "recent", "relevant", "remorseful",
        "remorseless", "resourceful", "respectful", "restful", "restless", "restrictive", "risky", "rocky",
        "romantic", "roomy", "rootless", "rosy", "runny", "salty", "satisfactory", "saucy",
        "scabby", "scaly", "scary", "seamless", "seedy", "senseless", "shadowless", "shaky",
        "shameful", "shameless", "shiny", "short", "shy", "significant", "skillful", "skinny",
        "sleepless", "sleepy", "slimy", "slippery", "slothful", "smelly", "smoky", "snappy",
        "snowy", "sooty", "sorrowful", "soulful", "soulless", "speechless", "speedy", "spineless",
        "spiritless", "spiteful", "spotless", "spotty", "springy", "stagy", "starry", "stateless",
        "steely", "sticky", "stony", "stormy", "streaky", "stressful", "stripy", "stuffy",
        "successful", "sugary", "sunny", "swampy", "sweaty", "sympathetic", "tactful", "tactless",
        "tall", "tasteful", "tasteless", "terrible", "thankful", "thoughtful", "thoughtless", "timeless",
        "toothless", "toothy", "total", "touchy", "transformative", "transparent", "tricky", "trivial",
        "trustful", "truthful", "twitchy", "ultimate", "universal", "urgent", "useful", "useless",
        "vacant", "valid", "vertical", "violent", "visible", "vital", "voiceless", "voluntary",
        "warty", "wasteful", "watchful", "watery", "wavy", "wealthy", "weary", "webby",
        "weightless", "weighty", "whole", "willful", "windy", "wintry", "woeful", "woody",
        "woolly", "wordless", "worthless", "worthy", "wrathful", "wrinkly", "youthful",
        // ثغرة ness على lonely المولّدة من lone: loneliness.
        "lonely",

    ) }

    // ------------------------------------------------------------
    // Adjectives taking un- negative prefix
    // صفات تقبل سابقة النفي un وتُستخدم بها فعلاً.
    // ------------------------------------------------------------
    // صفات تقبل un النفي وتُستخدم بها.
    private val unAdjectives: Set<String> by lazy { setOf(
        "happy", "able", "aware", "certain", "clear", "common", "conscious", "fair",
        "fit", "fortunate", "important", "kind", "known", "likely", "necessary", "popular",
        "ready", "real", "safe", "true", "welcome", "afraid", "attractive", "broken",
        "clean", "conventional", "cooperative", "equal", "familiar", "grateful", "just", "adventurous",
        "aggressive", "ambitious", "ashamed", "competitive", "conservative", "pleasant", "productive", "realistic",
        "religious", "ripe", "romantic", "satisfactory", "scientific", "selfish", "skilled", "stable",
        "steady", "sure", "sympathetic", "tidy", "trustworthy", "usual", "willing", "wise",
        "sociable", "imaginative", "even", "stuck", "ambiguous", "supportive", "gracious", "patriotic",
        "fashionable", "academic", "profitable", "assertive", "sustainable", "poetic", "sentimental", 
        "well", "ethical", "bent", "bound", 
        "written", "spoken", "controversial", "feminine", "diplomatic", "compassionate", "empathetic",
        "observant", "wary", "spectacular", 
        "complimentary", "apologetic", "analytical", "viable",
        "forthcoming", "accountable", "talented", "questionable", 
        "heroic", "systematic", "wholesome", "ladylike", "aesthetic", "constructive", "persuasive",
        "responsive", "communicative", "informative", "favourable", "memorable", "noticeable", "recognisable",
        "wearable", "bearable", "charitable", "foreseeable", "forgivable", "identifiable", "imaginable", "intelligible",
        "justifiable", "observable", "predictable", "recoverable",
        "savoury", "appetizing", "appetising",
            "symmetrical", "burnt",
        "acceptable", "affordable", "alterable", "attainable", "available", "avoidable", "believable", "breakable",
        "changeable", "cheerful", "civil", "comfortable", "commercial", "confident", "constitutional", "controllable",
        "countable", "dead", "democratic", "dependable", "dramatic", "drinkable", "due", "easy",
        "economic", "economical", "emotional", "endurable", "enjoyable", "enthusiastic", "enviable", "eventful",
        "exceptional", "faithful", "frozen", "generous", "graceful", "grammatical", "healthy", "helpful",
        "holy", "impressive", "inhabitable", "intellectual", "intelligent", "ironic", "lawful", "lucky",
        "manageable", "marketable", "measurable", "merciful", "methodical", "musical", "natural", "official",
        "original", "pardonable", "perishable", "practical", "preventable", "professional", "quantifiable", "readable",
        "reasonable", "reliable", "remarkable", "retrievable", "social", "successful", "suitable", "touchable",
        "traditional", "truthful", "usable", "workable", "worthy",
        // ثغرات un على صيغ مولّدة: unemployed/unexpected/unfriendly.
        "employed", "expected", "friendly",

    ) }

    // ------------------------------------------------------------
    // SECTION 3B: -TION NOUN BASES
    // قسم أصول أسماء tion: أفعال تولّد اسماً بلاحقة tion وation وsion، مثل create تولّد creation وdecide تولّد decision.
    // ------------------------------------------------------------
    private val tionNounVerbs: Set<String> by lazy { setOf(
        "abolish", "absorb", "accelerate", "accommodate", "accumulate", "accuse", "acquire", "act",
        "activate", "adapt", "administer", "admire", "admit", "adopt", "affirm", "aggravate",
        "agitate", "allocate", "alter", "animate", "anticipate", "apply", "appreciate", "assert",
        "associate", "assume", "attend", "attract", "attribute", "authorize", "automate", "calculate",
        "calibrate", "cancel", "capitalize", "cease", "celebrate", "certify", "characterize", "cite",
        "classify", "collect", "collide", "combine", "communicate", "compare", "compel", "compete",
        "complete", "complicate", "compose", "compute", "concede", "concentrate", "conclude", "condemn",
        "confess", "confirm", "confront", "connect", "consider", "construct", "consult", "consume",
        "contemplate", "contend", "continue", "contract", "contribute", "convert", "convince", "cooperate",
        "coordinate", "correct", "corrupt", "create", "criticize", "cultivate", "customize", "deceive",
        "decide", "declare", "decorate", "dedicate", "define", "delete", "demolish", "demonstrate",
        "depress", "deprive", "derive", "describe", "desert", "destroy", "detect", "determine",
        "devote", "differentiate", "direct", "discuss", "dispose", "distinguish", "distribute", "divide",
        "document", "dominate", "donate", "edit", "educate", "elaborate", "elect", "elevate",
        "eliminate", "emit", "emphasize", "erect", "erode", "erupt", "estimate", "evacuate",
        "evade", "evaluate", "evolve", "exaggerate", "examine", "exclude", "execute", "exhaust",
        "exhibit", "expand", "expect", "expire", "explain", "explode", "exploit", "explore",
        "express", "extend", "extract", "facilitate", "fascinate", "fertilize", "finalize", "flirt",
        "form", "formulate", "found", "generate", "graduate", "hesitate", "identify", "illustrate",
        "imagine", "imitate", "implement", "imply", "impose", "improvise", "include", "incorporate",
        "indicate", "induce", "infect", "inflate", "inform", "initiate", "inject", "insert",
        "inspect", "inspire", "install", "instruct", "integrate", "intend", "interact", "interpret",
        "interrupt", "introduce", "invade", "invent", "investigate", "invite", "isolate", "justify",
        "legalize", "liberate", "limit", "locate", "manipulate", "mediate", "medicate", "memorize",
        "migrate", "minimize", "modify", "motivate", "move", "multiply", "narrate", "negotiate",
        "normalize", "notify", "observe", "occupy", "omit", "operate", "oppose", "organize",
        "participate", "penetrate", "perceive", "perfect", "permit", "persuade", "pollute", "possess",
        "predict", "prepare", "present", "preserve", "prevent", "produce", "project", "promote",
        "pronounce", "propose", "protect", "provide", "provoke", "publish", "qualify", "quote",
        "realize", "receive", "recognize", "recommend", "reduce", "reflect", "register", "regulate",
        "reject", "relate", "relax", "repeat", "represent", "reserve", "resolve", "restore",
        "restrict", "retain", "reveal", "revise", "rotate", "satisfy", "select", "sense",
        "separate", "simplify", "solve", "specify", "submit", "suggest", "summarize", "suspect",
        "tax", "tempt", "transform", "translate", "transport", "unify", "utilize", "vary",
        "verify",
        "inhabit", "evict", "console", "recuperate", "ferment", "refrigerate", "strangle", "suffocate",
        "evaporate", "disembark", "annotate", "expel", "suspend", "detain", "hibernate", "irrigate",
        "menstruate", "urinate", "perspire",
            "diverge", "vandalize", "distill", "deport", "resuscitate", "infuse", "fumigate", "exterminate",
        "inoculate", "amputate", "sedate", "cremate", "decompress", "hallucinate", "revitalize", "excavate",
        "submerge", "germinate", "incubate", "arbitrate", "extradite", "percolate", "precipitate", "inundate",
        "pulsate", "convulse", "regress", "decompose", "vaporize", "oxidize", "corrode",
            "annihilate", "convene", "emanate", "emancipate", "refract", "corroborate", "antagonize", "glorify",
        "juxtapose", "regurgitate", "emulate", "patronize", "lament", "apprehend", "encapsulate", "perforate",
        "reiterate", "crucify", "perpetrate", "relegate", "culminate", "perpetuate", "assimilate", "persecute",
        "remonstrate", "decimate", "liquidate", "renounce", "attest", "habituate", "litigate", "augment",
        "authenticate", "deduct", "petrify", "lubricate", "resurrect", "retaliate", "solicit", "deflect",
        "traumatize", "deform", "retract", "degrade", "dehydrate", "pluralize", "deify",
        "revert", "delineate", "postulate", "revolt", "demarcate", "truncate", "demoralize", "manifest",
        "configure",
        "conduct", "audit", "deposit", "export", "import", "protest", "baptize", "congratulate",
        "violate", "deactivate", "articulate", "assassinate", "circulate", "collaborate", "compensate", "confiscate",
        "immigrate", "innovate", "rehabilitate", "renovate", "replicate", "consolidate", "contaminate", "correlate",
        "deflate", "diffuse", "fabricate", "inaugurate", "infiltrate", "laminate", "legislate", "nullify",
        "quantify", "subsidize", "commemorate", "designate", "radiate", "react", "vaccinate", "dictate",
        "duplicate", "navigate", "nominate", "discriminate", "emigrate", "meditate", "simulate", "stimulate",
        "terminate", "salute", "desensitize", "deodorize", "digitize", "prioritize", "humiliate", "abduct",
        "ignite", "illuminate", "immobilize", "impersonate", "magnify", "eradicate", "addict", "prosecute",
        "convict", "implant", "transplant", "circumcise", "consecrate", "proselytize", "evangelize", "excommunicate",
        "canonize", "recite", "sanctify", "venerate", "desecrate", "constitute", "disperse", "exert",
        "immerse", "implicate", "ingest", "inhibit", "instigate", "insulate", "interrogate", "mitigate",
        "elongate", "elucidate", "enumerate", "exude", "incinerate", "interject", "irradiate", "profess",
        "ratify", "rectify", "speculate", "stipulate", "vindicate", "oppress", "oscillate", "recollect",
        "reverberate", "accentuate", "adjudicate", "affiliate", "afflict", "aggregate", "alienate", "alleviate",
        "amalgamate", "ameliorate", "annex", "bisect", "levitate", "gyrate", "transfuse", "transgress",
        "repudiate", "symbolize", "desperate", "announce", "design", "unite", "commit", "excite",
        "compile", "reform", "conceive", "condense", "devalue", "transcribe", "oblige", "liaise",
        "remit", "repel", "perturb", "rescind", "transpire", "retard", "transfigure", "repute",
        "revoke", "preclude", "ordain", "absolve", "abstain", "redeem", "exalt", "intercede",
        "conform", "conserve", "incline", "intervene", "intrude", "invoke", "presume", "proclaim",
        "supplement", "secede", "admonish", "extinct", "transmute", "transpose",
        // ثغرة tion: add تولّد addition.
        "add",

    ) }

    // ------------------------------------------------------------
    // SECTION 3C: -ITY/-TY NOUN BASES
    // قسم أصول أسماء ity وty: صفات تولّد اسماً بلاحقة ity أو ty، مثل active تولّد activity وsafe تولّد safety.
    // ------------------------------------------------------------
    private val ityNounAdjectives: Set<String> by lazy { setOf(
        "able", "abnormal", "absurd", "accessible", "active", "actual", "ambiguous", "antique",
        "brief", "brutal", "capable", "civil", "clear", "complex", "continuous", "creative",
        "criminal", "curious", "dense", "dissimilar", "diverse", "divine", "durable", "elastic",
        "electric", "enormous", "equal", "eternal", "ethnic", "eventual", "exclusive", "extreme",
        "false", "familiar", "fatal", "festive", "final", "flexible", "formal", "fragile",
        "general", "generous", "human", "humble", "humid", "identical", "illegal", "immature",
        "immense", "immoral", "immune", "impossible", "improbable", "impure", "inaccessible", "inactive",
        "incapable", "inclusive", "incredible", "individual", "inevitable", "informal", "inhuman", "insane",
        "insecure", "insensitive", "intense", "invalid", "invisible", "irrational", "irregular", "irresponsible",
        "junior", "legal", "liquid", "local", "major", "marginal", "mature", "mental",
        "minor", "mobile", "modern", "moral", "mortal", "multiple", "musical", "mutual",
        "national", "necessary", "negative", "noble", "normal", "obese", "opaque", "original",
        "partial", "particular", "passive", "personal", "popular", "portable", "positive", "possible",
        "practical", "premature", "probable", "productive", "profitable", "profound", "public", "punctual",
        "pure", "rapid", "rare", "rational", "real", "regular", "relative", "responsible",
        "rigid", "sane", "scarce", "seasonal", "secure", "senior", "sensible", "sensitive",
        "sentimental", "severe", "similar", "simple", "sincere", "sociable", "solid", "special",
        "specific", "spiritual", "stable", "stupid", "sustainable", "technical", "total", "trivial",
        "uniform", "universal", "urban", "valid", "visible", "vital", "vulnerable", "certain",
        "cruel", "difficult", "entire", "honest", "loyal", "modest", "naive", "novel",
        "royal", "safe", "sober", "subtle",
            "placid", "livid", "irritable", "barbaric", "inhumane", "tenacious",
            "acidic", "calamitous", "canonical", "carnal", "austere", "avid", "luminous", "benign",
        "artificial", "automatic", "collective", "conventional", "domestic", "exceptional", "external", "intellectual",
        "logical", "radical", "rural", "substantial", "vertical", "virtual", "muscular", "illogical",
        "atypical", "historic", "chronic", "liberal", "secular", "provincial", "peripheral", "perennial",
        "impractical", "authentic", "arid", "oral", "cordial", "lethal", "toxic", "impartial",
        "neutral", "vulgar", "frugal", "immortal", "constitutional", "complementary", "bipolar", "acrid",
        "jovial", "angular", "banal", "congenial", "conditional", "bisexual", "dual", "prosper",
        "perplex", "malign", "conform", "anxious", "accurate", "acute", "adequate", "common",
        "delicate", "immediate", "instant", "intimate", "legitimate", "contemporary", "sparse", "edible",
        "inedible", "inaccurate", "inadequate", "renewable", "recyclable", "literate", "illiterate", "oblique",
        "supreme", "atrocious", "intricate", "plausible", "tangible", "liable", "nude", "simultaneous",
        "infinite", "obscure", "solemn", "grave", "frail", "hostile", "anonymous", "unanimous",
        "serene", "fertile", "sterile", "masculine", "feminine", "juvenile", "gullible", "insincere",
        "crude", "spontaneous", "spherical", "impeccable", "negligible", "feasible", "credible", "illegible",
        "amiable", "viable", "agile", "sublime", "adverse", "captive", "notable", "notorious",
        "mediocre", "eccentric", "docile", "futile", "tactile", "versatile", "volatile", "degenerate",
        "verbose", "grandiose", "servile", "monstrous", "impious", "exemplary", "convex", "concave",
        "contiguous", "dexterous", "alkaline", "audacious", "amenable", "native", "dishonest", "disloyal",
        "amicable", "eligible", "susceptible", "vain", "accountable", "unsuitable", "unavailable", "ineligible",
        "unbelievable", "incomparable", "overactive", "unreliable", "memorable", "recognisable", "understandable", "wearable",
        "adjustable", "admirable", "agreeable", "applicable", "bearable", "compatible", "convertible", "disposable",
        "foreseeable", "forgivable", "identifiable", "imaginable", "immutable", "impassable", "inexcusable", "inexplicable",
        "inflexible", "inhospitable", "insatiable", "inseparable", "intangible", "intelligible", "interchangeable", "intolerable",
        "invincible", "invulnerable", "irreconcilable", "irreplaceable", "irresistible", "irreversible", "irrevocable", "justifiable",
        "legible", "liveable", "navigable", "negotiable", "observable", "passable", "payable", "perceptible",
        "permissible", "predictable", "recoverable", "reversible", "deplorable", "lamentable",
        // ثغرة ity باستثناء إملائي: celebrate تولّد celebrity.
        "celebrate",

    ) }

    // ------------------------------------------------------------
    // SECTION 3D: -AL/-ICAL BASES
    // قسم أصول al وical: أسماء وأفعال تولّد صفة أو اسماً بلاحقة al أو ical، مثل nation تولّد national وhistory تولّد historical وarrive تولّد arrival.
    // ------------------------------------------------------------
    private val alSuffixBases: Set<String> by lazy { setOf(
        "accident", "air", "agriculture", "alphabet", "approve", "arrive", "autumn", "behaviour",
        "benefit", "betray", "biology", "bury", "category", "cell", "centre", "ceremony",
        "chemistry", "circle", "classic", "clerk", "clinic", "coast", "comedy", "community",
        "concept", "confidence", "congress", "context", "crime", "critic", "culture", "deny",
        "department", "development", "differ", "dimension", "direction", "dismiss", "dispose", "economy",
        "edit", "education", "election", "electricity", "emotion", "environment", "exist", "experience",
        "face", "family", "fate", "finance", "form", "front", "function", "generation",
        "geography", "government", "grammar", "habit", "history", "idea", "industry", "influence",
        "information", "magic", "marriage", "mother", "mathematics", "maximum", "mayor", "machine",
        "medicine", "memory", "method", "minimum", "music", "nose", "nation", "nature",
        "occasion", "office", "operation", "option", "origin", "parent", "father", "period",
        "person", "pharmacy", "philosophy", "physics", "politics", "practice", "president", "procedure",
        "profession", "portion", "propose", "psychology", "race", "refuse", "region", "remove",
        "rent", "reputation", "resident", "season", "secretary", "section", "sex", "situation",
        "spirit", "surgery", "survive", "technology", "theatre", "theory", "topic", "tradition",
        "tutor", "virus", "vision", "voice", "withdraw", "flower", "focus", "fund",
        "metal", "number", "part", "reason", "society", "type", "empire", "initiate",
        "judge", "sun", "element",
        "term", "pivot", "texture", "algae", "comic",
            "orbit", "academy", "cylinder", "palate", "cyst", "epilepsy", "fungus", "parasite",
        "vagina", "diagnosis", "chaos", "phenomenon", "circumstance", "emphasis",
            "doctorate", "theater", "triangle", "diarrhea",
        "accrue", "appraise", "traverse", "reverse", "disperse", "transfer", "renew", "portray",
        "rehearse", "revive", "retrieve", "area", "decade", "director", "senator", "professor",
        "sector", "session", "tension", "monument", "structure", "tribe", "continent", "incident",
        "instrument", "try", "acquit", "commit", "submit", "transmit", "college", "calendar",
        "climate", "vehicle", "funeral", "parliament", "planet", "governor", "territory", "volcano",
        "mammal", "defer", "refer", "aspect", "attitude", "fact", "skeleton", "television",

    ) }

    // ------------------------------------------------------------
    // SECTION 3E: -Y ADJECTIVE BASES
    // قسم أصول صفات y: أسماء وأفعال تولّد صفة بلاحقة y، مثل health تولّد healthy وrain تولّد rainy وspeed تولّد speedy.
    // ------------------------------------------------------------
    private val yAdjectiveBases: Set<String> by lazy { setOf(
        "air", "blood", "bone", "bounce", "bump", "chat", "cheek", "cheese",
        "chill", "choose", "class", "cling", "cloud", "curl", "curve", "dirt",
        "dream", "dust", "earth", "edge", "fault", "fire", "fish", "fruit",
        "fun", "fuss", "glass", "grass", "guilt", "hair", "hand", "health",
        "hill", "juice", "jump", "luck", "milk", "mood", "need", "noise",
        "nose", "oil", "pick", "push", "rain", "risk", "rock", "room",
        "salt", "scare", "seed", "skin", "sleep", "slip", "smell", "smile",
        "smoke", "snow", "spot", "spring", "star", "steel", "stick", "stone",
        "storm", "stuff", "sugar", "sun", "sweat", "taste", "touch", "water",
        "wave", "wealth", "wind", "wood", "wool", "worth", "wrinkle", "anger",
        "ease", "speed", "cheer", "price", "catch", "ache", "run", "brain",
        "dress", "fat", "head", "heart", "home", "length", "live", "love",
        "paste", "patch", "pig", "rose", "sauce", "shake", "shine", "snap",
        "trick", "winter", "tooth", "weight", "bubble", "wear",
        "dimple", "freckle", "wart", "pimple", "blister", "fringe", "stubble", "germ",
        "spice", "sponge", "spark", "chunk", "web", "knob", "syrup", "foam",
        "slime", "froth", "dew", "breeze", "mint", "stripe", "satin", "marsh",
        "swamp", "willow", "scale", "shrub", "dusk",
            "mulch", "mate", "gravel", "snoop", "loop", "crease", "crumple", "rumple",
        "smooch", "groove", "sleet", "crinkle", "crimp", "tingle", "quiver", "shudder",
        "twitch", "jerk", "bulge", "drool", "scab", "clot", "rust", "prickle",
        "slobber", "streak", "bog", "tack", "crank", "lump", "maggot", "grub",
        "weasel", "skunk", "eel", "citrus", "peppermint", "soot", "peat", "turf",
        "broth", "range", "stage", "scheme", "folk", "grain",
            "crepe", "thatch", "cork", "chiffon", "mesh", "hemp", "mink",
        "block", "breath", "camp", "chew", "bend", "creep", "blow", "church",
        "orange", "lemon", "meal", "bean", "chest", "art", "word", "mouth",
        "game", "horse", "moon", "beard", "cake", "sport", "brick", "throat",
        "palm", "nerve", "vein", "headache", "goat", "fox", "spider", "hole",
        "loss", "flute", "meadow", "scent", "shade", "string", "wife", "piece",
        "pepper", "peach", "knife", "leaf", "breast", "cottage", "feather", "thorn",
        "tissue", "vine", "herb", "perfume", "jungle", "pebble", "snake", "pillow",
        "chop", "zip", "drip", "cat", "dog", "leg", "egg", "lip",
        "hip", "rat", "frog", "bit", "gap", "gum",
        // ثغرتا y: delivery/discovery.
        "deliver", "discover",

    ) }

    // ------------------------------------------------------------
    // SECTION 3F: -IZE/-IFY VERB BASES
    // قسم أصول أفعال ize وify: صفات وأسماء تولّد فعلاً بلاحقة ize أو ify، مثل real تولّد realize وsimple تولّد simplify.
    // ------------------------------------------------------------
    private val izeIfyVerbBases: Set<String> by lazy { setOf(
        "actual", "author", "beauty", "capital", "category", "central", "certain", "character",
        "civil", "clear", "class", "code", "collective", "commercial", "criminal", "critic",
        "custom", "democracy", "diverse", "dramatic", "economics", "electric", "energy", "equal",
        "example", "external", "false", "familiar", "final", "formal", "general", "global",
        "hospital", "human", "ideal", "individual", "industry", "intense", "internal", "international",
        "item", "just", "legal", "legitimate", "liberal", "liquid", "local", "marginal",
        "maximum", "mechanical", "memory", "military", "minimum", "mobile", "modern", "nation",
        "normal", "note", "personal", "person", "politics", "popular", "priority", "private",
        "professional", "public", "pure", "quality", "radical", "real", "regional", "regular",
        "romantic", "scandal", "sign", "simple", "social", "solid", "special", "stable",
        "standard", "sympathy", "system", "theory", "unit", "urban", "victim", "western",
        "computer", "motor", "terror", "mechanic", "penalty", "strategy", "symbol", "verb",
        "pedestrian", "fantasy", "rubber", "tranquil", "sterile", "neutral", "immortal", "sensational",
        "colony", "vile", "acid", "globe", "harmony", "immune", "material", "valid",
        "visual", "ample",
        "polar", "prior",
        "automatic", "discrete", "intellectual", "annual", "brutal", "particular", "random", "relative",
        "universal", "virtual", "vital", "total", "concrete", "trivial", "digital", "secular",
        "sentimental", "federal", "solemn", "anonymous", "masculine", "feminine", "vulgar", "magnetic",
        "moral", "weapon", "mineral", "union", "dense", "rare", "rigid", "temporary",
        "tender", "ugly", "humid", "monetary", "speech",

    ) }

    // ------------------------------------------------------------
    // SECTION 3G: -ANCE/-ENCE/-ANCY/-ENCY NOUN BASES
    // قسم أصول أسماء ance وence وancy وency: صفات وأفعال تولّد اسماً بهذه اللواحق، مثل important تولّد importance وexist تولّد existence وurgent تولّد urgency.
    // ------------------------------------------------------------
    private val anceEnceNounBases: Set<String> by lazy { setOf(
        "absent", "abundant", "accept", "allow", "annoy", "appear", "arrogant", "assist",
        "assure", "attend", "avoid", "brilliant", "clear", "coincide", "confident", "convenient",
        "correspond", "defy", "depend", "different", "diligent", "disappear", "disobedient", "distant",
        "disturb", "dominant", "elegant", "emerge", "endure", "enter", "evident", "excellent",
        "exist", "fragrant", "govern", "guide", "ignorant", "impatient", "important", "inconvenient",
        "independent", "inherit", "innocent", "insignificant", "insist", "insure", "intelligent", "interfere",
        "intolerant", "irrelevant", "maintain", "obedient", "occur", "patient", "perform", "permanent",
        "persist", "prefer", "present", "refer", "relevant", "reluctant", "rely", "remember",
        "resemble", "resist", "significant", "silent", "sustain", "tolerant", "violent", "agent",
        "current", "decent", "deficient", "dependent", "efficient", "fluent", "frequent", "occupy",
        "pregnant", "resident", "sufficient", "tend", "transparent", "urgent", "vacant",
        "acquaint", "deter", "reassure", "reside", "utter", "adjacent", "equivalent", "coherent",
        "adolescent", "observant", "vigilant", "prudent", "extravagant", "eminent", "affluent", "ambivalent",
        "radiant", "turbulent", "persistent", "prevalent", "temperate", "impotent", "benevolent", "redundant",
        "hesitant", "stagnant", "vibrant", "translucent", "pungent", "stringent",
        "succulent", "resilient",
            "diverge", "repent", "despondent", "buoyant",
            "converge", "persevere", "pertain", "blatant", "belligerent",
        "conform", "continue", "convey", "deliver", "hinder", "impede", "inherent", "magnificent",
        "prominent", "subsequent", "transient", "adamant", "competent", "negligent", "incompetent", "intermittent",
        "compliant", "flamboyant", "exuberant", "jubilant", "indignant", "resplendent", "reverent", "irreverent",
        "eloquent", "concurrent", "consonant", "deviant", "diffident", "discordant", "ambient", "obey",
        "disobey", "admit", "ally", "apply", "differ", "pretend", "provide", "suspend",
        "infer", "transfer", "abstain", "coexist", "prevail", "indulge", "confer", "defer",
        "subsist", "consistent", "constant", "lenient", "infrequent", "insufficient", "inefficient", "militant",
        "potent", "ardent", "proficient", "contingent", "cogent", "delinquent",

    ) }

    // ------------------------------------------------------------
    // SECTION 3H: -IVE ADJECTIVE BASES
    // قسم أصول صفات ive: أفعال وأسماء تولّد صفة بلاحقة ive، مثل construct تولّد constructive وdescribe تولّد descriptive وact تولّد active، ومشتقاتها لا توضع أصولاً مستقلة.
    // ------------------------------------------------------------
    private val iveAdjectiveBases: Set<String> by lazy { setOf(
        "abuse", "act", "adapt", "add", "administer", "affirm", "alternate", "appreciate",
        "assert", "attract", "collect", "communicate", "compete", "comprehend", "conclude", "construct",
        "cooperate", "create", "decide", "decorate", "defend", "deliberate", "demonstrate", "derive",
        "describe", "destroy", "diminish", "direct", "dismiss", "divide", "effect", "elect",
        "evoke", "exclude", "execute", "expand", "explode", "express", "extend", "generate",
        "illustrate", "imagine", "imitate", "include", "indicate", "induce", "inform", "instruct",
        "interact", "interpret", "invade", "invent", "investigate", "manipulate", "narrate", "offend",
        "operate", "pass", "perceive", "perform", "persuade", "possess", "predict", "prevent",
        "produce", "protect", "reflect", "relate", "represent", "respond", "restrict", "secret",
        "select", "sense", "submit", "support", "talk", "transform", "figure", "compare",
        "impulse", "repeat", "addict", "defect", "respect", "prospect", "legislate", "authority",
        "recuperate",
            "sedate", "convulse", "regress", "oxidize", "corrode", "combat",
            "corroborate", "assimilate", "augment",
        "accumulate", "associate", "calculate", "contemplate", "educate", "evaluate", "facilitate", "innovate",
        "meditate", "participate", "penetrate", "rehabilitate", "replicate", "speculate", "stimulate", "integrate",
        "commemorate", "substitute", "affect", "connect", "correct", "detect", "digest", "infect",
        "project", "suggest", "adopt", "impress", "oppress", "progress", "suppress", "depress",
        "compress", "diffuse", "extract", "contract", "react", "conduct", "reduce", "deduce",
        "form", "mass", "transgress", "accuse", "concede", "succeed", "exceed", "permit",
        "attend", "erode", "intrude", "emit", "transmit",
        // ثغرة ive: initiate تولّد initiative.
        "initiate",

    ) }

    // صيغ ive المولّدة وحدها، لا تُحسب أصولاً مصنفة ولا تُكرر في الاقتراحات.
    private val generatedOnlyForms: Set<String> by lazy { setOf(
        "abusive", "active", "adaptive", "addictive", "additive", "administrative", "affirmative", "appreciative",
        "assertive", "attractive", "authoritative", "communicative", "comparative", "competitive", "comprehensive", "conclusive",
        "constructive", "cooperative", "creative", "decisive", "decorative", "defective", "defensive", "deliberative",
        "demonstrative", "derivative", "descriptive", "destructive", "diminutive", "directive", "dismissive", "divisive",
        "effective", "elective", "evocative", "exclusive", "expansive", "explosive", "expressive", "extensive",
        "figurative", "generative", "illustrative", "imaginative", "imitative", "impulsive", "inclusive", "indicative",
        "inductive", "informative", "instructive", "interactive", "interpretive", "invasive", "inventive", "investigative",
        "legislative", "manipulative", "narrative", "offensive", "operative", "passive", "perceptive", "performative",
        "persuasive", "possessive", "predictive", "preventive", "productive", "prospective", "protective", "reflective",
        "repetitive", "respective", "responsive", "restrictive", "secretive", "selective", "sensitive", "submissive",
        "supportive", "talkative", "transformative",
        "accidental", "achy", "airy", "artless", "beautiful", "blissful", "bloodless", "bloody",
        "boastful", "bony", "bouncy", "bountiful", "brainless", "brainy", "breathless", "bubbly",
        "bumpy", "careful", "careless", "catchy", "changeable", "chatty", "cheeky", "cheerful",
        "cheery", "cheesy", "childless", "chilly", "choosy", "classless", "classy", "clingy",
        "cloudy", "clueless", "colourful", "colourless", "comical", "crinkly", "curly", "curvy",
        "deathless", "deceitful", "defenceless", "defenseless", "delightful", "dependable", "desirable", "dirty",
        "disgraceful", "doubtful", "doubtless", "dreadful", "dreamless", "dreamy", "dressy", "dusky",
        "dusty", "dutiful", "earthy", "easy", "edgy", "effortless", "elementary", "emotionless",
        "endless", "eventful", "faithful", "faithless", "fatty", "faulty", "fearful", "fearless",
        "featureless", "fiery", "fishy", "flawless", "foamy", "forceful", "formless", "friendless",
        "frightful", "frothy", "fruitful", "fruitless", "fruity", "fussy", "glassy", "gleeful",
        "graceful", "grassy", "groovy", "groundless", "guiltless", "guilty", "hairy", "handy",
        "harmful", "harmless", "hateful", "heady", "healthy", "heartless", "hearty", "helpful",
        "helpless", "hilly", "homeless", "homely", "hopeful", "hopeless", "humourless", "insightful",
        "jerky", "jobless", "joyful", "juicy", "jumpy", "knobby", "landless", "lawful",
        "lawless", "lengthy", "lifeless", "limitless", "lively", "loopy", "lovable", "lovely",
        "lucky", "magical", "manageable", "masterful", "meaningful", "meaningless", "merciful", "milky",
        "mindless", "minty", "mirthful", "mirthless", "moody", "musical", "nameless", "natural",
        "needless", "needy", "noiseless", "noisy", "nosy", "numberless", "oily", "painful",
        "painless", "parentless", "pasty", "patchy", "pathless", "peaceful", "physical", "picky",
        "piggy", "pimply", "pitiful", "playful", "plentiful", "pointless", "powerful", "powerless",
        "prayerful", "pricey", "prideful", "purposeful", "purposeless", "pushy", "rainy", "reasonable",
        "remorseful", "remorseless", "resourceful", "respectful", "restful", "restless", "risky", "rocky",
        "roomy", "rootless", "rosy", "runny", "salty", "saucy", "scabby", "scaly",
        "scary", "seamless", "seedy", "senseless", "shadowless", "shaky", "shameful", "shameless",
        "shiny", "skillful", "skinny", "sleepless", "sleepy", "slimy", "slippery", "slothful",
        "smelly", "smoky", "snappy", "snowy", "sooty", "sorrowful", "soulful", "soulless",
        "speechless", "speedy", "spineless", "spiritless", "spiteful", "spotless", "spotty", "springy",
        "stagy", "starry", "stateless", "steely", "sticky", "stony", "stormy", "streaky",
        "stressful", "stripy", "stuffy", "successful", "sugary", "sunny", "swampy", "sweaty",
        "tactful", "tactless", "tasteful", "tasteless", "thankful", "thoughtful", "thoughtless", "timeless",
        "toothless", "toothy", "touchy", "tricky", "trustful", "truthful", "twitchy", "useful",
        "useless", "voiceless", "warty", "wasteful", "watchful", "watery", "wavy", "wealthy",
        "weary", "webby", "weightless", "weighty", "willful", "windy", "wintry", "woeful",
        "woody", "woolly", "wordless", "worthless", "worthy", "wrathful", "wrinkly", "youthful",
        "acceptable", "affordable", "alterable", "attainable", "available", "avoidable", "believable", "breakable",
        "comfortable", "controllable", "countable", "drinkable", "economical", "emotional", "endurable", "enjoyable",
        "enviable", "grammatical", "inhabitable", "marketable", "measurable", "methodical", "official", "original",
        "pardonable", "perishable", "practical", "preventable", "professional", "quantifiable", "readable", "reliable",
        "remarkable", "retrievable", "social", "suitable", "touchable", "traditional", "usable", "workable",
        // صيغ مولّدة أُسندت لدالة تالية فقط، لا أصول مصنفة جديدة.
        "direction", "instruction", "subscriber", "viewer", "listener", "reader", "writer", "creator",
        "celebrity", "saving", "stocking", "trainer", "drawer", "refund", "relation", "employed",
        "expected", "friendly", "lonely", "qualify",

    ) }

    // ------------------------------------------------------------
    // SECTION 4: SPELLING HELPERS — consonant doubling bases
    // قسم مساعدات الإملاء: أصول تضاعف حرفها الأخير قبل ing وed وer وest حيث يصح.
    // ------------------------------------------------------------
    private val doublingBases: Set<String> by lazy { setOf(
        "run", "swim", "stop", "plan", "sit", "get", "put", "cut",
        "big", "hot", "sad", "fat", "thin", "wet", "red", "begin",
        "forget", "prefer", "admit", "control", "permit", "occur", "regret", "equip",
        "grab", "drop", "shop", "chat", "rob", "hug", "nod", "pat",
        "rub", "slip", "step", "trip", "wrap", "drag", "plot",
        "plug", "spot", "stir", "strap", "tap", "tip", "trap", "trot",
        "tug", "slim", "wed", "grin", "sin", "drug", "top", "star",
        "skin", "bag", "map", "pen", "ship", "bus", "gas", "kid",
        "program", "shut", "quit", "bet", "dig", "allot", "bar", "bat",
        "bid", "blog", "blot", "cap", "chip", "clip", "compel", "dip",
        "emit", "forbid", "grip", "hum", "jam", "knit", "log", "nap",
        "omit", "pet", "pin", "pop", "rebel", "refer", "confer", "scan", "shed",
        "shrug", "sip", "skip", "slap", "snap", "spin", "spit", "split",
        "submit", "tag", "trim", "upset", "zigzag", "babysit", "fulfil", "acquit",
        "fun", "pig", "quiz", "slot", "mug", "fog", "flag", "gut",
        "pan", "jar", "slam", "scrub", "mop", "brag", "clog", "dab",
        "debug", "flip", "hop", "jog", "nag", "patrol", "shred", "sob",
        "tan", "transfer", "zap", "unplug", "unzip", "whip", "skid", "cram",
        "deter", "flop", "stem", "transmit", "glum", "squat", "swap", "hem",
        "skim", "screenshot", "format", "spam", "scam", "vlog", "wag", "bud",
        "lob", "sidestep", "sled", "spar", "infer", "pit", "jot", "sun",
        "knot", "grit", "rip", "trek", "prod", "flap", "throb", "enrol",
        "rot", "peg", "expel", "thud", "web", "knob", "shrub", "sublet",
        "enamel", "fan", "net",
            "quarrel", "gravel", "shun", "wiretap", "chitchat", "rap",
        "gig", "carol", "bob", "unravel", "gag", "scab", "clot", "lug",
        "snug", "jab", "nickel", "rid", "sum",
            "annul", "slur", "jut", "snag", "lag", "remit", "snip",
        "snivel", "repel", "snog", "snub", "defer", "sop", "plod", "span",
        "plop", "revel", "entrap", "rig", "gel",
        "set",
        "ban", "beg", "chop", "clap", "commit", "drip", "zip", "hit",
        "let", "kidnap", "eavesdrop", "blur", "embed", "backstab", "lop", "beget",
        "housesit", "petsit", "dogsit", "catsit", "offset", "overrun", "outrun", "outbid",
        "input", "output", "preset", "drum", "worship",
        "dim", "drab", "fit", "flat", "glad", "grim", "mad",
        // مضاعفة: winner/winning وcancelled/cancelling وcanned/canning.
        "win", "cancel", "can",

    ) }

    // ------------------------------------------------------------
    // Helper: consonant + y ending check
    // مساعدة إملائية: هل تنتهي الكلمة بحرف ساكن ثم y، فتتحول y إلى i.
    // ------------------------------------------------------------
    private fun endsConsonantY(word: String): Boolean =
        word.length >= 2 && word.endsWith('y') && word[word.length - 2] !in "aeiou"

    // ------------------------------------------------------------
    // Helper: double the final consonant
    // مساعدة إملائية: مضاعفة الحرف الأخير للأصول المعينة فقط.
    // ------------------------------------------------------------
    private fun doubled(word: String): String =
        if (word in doublingBases && word.last() !in "aeiouwxy") word + word.last() else word

    // ------------------------------------------------------------
    // SECTION 5: MORPHOLOGY FUNCTIONS
    // قسم الدوال الصرفية: كل دالة تولّد صيغة ملتصقة كلمة واحدة، واسمها الإنجليزي معبّر ووصفها بالعربية.
    // ------------------------------------------------------------
    // ------------------------------------------------------------
    // Function: englishPluralSForm — plural s/es/ies
    // دالة جمع الأسماء المعدودة.
    // ------------------------------------------------------------
    /** دالة الجمع بـ s وes وies: city تصير cities وbox تصير boxes. */
    fun englishPluralSForm(noun: String): String = when (noun) {
        "today" -> "today"
        "child" -> "children"
        "milkman" -> "milkmen"
        "binman" -> "binmen"
        "postwoman" -> "postwomen"
        "chairwoman" -> "chairwomen"
        "journeyman" -> "journeymen"
        "craftsman" -> "craftsmen"
        "meatloaf" -> "meatloaves"
        "timpani" -> "timpani"
        "jellyfish" -> "jellyfish"
        "starfish" -> "starfish"
        "goldfish" -> "goldfish"
        "clownfish" -> "clownfish"
        "crayfish" -> "crayfish"
        "bison" -> "bison"
        "trout" -> "trout"
        "haddock" -> "haddock"
        "halibut" -> "halibut"
        "mackerel" -> "mackerel"
        "elk" -> "elk"
        "grouse" -> "grouse"
        "koi" -> "koi"
        "krill" -> "krill"
        "mantis" -> "mantises"
        "bagpipes" -> "bagpipes"
        "castanets" -> "castanets"
        "maracas" -> "maracas"
        "claves" -> "claves"
        "emphasis" -> "emphases"
        "criterion" -> "criteria"
        "phenomenon" -> "phenomena"
        "diagnosis" -> "diagnoses"
        "penis" -> "penises"
        "emoji" -> "emojis"
        "fungus" -> "fungi"
        "antenna" -> "antennae"
        "triceps" -> "triceps"
        "biceps" -> "biceps"
        "louse" -> "lice"
        "patriarch" -> "patriarchs"
        "oligarch" -> "oligarchs"
        "carafe" -> "carafes"
        "caribou" -> "caribou"
        "freshman" -> "freshmen"
        "foreman" -> "foremen"
        "thesis" -> "theses"
        "salesman" -> "salesmen"
        "fireman" -> "firemen"
        "snowman" -> "snowmen"
        "handyman" -> "handymen"
        "quiz" -> "quizzes"
        else -> addEnglishS(noun)
    }

    // ------------------------------------------------------------
    // Function: englishThirdPersonSForm — third-person s/es/ies
    // دالة صيغة الغائب للأفعال.
    // ------------------------------------------------------------
    /** دالة الغائب بـ s وes وies: study تصير studies وwatch تصير watches. */
    fun englishThirdPersonSForm(verb: String): String = when (verb) {
        "have" -> "has"
        "be" -> "is"
        "do" -> "does"
        "go" -> "goes"
        "undo" -> "undoes"
        "overdo" -> "overdoes"
        "quiz" -> "quizzes"
        else -> addEnglishS(verb)
    }

    // ------------------------------------------------------------
    // Helper: addEnglishS — shared s/es/ies spelling
    // مساعدة إملائية مشتركة لإضافة s وes وies وتحويل f/fe إلى ves حيث يصح.
    // ------------------------------------------------------------
    private fun addEnglishS(word: String): String = when {
        endsConsonantY(word) -> word.dropLast(1) + "ies"
        word.endsWith("s") || word.endsWith("x") || word.endsWith("z") ||
            word.endsWith("ch") || word.endsWith("sh") -> word + "es"
        word == "giraffe" -> "giraffes"
        word == "fisherman" -> "fishermen"
        word == "postman" -> "postmen"
        word == "cameraman" -> "cameramen"
        word == "salesperson" -> "salespeople"
        word == "bookshelf" -> "bookshelves"
        word == "chilli" -> "chillies"
        word in setOf("hero", "tomato", "potato", "echo", "volcano", "veto", "mosquito") -> word + "es"
        word.endsWith("fe") -> word.dropLast(2) + "ves"
        word in setOf("life", "wife", "knife", "leaf", "wolf") ->
            if (word.endsWith("fe")) word.dropLast(2) + "ves" else word.dropLast(1) + "ves"
        else -> word + "s"
    }

    // ------------------------------------------------------------
    // Function: englishIngForm — -ing form
    // دالة صيغة ing مع حذف e ومضاعفة الحرف حيث يصح.
    // ------------------------------------------------------------
    /** دالة ing مع حذف e ومضاعفة الحرف: write تصير writing وrun تصير running وbe تصير being. */
    fun englishIngForm(verb: String): String = when {
        verb == "be" -> "being"
        verb == "dye" -> "dyeing"
        verb == "sync" -> "syncing"
        verb == "singe" -> "singeing"
        verb == "boogie" -> "boogieing"
        verb.endsWith("ie") -> verb.dropLast(2) + "ying"
        verb.endsWith("c") -> verb + "king"
        verb.endsWith("e") && !verb.endsWith("ee") && !verb.endsWith("ye") &&
            !verb.endsWith("oe") && verb.length > 2 -> verb.dropLast(1) + "ing"
        else -> doubled(verb) + "ing"
    }

    // ------------------------------------------------------------
    // Function: englishRegularPastEdForm — regular past -ed
    // دالة الماضي المنتظم؛ المنتهية بـ e تأخذ d فقط، وغير المنتظمة لا تدخلها.
    // ------------------------------------------------------------
    /** دالة الماضي المنتظم بـ ed: walk تصير walked وstudy تصير studied وstop تصير stopped. */
    fun englishRegularPastEdForm(verb: String): String = when {
        verb == "sync" -> "synced"
        verb.endsWith("c") -> verb + "ked"
        endsConsonantY(verb) -> verb.dropLast(1) + "ied"
        verb.endsWith("e") -> verb + "d"
        else -> doubled(verb) + "ed"
    }

    // ------------------------------------------------------------
    // Function: englishComparativeErForm — comparative -er
    // دالة التفضيل للصفات القصيرة المعينة فقط.
    // ------------------------------------------------------------
    /** دالة التفضيل بـ er للصفات المعينة: big تصير bigger وhappy تصير happier. */
    fun englishComparativeErForm(adjective: String): String = when {
        endsConsonantY(adjective) -> adjective.dropLast(1) + "ier"
        adjective.endsWith("e") -> adjective + "r"
        else -> doubled(adjective) + "er"
    }

    // ------------------------------------------------------------
    // Function: englishSuperlativeEstForm — superlative -est
    // دالة الأعلى للصفات القصيرة المعينة فقط.
    // ------------------------------------------------------------
    /** دالة الأعلى بـ est للصفات المعينة: big تصير biggest وhappy تصير happiest. */
    fun englishSuperlativeEstForm(adjective: String): String = when {
        endsConsonantY(adjective) -> adjective.dropLast(1) + "iest"
        adjective.endsWith("e") -> adjective + "st"
        else -> doubled(adjective) + "est"
    }

    // ------------------------------------------------------------
    // Function: englishAdverbLyForm — adverb -ly
    // دالة الظرف بلاحقة ly للصفات المعينة.
    // ------------------------------------------------------------
    /** دالة الظرف بـ ly: quick تصير quickly وhappy تصير happily وgentle تصير gently. */
    fun englishAdverbLyForm(adjective: String): String = when (adjective) {
        "sly" -> "slyly"
        "true" -> "truly"
        "whole" -> "wholly"
        "full" -> "fully"
        "dull" -> "dully"
        "shrill" -> "shrilly"
        "public" -> "publicly"
        "day" -> "daily"
        else -> when {
            endsConsonantY(adjective) -> adjective.dropLast(1) + "ily"
            adjective.endsWith("le") && adjective.length > 2 &&
                adjective[adjective.length - 3] !in "aeiou" -> adjective.dropLast(1) + "y"
            adjective.endsWith("ic") -> adjective + "ally"
            else -> adjective + "ly"
        }
    }

    // ------------------------------------------------------------
    // Function: englishPossessiveApostropheSForm — possessive 's
    // دالة الملكية الملتصقة للأسماء المعدودة.
    // ------------------------------------------------------------
    /** دالة الملكية بـ 's ملتصقة: book تصير book's وcity تصير city's. */
    fun englishPossessiveApostropheSForm(noun: String): String = noun + "'s"

    // ------------------------------------------------------------
    // Function: englishUnPrefixForm — un- negative prefix
    // دالة النفي بسابقة un للصفات المعينة.
    // ------------------------------------------------------------
    /** دالة النفي بـ un ملتصقة: happy تصير unhappy. */
    fun englishUnPrefixForm(adjective: String): String = "un" + adjective

    // ------------------------------------------------------------
    // Function: englishRePrefixForm — re- prefix
    // دالة الإعادة بسابقة re للأفعال المعينة.
    // ------------------------------------------------------------
    /** دالة الإعادة بـ re ملتصقة: write تصير rewrite. */
    fun englishRePrefixForm(verb: String): String = "re" + verb

    // ------------------------------------------------------------
    // Function: englishNessNounForm — -ness noun
    // دالة المصدر بلاحقة ness للصفات المعينة.
    // ------------------------------------------------------------
    /** دالة المصدر بـ ness: happy تصير happiness. */
    fun englishNessNounForm(adjective: String): String = when (adjective) {
        "busy" -> "busyness"
        else -> if (endsConsonantY(adjective)) adjective.dropLast(1) + "iness"
            else adjective + "ness"
    }

    // ------------------------------------------------------------
    // Function: englishAgentErNounForm — agent -er noun
    // دالة اسم الفاعل بلاحقة er للأفعال المعينة.
    // ------------------------------------------------------------
    /** دالة اسم الفاعل بـ er: teach تصير teacher وrun تصير runner. */
    fun englishAgentErNounForm(verb: String): String = when (verb) {
        "object" -> "objector"
        "edit" -> "editor"
        "practice" -> "practitioner"
        "create" -> "creator"
        "educate" -> "educator"
        "govern" -> "governor"
        "illustrate" -> "illustrator"
        "imitate" -> "imitator"
        "instruct" -> "instructor"
        "investigate" -> "investigator"
        "operate" -> "operator"
        "regulate" -> "regulator"
        "restrict" -> "restrictor"
        "select" -> "selector"
        "tolerate" -> "tolerator"
        "translate" -> "translator"
        "calculate" -> "calculator"
        "communicate" -> "communicator"
        "detect" -> "detector"
        "beg" -> "beggar"
        "sightsee" -> "sightseer"
        "fumigate" -> "fumigator"
        "exterminate" -> "exterminator"
        "excavate" -> "excavator"
        "germinate" -> "germinator"
        "incubate" -> "incubator"
        "percolate" -> "percolator"
        "pulsate" -> "pulsator"
        else -> when {
            endsConsonantY(verb) -> verb.dropLast(1) + "ier"
            verb.endsWith("e") && !verb.endsWith("ee") -> verb + "r"
            else -> doubled(verb) + "er"
        }
    }

    // ------------------------------------------------------------
    // Function: englishFulAdjectiveForm — -ful adjective
    // دالة الصفة بلاحقة ful للأسماء المعينة.
    // ------------------------------------------------------------
    /** دالة الصفة بـ ful: beauty تصير beautiful وhope تصير hopeful. */
    fun englishFulAdjectiveForm(noun: String): String =
        if (endsConsonantY(noun)) noun.dropLast(1) + "iful" else noun + "ful"

    // ------------------------------------------------------------
    // Function: englishLessAdjectiveForm — -less adjective
    // دالة الصفة بلاحقة less للأسماء المعينة.
    // ------------------------------------------------------------
    /** دالة الصفة بـ less: hope تصير hopeless. */
    fun englishLessAdjectiveForm(noun: String): String = noun + "less"

    // ------------------------------------------------------------
    // Function: englishAbleAdjectiveForm — -able adjective
    // دالة القابلية بلاحقة able للأفعال المعينة.
    // ------------------------------------------------------------
    /** دالة القابلية بـ able: read تصير readable وrely تصير reliable. */
    fun englishAbleAdjectiveForm(verb: String): String = when (verb) {
        "suggest" -> "suggestible"
        "apply" -> "applicable"
        "arbitrate" -> "arbitrable"
        "corrode" -> "corrodible"
        "submerge" -> "submergible"
        "change" -> "changeable"
        "manage" -> "manageable"
        "replace" -> "replaceable"
        "control" -> "controllable"
        "skate" -> "skateable"
        "rip" -> "rippable"
        else -> when {
        endsConsonantY(verb) -> verb.dropLast(1) + "iable"
        verb.endsWith("e") && verb !in setOf("see", "agree", "disagree", "be") ->
            verb.dropLast(1) + "able"
        // مضاعفة الحرف حيث تصح: program تصير programmable لا programable.
        else -> doubled(verb) + "able"
        }
    }

    // ------------------------------------------------------------
    // Function: englishTionNounForm — -tion/-ation/-sion noun
    // دالة اسم tion وation وsion من الفعل المعين، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة اسم tion: create تصير creation وdecide تصير decision وapply تصير application. */
    fun englishTionNounForm(verb: String): String = when (verb) {
        "add" -> "addition"
        "distill" -> "distillation"
        "deport" -> "deportation"
        "configure" -> "configuration"
        "announce" -> "annunciation"
        "design" -> "designation"
        "unite" -> "union"
        "commit" -> "commission"
        "excite" -> "excitation"
        "compile" -> "compilation"
        "reform" -> "reformation"
        "conceive" -> "conception"
        "condense" -> "condensation"
        "devalue" -> "devaluation"
        "transcribe" -> "transcription"
        "oblige" -> "obligation"
        "liaise" -> "liaison"
        "remit" -> "remission"
        "repel" -> "repulsion"
        "perturb" -> "perturbation"
        "rescind" -> "rescission"
        "transpire" -> "transpiration"
        "retard" -> "retardation"
        "transfigure" -> "transfiguration"
        "repute" -> "reputation"
        "revoke" -> "revocation"
        "preclude" -> "preclusion"
        "ordain" -> "ordination"
        "absolve" -> "absolution"
        "abstain" -> "abstention"
        "redeem" -> "redemption"
        "exalt" -> "exaltation"
        "intercede" -> "intercession"
        "conform" -> "conformation"
        "conserve" -> "conservation"
        "incline" -> "inclination"
        "intervene" -> "intervention"
        "intrude" -> "intrusion"
        "invoke" -> "invocation"
        "presume" -> "presumption"
        "proclaim" -> "proclamation"
        "supplement" -> "supplementation"
        "secede" -> "secession"
        "admonish" -> "admonition"
        "extinct" -> "extinction"
        "transmute" -> "transmutation"
        "transpose" -> "transposition"
        "manifest" -> "manifestation"
        "revolt" -> "revolution"
        "revert" -> "reversion"
        "revel" -> "revelation"
        "degrade" -> "degradation"
        "deform" -> "deformation"
        "solicit" -> "solicitation"
        "augment" -> "augmentation"
        "attest" -> "attestation"
        "renounce" -> "renunciation"
        "crucify" -> "crucifixion"
        "apprehend" -> "apprehension"
        "lament" -> "lamentation"
        "juxtapose" -> "juxtaposition"
        "convene" -> "convention"
        "corrode" -> "corrosion"
        "decompose" -> "decomposition"
        "regress" -> "regression"
        "convulse" -> "convulsion"
        "extradite" -> "extradition"
        "submerge" -> "submersion"
        "infuse" -> "infusion"
        "diverge" -> "diversion"
        "abolish" -> "abolition"
        "absorb" -> "absorption"
        "accuse" -> "accusation"
        "acquire" -> "acquisition"
        "admire" -> "admiration"
        "admit" -> "admission"
        "assume" -> "assumption"
        "attend" -> "attention"
        "cease" -> "cessation"
        "cite" -> "citation"
        "collide" -> "collision"
        "compare" -> "comparison"
        "compel" -> "compulsion"
        "compete" -> "competition"
        "concede" -> "concession"
        "conclude" -> "conclusion"
        "condemn" -> "condemnation"
        "confess" -> "confession"
        "consume" -> "consumption"
        "contend" -> "contention"
        "deceive" -> "deception"
        "decide" -> "decision"
        "declare" -> "declaration"
        "define" -> "definition"
        "delete" -> "deletion"
        "demolish" -> "demolition"
        "depress" -> "depression"
        "deprive" -> "deprivation"
        "derive" -> "derivation"
        "describe" -> "description"
        "desert" -> "desertion"
        "destroy" -> "destruction"
        "determine" -> "determination"
        "devote" -> "devotion"
        "discuss" -> "discussion"
        "dispose" -> "disposition"
        "distinguish" -> "distinction"
        "divide" -> "division"
        "document" -> "documentation"
        "emit" -> "emission"
        "erode" -> "erosion"
        "evade" -> "evasion"
        "evolve" -> "evolution"
        "examine" -> "examination"
        "exclude" -> "exclusion"
        "execute" -> "execution"
        "expand" -> "expansion"
        "expire" -> "expiration"
        "explain" -> "explanation"
        "explode" -> "explosion"
        "explore" -> "exploration"
        "express" -> "expression"
        "extend" -> "extension"
        "flirt" -> "flirtation"
        "form" -> "formation"
        "found" -> "foundation"
        "imagine" -> "imagination"
        "imply" -> "implication"
        "impose" -> "imposition"
        "improvise" -> "improvisation"
        "include" -> "inclusion"
        "induce" -> "induction"
        "intend" -> "intention"
        "introduce" -> "introduction"
        "invade" -> "invasion"
        "move" -> "motion"
        "observe" -> "observation"
        "omit" -> "omission"
        "oppose" -> "opposition"
        "perceive" -> "perception"
        "perfect" -> "perfection"
        "permit" -> "permission"
        "persuade" -> "persuasion"
        "pollute" -> "pollution"
        "possess" -> "possession"
        "prepare" -> "preparation"
        "preserve" -> "preservation"
        "produce" -> "production"
        "promote" -> "promotion"
        "pronounce" -> "pronunciation"
        "propose" -> "proposition"
        "provide" -> "provision"
        "provoke" -> "provocation"
        "publish" -> "publication"
        "quote" -> "quotation"
        "receive" -> "reception"
        "recognize" -> "recognition"
        "recommend" -> "recommendation"
        "reduce" -> "reduction"
        "register" -> "registration"
        "relate" -> "relation"
        "repeat" -> "repetition"
        "represent" -> "representation"
        "reserve" -> "reservation"
        "resolve" -> "resolution"
        "restore" -> "restoration"
        "retain" -> "retention"
        "reveal" -> "revelation"
        "revise" -> "revision"
        "satisfy" -> "satisfaction"
        "sense" -> "sensation"
        "solve" -> "solution"
        "submit" -> "submission"
        "suspect" -> "suspicion"
        "tax" -> "taxation"
        "tempt" -> "temptation"
        "transform" -> "transformation"
        "transport" -> "transportation"
        "vary" -> "variation"
        "adapt" -> "adaptation"
        "attribute" -> "attribution"
        "combine" -> "combination"
        "complete" -> "completion"
        "compose" -> "composition"
        "compute" -> "computation"
        "continue" -> "continuation"
        "contribute" -> "contribution"
        "convert" -> "conversion"
        "convince" -> "conviction"
        "expect" -> "expectation"
        "limit" -> "limitation"
        "present" -> "presentation"
        "separate" -> "separation"
        "administer" -> "administration"
        "affirm" -> "affirmation"
        "alter" -> "alteration"
        "cancel" -> "cancellation"
        "confirm" -> "confirmation"
        "confront" -> "confrontation"
        "consider" -> "consideration"
        "consult" -> "consultation"
        "exploit" -> "exploitation"
        "implement" -> "implementation"
        "inform" -> "information"
        "inspire" -> "inspiration"
        "install" -> "installation"
        "interpret" -> "interpretation"
        "invite" -> "invitation"
        "occupy" -> "occupation"
        "relax" -> "relaxation"
        "inhabit" -> "inhabitation"
        "console" -> "consolation"
        "ferment" -> "fermentation"
        "strangle" -> "strangulation"
        "disembark" -> "disembarkation"
        "expel" -> "expulsion"
        "suspend" -> "suspension"
        "detain" -> "detention"
        "perspire" -> "perspiration"
        else -> when {
            verb.endsWith("ify") -> verb.dropLast(3) + "ification"
            verb.endsWith("ize") -> verb.dropLast(3) + "ization"
            endsConsonantY(verb) -> verb.dropLast(1) + "ication"
            verb.endsWith("e") -> verb.dropLast(1) + "ion"
            else -> verb + "ion"
        }
    }

    // ------------------------------------------------------------
    // Function: englishItyNounForm — -ity/-ty noun
    // دالة اسم ity وty من الصفة المعينة، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة اسم ity وty: active تصير activity وpossible تصير possibility وsafe تصير safety. */
    fun englishItyNounForm(adjective: String): String = when (adjective) {
        "celebrate" -> "celebrity"
        "anxious" -> "anxiety"
        "accurate" -> "accuracy"
        "acute" -> "acuity"
        "adequate" -> "adequacy"
        "common" -> "commonality"
        "delicate" -> "delicacy"
        "immediate" -> "immediacy"
        "instant" -> "instantaneity"
        "intimate" -> "intimacy"
        "contemporary" -> "contemporaneity"
        "sparse" -> "sparsity"
        "edible" -> "edibility"
        "inedible" -> "inedibility"
        "inaccurate" -> "inaccuracy"
        "inadequate" -> "inadequacy"
        "renewable" -> "renewability"
        "recyclable" -> "recyclability"
        "literate" -> "literacy"
        "illiterate" -> "illiteracy"
        "oblique" -> "obliquity"
        "supreme" -> "supremacy"
        "atrocious" -> "atrocity"
        "intricate" -> "intricacy"
        "plausible" -> "plausibility"
        "tangible" -> "tangibility"
        "liable" -> "liability"
        "nude" -> "nudity"
        "simultaneous" -> "simultaneity"
        "infinite" -> "infinity"
        "obscure" -> "obscurity"
        "solemn" -> "solemnity"
        "grave" -> "gravity"
        "frail" -> "frailty"
        "hostile" -> "hostility"
        "anonymous" -> "anonymity"
        "unanimous" -> "unanimity"
        "serene" -> "serenity"
        "fertile" -> "fertility"
        "sterile" -> "sterility"
        "masculine" -> "masculinity"
        "feminine" -> "femininity"
        "juvenile" -> "juvenility"
        "gullible" -> "gullibility"
        "insincere" -> "insincerity"
        "crude" -> "crudity"
        "spontaneous" -> "spontaneity"
        "spherical" -> "sphericity"
        "impeccable" -> "impeccability"
        "negligible" -> "negligibility"
        "feasible" -> "feasibility"
        "credible" -> "credibility"
        "illegible" -> "illegibility"
        "amiable" -> "amiability"
        "viable" -> "viability"
        "agile" -> "agility"
        "sublime" -> "sublimity"
        "adverse" -> "adversity"
        "captive" -> "captivity"
        "notable" -> "notability"
        "notorious" -> "notoriety"
        "mediocre" -> "mediocrity"
        "eccentric" -> "eccentricity"
        "docile" -> "docility"
        "futile" -> "futility"
        "tactile" -> "tactility"
        "versatile" -> "versatility"
        "volatile" -> "volatility"
        "degenerate" -> "degeneracy"
        "verbose" -> "verbosity"
        "grandiose" -> "grandiosity"
        "servile" -> "servility"
        "monstrous" -> "monstrosity"
        "impious" -> "impiety"
        "exemplary" -> "exemplarity"
        "convex" -> "convexity"
        "concave" -> "concavity"
        "contiguous" -> "contiguity"
        "dexterous" -> "dexterity"
        "alkaline" -> "alkalinity"
        "audacious" -> "audacity"
        "amenable" -> "amenability"
        "native" -> "nativity"
        "dishonest" -> "dishonesty"
        "disloyal" -> "disloyalty"
        "amicable" -> "amicability"
        "eligible" -> "eligibility"
        "susceptible" -> "susceptibility"
        "vain" -> "vanity"
        "accountable" -> "accountability"
        "unsuitable" -> "unsuitability"
        "unavailable" -> "unavailability"
        "ineligible" -> "ineligibility"
        "unbelievable" -> "unbelievability"
        "incomparable" -> "incomparability"
        "overactive" -> "overactivity"
        "unreliable" -> "unreliability"
        "memorable" -> "memorability"
        "recognisable" -> "recognisability"
        "understandable" -> "understandability"
        "wearable" -> "wearability"
        "adjustable" -> "adjustability"
        "admirable" -> "admirability"
        "agreeable" -> "agreeability"
        "applicable" -> "applicability"
        "bearable" -> "bearability"
        "compatible" -> "compatibility"
        "convertible" -> "convertibility"
        "disposable" -> "disposability"
        "foreseeable" -> "foreseeability"
        "forgivable" -> "forgivability"
        "identifiable" -> "identifiability"
        "imaginable" -> "imaginability"
        "immutable" -> "immutability"
        "impassable" -> "impassability"
        "inexcusable" -> "inexcusability"
        "inexplicable" -> "inexplicability"
        "inflexible" -> "inflexibility"
        "inhospitable" -> "inhospitality"
        "insatiable" -> "insatiability"
        "inseparable" -> "inseparability"
        "intangible" -> "intangibility"
        "intelligible" -> "intelligibility"
        "interchangeable" -> "interchangeability"
        "intolerable" -> "intolerability"
        "invincible" -> "invincibility"
        "invulnerable" -> "invulnerability"
        "irreconcilable" -> "irreconcilability"
        "irreplaceable" -> "irreplaceability"
        "irresistible" -> "irresistibility"
        "irreversible" -> "irreversibility"
        "irrevocable" -> "irrevocability"
        "justifiable" -> "justifiability"
        "legible" -> "legibility"
        "liveable" -> "liveability"
        "navigable" -> "navigability"
        "negotiable" -> "negotiability"
        "observable" -> "observability"
        "passable" -> "passability"
        "payable" -> "payability"
        "perceptible" -> "perceptibility"
        "permissible" -> "permissibility"
        "predictable" -> "predictability"
        "recoverable" -> "recoverability"
        "reversible" -> "reversibility"
        "deplorable" -> "deplorability"
        "lamentable" -> "lamentability"
        "luminous" -> "luminosity"
        "canonical" -> "canonicity"
        "calamitous" -> "calamity"
        "acidic" -> "acidity"
        "tenacious" -> "tenacity"
        "inhumane" -> "inhumanity"
        "barbaric" -> "barbarity"
        "irritable" -> "irritability"
        "livid" -> "lividity"
        "placid" -> "placidity"
        "able" -> "ability"
        "accessible" -> "accessibility"
        "ambiguous" -> "ambiguity"
        "antique" -> "antiquity"
        "brief" -> "brevity"
        "capable" -> "capability"
        "continuous" -> "continuity"
        "curious" -> "curiosity"
        "divine" -> "divinity"
        "durable" -> "durability"
        "enormous" -> "enormity"
        "equal" -> "equality"
        "false" -> "falsity"
        "flexible" -> "flexibility"
        "fragile" -> "fragility"
        "generous" -> "generosity"
        "humble" -> "humility"
        "identical" -> "identity"
        "impossible" -> "impossibility"
        "improbable" -> "improbability"
        "incapable" -> "incapability"
        "incredible" -> "incredibility"
        "inevitable" -> "inevitability"
        "invisible" -> "invisibility"
        "irresponsible" -> "irresponsibility"
        "mobile" -> "mobility"
        "multiple" -> "multiplicity"
        "necessary" -> "necessity"
        "noble" -> "nobility"
        "opaque" -> "opacity"
        "portable" -> "portability"
        "possible" -> "possibility"
        "probable" -> "probability"
        "profitable" -> "profitability"
        "real" -> "reality"
        "responsible" -> "responsibility"
        "sensible" -> "sensibility"
        "simple" -> "simplicity"
        "sociable" -> "sociability"
        "stable" -> "stability"
        "sustainable" -> "sustainability"
        "visible" -> "visibility"
        "vulnerable" -> "vulnerability"
        "certain" -> "certainty"
        "cruel" -> "cruelty"
        "difficult" -> "difficulty"
        "entire" -> "entirety"
        "honest" -> "honesty"
        "loyal" -> "loyalty"
        "modest" -> "modesty"
        "naive" -> "naivety"
        "novel" -> "novelty"
        "royal" -> "royalty"
        "safe" -> "safety"
        "sober" -> "sobriety"
        "subtle" -> "subtlety"
        "clear" -> "clarity"
        "eternal" -> "eternity"
        "inaccessible" -> "inaccessibility"
        "profound" -> "profundity"
        else -> if (adjective.endsWith("e")) adjective.dropLast(1) + "ity"
            else adjective + "ity"
    }

    // ------------------------------------------------------------
    // Function: englishAlSuffixForm — -al/-ical adjective or noun
    // دالة لاحقة al وical من الاسم أو الفعل المعين، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة al وical: nation تصير national وhistory تصير historical وarrive تصير arrival. */
    fun englishAlSuffixForm(base: String): String = when (base) {
        "try" -> "trial"
        "acquit" -> "acquittal"
        "commit" -> "committal"
        "transmit" -> "transmittal"
        "college" -> "collegial"
        "calendar" -> "calendrical"
        "climate" -> "climatic"
        "vehicle" -> "vehicular"
        "funeral" -> "funereal"
        "parliament" -> "parliamentary"
        "planet" -> "planetary"
        "governor" -> "gubernatorial"
        "territory" -> "territorial"
        "volcano" -> "volcanic"
        "mammal" -> "mammalian"
        "defer" -> "deferral"
        "aspect" -> "aspectual"
        "attitude" -> "attitudinal"
        "fact" -> "factual"
        "skeleton" -> "skeletal"
        "television" -> "televisual"
        "diarrhea" -> "diarrheal"
        "triangle" -> "triangular"
        "theater" -> "theatrical"
        "doctorate" -> "doctoral"
        "emphasis" -> "emphatic"
        "circumstance" -> "circumstantial"
        "phenomenon" -> "phenomenal"
        "chaos" -> "chaotic"
        "diagnosis" -> "diagnostic"
        "vagina" -> "vaginal"
        "parasite" -> "parasitic"
        "fungus" -> "fungal"
        "epilepsy" -> "epileptic"
        "cyst" -> "cystic"
        "palate" -> "palatal"
        "cylinder" -> "cylindrical"
        "academy" -> "academic"
        "orbit" -> "orbital"
        "agriculture" -> "agricultural"
        "alphabet" -> "alphabetical"
        "benefit" -> "beneficial"
        "category" -> "categorical"
        "cell" -> "cellular"
        "centre" -> "central"
        "ceremony" -> "ceremonial"
        "chemistry" -> "chemical"
        "circle" -> "circular"
        "classic" -> "classical"
        "clerk" -> "clerical"
        "comedy" -> "comical"
        "community" -> "communal"
        "confidence" -> "confidential"
        "culture" -> "cultural"
        "differ" -> "differential"
        "edit" -> "editorial"
        "electricity" -> "electrical"
        "exist" -> "existential"
        "experience" -> "experiential"
        "face" -> "facial"
        "family" -> "familial"
        "fate" -> "fatal"
        "finance" -> "financial"
        "geography" -> "geographical"
        "grammar" -> "grammatical"
        "history" -> "historical"
        "idea" -> "ideal"
        "industry" -> "industrial"
        "influence" -> "influential"
        "machine" -> "mechanical"
        "marriage" -> "marital"
        "mathematics" -> "mathematical"
        "maximum" -> "maximal"
        "medicine" -> "medical"
        "memory" -> "memorial"
        "method" -> "methodical"
        "minimum" -> "minimal"
        "mother" -> "maternal"
        "father" -> "paternal"
        "nature" -> "natural"
        "nose" -> "nasal"
        "office" -> "official"
        "period" -> "periodical"
        "pharmacy" -> "pharmaceutical"
        "philosophy" -> "philosophical"
        "physics" -> "physical"
        "politics" -> "political"
        "practice" -> "practical"
        "president" -> "presidential"
        "psychology" -> "psychological"
        "race" -> "racial"
        "resident" -> "residential"
        "secretary" -> "secretarial"
        "sex" -> "sexual"
        "surgery" -> "surgical"
        "technology" -> "technological"
        "theatre" -> "theatrical"
        "theory" -> "theoretical"
        "tutor" -> "tutorial"
        "virus" -> "viral"
        "vision" -> "visual"
        "voice" -> "vocal"
        "flower" -> "floral"
        "focus" -> "focal"
        "fund" -> "fundamental"
        "metal" -> "metallic"
        "number" -> "numerical"
        "part" -> "partial"
        "reason" -> "rational"
        "society" -> "social"
        "type" -> "typical"
        "empire" -> "imperial"
        "initiate" -> "initial"
        "judge" -> "judicial"
        "sun" -> "solar"
        "element" -> "elementary"
        "biology" -> "biological"
        "economy" -> "economical"
        "air" -> "aerial"
        "bury" -> "burial"
        "concept" -> "conceptual"
        "congress" -> "congressional"
        "context" -> "contextual"
        "crime" -> "criminal"
        "deny" -> "denial"
        "election" -> "electoral"
        "habit" -> "habitual"
        "portion" -> "proportional"
        "spirit" -> "spiritual"
        "term" -> "terminal"
        "algae" -> "algal"
        else -> when {
            endsConsonantY(base) -> base.dropLast(1) + "ical"
            base.endsWith("e") -> base.dropLast(1) + "al"
            else -> base + "al"
        }
    }

    // ------------------------------------------------------------
    // Function: englishYAdjectiveForm — -y adjective
    // دالة صفة y من الاسم أو الفعل المعين، مع حذف e ومضاعفة الحرف حيث يصح.
    // ------------------------------------------------------------
    /** دالة صفة y: health تصير healthy وrain تصير rainy وsun تصير sunny وspeed تصير speedy. */
    fun englishYAdjectiveForm(base: String): String = when (base) {
        "chop" -> "choppy"
        "zip" -> "zippy"
        "drip" -> "drippy"
        "cat" -> "catty"
        "dog" -> "doggy"
        "leg" -> "leggy"
        "egg" -> "eggy"
        "lip" -> "lippy"
        "hip" -> "hippy"
        "rat" -> "ratty"
        "frog" -> "froggy"
        "bit" -> "bitty"
        "gap" -> "gappy"
        "gum" -> "gummy"
        "mate" -> "matey"
        "grub" -> "grubby"
        "bog" -> "boggy"
        "crepe" -> "crepey"
        "fauxfur" -> "fauxfurry"
        "gravel" -> "gravelly"
        "choose" -> "choosy"
        "fire" -> "fiery"
        "slip" -> "slippery"
        "smile" -> "smiley"
        "price" -> "pricey"
        "home" -> "homely"
        "live" -> "lively"
        "love" -> "lovely"
        "winter" -> "wintry"
        "wear" -> "weary"
        "wool" -> "woolly"
        "anger" -> "angry"
        else -> when {
            base in doublingBases && base.last() !in "aeiouwxy" -> base + base.last() + "y"
            base.endsWith("e") -> base.dropLast(1) + "y"
            else -> base + "y"
        }
    }

    // ------------------------------------------------------------
    // Function: englishIzeIfyVerbForm — -ize/-ify verb
    // دالة فعل ize وify من الصفة أو الاسم المعين، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة فعل ize وify: real تصير realize وsimple تصير simplify وcategory تصير categorize. */
    fun englishIzeIfyVerbForm(base: String): String = when (base) {
        "dense" -> "densify"
        "rare" -> "rarefy"
        "rigid" -> "rigidify"
        "temporary" -> "temporize"
        "tender" -> "tenderize"
        "ugly" -> "uglify"
        "humid" -> "humidify"
        "monetary" -> "monetize"
        "speech" -> "speechify"
        "beauty" -> "beautify"
        "certain" -> "certify"
        "code" -> "codify"
        "democracy" -> "democratize"
        "diverse" -> "diversify"
        "dramatic" -> "dramatize"
        "economics" -> "economize"
        "electric" -> "electrify"
        "example" -> "exemplify"
        "false" -> "falsify"
        "industry" -> "industrialize"
        "intense" -> "intensify"
        "just" -> "justify"
        "legitimate" -> "legitimize"
        "liquid" -> "liquefy"
        "maximum" -> "maximize"
        "mechanical" -> "mechanize"
        "minimum" -> "minimize"
        "nation" -> "nationalize"
        "note" -> "notify"
        "person" -> "personify"
        "politics" -> "politicize"
        "pure" -> "purify"
        "quality" -> "qualify"
        "sign" -> "signify"
        "simple" -> "simplify"
        "solid" -> "solidify"
        "stable" -> "stabilize"
        "system" -> "systematize"
        "unit" -> "unify"
        "clear" -> "clarify"
        "class" -> "classify"
        "mechanic" -> "mechanize"
        "penalty" -> "penalize"
        "verb" -> "verbalize"
        "vile" -> "vilify"
        "acid" -> "acidify"
        "globe" -> "globalize"
        "valid" -> "validate"
        "ample" -> "amplify"
        "prior" -> "prioritize"
        else -> when {
            endsConsonantY(base) -> base.dropLast(1) + "ize"
            base.endsWith("e") -> base.dropLast(1) + "ize"
            else -> base + "ize"
        }
    }

    // ------------------------------------------------------------
    // Function: englishAnceEnceNounForm — -ance/-ence/-ancy/-ency noun
    // دالة اسم ance وence وancy وency من الصفة أو الفعل المعين، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة اسم ance وence: important تصير importance وexist تصير existence وurgent تصير urgency. */
    fun englishAnceEnceNounForm(base: String): String = when (base) {
        "obey" -> "obedience"
        "disobey" -> "disobedience"
        "admit" -> "admittance"
        "ally" -> "alliance"
        "apply" -> "appliance"
        "differ" -> "difference"
        "pretend" -> "pretence"
        "provide" -> "providence"
        "suspend" -> "suspense"
        "infer" -> "inference"
        "transfer" -> "transference"
        "abstain" -> "abstinence"
        "coexist" -> "coexistence"
        "prevail" -> "prevalence"
        "indulge" -> "indulgence"
        "confer" -> "conference"
        "defer" -> "deference"
        "subsist" -> "subsistence"
        "consistent" -> "consistency"
        "constant" -> "constancy"
        "lenient" -> "leniency"
        "infrequent" -> "infrequency"
        "insufficient" -> "insufficiency"
        "inefficient" -> "inefficiency"
        "militant" -> "militancy"
        "potent" -> "potency"
        "ardent" -> "ardency"
        "proficient" -> "proficiency"
        "contingent" -> "contingency"
        "cogent" -> "cogency"
        "delinquent" -> "delinquency"
        "blatant" -> "blatancy"
        "pertain" -> "pertinence"
        "converge" -> "convergence"
        "buoyant" -> "buoyancy"
        "despondent" -> "despondency"
        "repent" -> "repentance"
        "diverge" -> "divergence"
        "agent" -> "agency"
        "current" -> "currency"
        "decent" -> "decency"
        "deficient" -> "deficiency"
        "dependent" -> "dependency"
        "efficient" -> "efficiency"
        "fluent" -> "fluency"
        "frequent" -> "frequency"
        "occupy" -> "occupancy"
        "pregnant" -> "pregnancy"
        "resident" -> "residency"
        "sufficient" -> "sufficiency"
        "tend" -> "tendency"
        "transparent" -> "transparency"
        "urgent" -> "urgency"
        "vacant" -> "vacancy"
        "defy" -> "defiance"
        "maintain" -> "maintenance"
        "occur" -> "occurrence"
        "prefer" -> "preference"
        "present" -> "presence"
        "refer" -> "reference"
        "rely" -> "reliance"
        "remember" -> "remembrance"
        "sustain" -> "sustenance"
        "enter" -> "entrance"
        "deter" -> "deterrence"
        "adjacent" -> "adjacency"
        "temperate" -> "temperance"
        "redundant" -> "redundancy"
        "hesitant" -> "hesitancy"
        "stagnant" -> "stagnancy"
        "vibrant" -> "vibrancy"
        "translucent" -> "translucency"
        "pungent" -> "pungency"
        "stringent" -> "stringency"
        else -> when {
            base.endsWith("ant") || base.endsWith("ent") -> base.dropLast(1) + "ce"
            base in setOf("coincide", "correspond", "depend", "emerge", "exist", "insist", "interfere", "persist", "reside") ->
                (if (base.endsWith("e")) base.dropLast(1) else base) + "ence"
            else -> (if (base.endsWith("e")) base.dropLast(1) else base) + "ance"
        }
    }

    // ------------------------------------------------------------
    // Function: englishIveAdjectiveForm — -ive adjective
    // دالة الصفة بلاحقة ive من الفعل أو الاسم المعين، مع استثناءات إملائية.
    // ------------------------------------------------------------
    /** دالة صفة ive: construct تصير constructive وdescribe تصير descriptive وact تصير active. */
    fun englishIveAdjectiveForm(base: String): String = when (base) {
        "oxidize" -> "oxidative"
        "accuse" -> "accusative"
        "concede" -> "concessive"
        "succeed" -> "successive"
        "exceed" -> "excessive"
        "permit" -> "permissive"
        "attend" -> "attentive"
        "erode" -> "erosive"
        "intrude" -> "intrusive"
        "emit" -> "emissive"
        "transmit" -> "transmissive"
        "augment" -> "augmentative"
        "corrode" -> "corrosive"
        "abuse" -> "abusive"
        "act" -> "active"
        "adapt" -> "adaptive"
        "add" -> "additive"
        "administer" -> "administrative"
        "affirm" -> "affirmative"
        "alternate" -> "alternative"
        "appreciate" -> "appreciative"
        "assert" -> "assertive"
        "attract" -> "attractive"
        "collect" -> "collective"
        "communicate" -> "communicative"
        "compete" -> "competitive"
        "comprehend" -> "comprehensive"
        "conclude" -> "conclusive"
        "construct" -> "constructive"
        "cooperate" -> "cooperative"
        "create" -> "creative"
        "decide" -> "decisive"
        "decorate" -> "decorative"
        "defend" -> "defensive"
        "deliberate" -> "deliberative"
        "demonstrate" -> "demonstrative"
        "derive" -> "derivative"
        "describe" -> "descriptive"
        "destroy" -> "destructive"
        "diminish" -> "diminutive"
        "direct" -> "directive"
        "dismiss" -> "dismissive"
        "divide" -> "divisive"
        "effect" -> "effective"
        "elect" -> "elective"
        "evoke" -> "evocative"
        "exclude" -> "exclusive"
        "execute" -> "executive"
        "expand" -> "expansive"
        "explode" -> "explosive"
        "express" -> "expressive"
        "extend" -> "extensive"
        "generate" -> "generative"
        "illustrate" -> "illustrative"
        "imagine" -> "imaginative"
        "imitate" -> "imitative"
        "include" -> "inclusive"
        "indicate" -> "indicative"
        "induce" -> "inductive"
        "inform" -> "informative"
        "instruct" -> "instructive"
        "interact" -> "interactive"
        "interpret" -> "interpretive"
        "invade" -> "invasive"
        "invent" -> "inventive"
        "investigate" -> "investigative"
        "manipulate" -> "manipulative"
        "narrate" -> "narrative"
        "offend" -> "offensive"
        "operate" -> "operative"
        "pass" -> "passive"
        "perceive" -> "perceptive"
        "perform" -> "performative"
        "persuade" -> "persuasive"
        "possess" -> "possessive"
        "predict" -> "predictive"
        "prevent" -> "preventive"
        "produce" -> "productive"
        "protect" -> "protective"
        "reflect" -> "reflective"
        "relate" -> "relative"
        "represent" -> "representative"
        "respond" -> "responsive"
        "restrict" -> "restrictive"
        "secret" -> "secretive"
        "select" -> "selective"
        "sense" -> "sensitive"
        "submit" -> "submissive"
        "support" -> "supportive"
        "talk" -> "talkative"
        "transform" -> "transformative"
        "figure" -> "figurative"
        "compare" -> "comparative"
        "impulse" -> "impulsive"
        "repeat" -> "repetitive"
        "addict" -> "addictive"
        "defect" -> "defective"
        "respect" -> "respective"
        "prospect" -> "prospective"
        "legislate" -> "legislative"
        "authority" -> "authoritative"
        else -> (if (base.endsWith("e")) base.dropLast(1) else base) + "ive"
    }

    // ------------------------------------------------------------
    // Function: englishFormsOf — all forms of one word
    // كل صيغ كلمة واحدة بدوالها المناسبة، للفحص والعرض.
    // ------------------------------------------------------------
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
        if (word in tionNounVerbs) {
            forms += "englishTionNounForm" to englishTionNounForm(word)
        }
        if (word in ityNounAdjectives) {
            forms += "englishItyNounForm" to englishItyNounForm(word)
        }
        if (word in alSuffixBases) {
            forms += "englishAlSuffixForm" to englishAlSuffixForm(word)
        }
        if (word in yAdjectiveBases) {
            forms += "englishYAdjectiveForm" to englishYAdjectiveForm(word)
        }
        if (word in izeIfyVerbBases) {
            forms += "englishIzeIfyVerbForm" to englishIzeIfyVerbForm(word)
        }
        if (word in anceEnceNounBases) {
            forms += "englishAnceEnceNounForm" to englishAnceEnceNounForm(word)
        }
        if (word in iveAdjectiveBases) {
            forms += "englishIveAdjectiveForm" to englishIveAdjectiveForm(word)
        }
        return forms.distinctBy { it.second }
    }

    // ------------------------------------------------------------
    // Function: englishFirstClassifiedWords — first classified words
    // أول الكلمات المصنفة بترتيب أقسامها، للعرض.
    // ------------------------------------------------------------
    /** أول الكلمات المصنفة بترتيب أقسامها، للعرض على المستخدم. */
    fun englishFirstClassifiedWords(count: Int): List<String> =
        (plainWords + verbs + countableNouns + plainNouns + gradableAdjectives).distinct().take(count)

    // ------------------------------------------------------------
    // Function: englishClassifiedWordCount — classified word count
    // عدد الكلمات المصنفة المتميزة في كل الأقسام.
    // ------------------------------------------------------------
    fun englishClassifiedWordCount(): Int =
        ((plainWords + verbs + countableNouns + plainNouns + gradableAdjectives + fulNouns +
            lessNouns + nessAdjectives + unAdjectives).distinct() - generatedOnlyForms).size

    // ------------------------------------------------------------
    // All generated forms cache
    // كل الصيغ المولدة من كل الأصول، بلا تكرار، لبحث الاقتراحات.
    // ------------------------------------------------------------
    private val allForms: List<String> by lazy {
        val roots = ((plainWords + verbs + countableNouns + plainNouns + gradableAdjectives +
            fulNouns + lessNouns + nessAdjectives + unAdjectives).distinct() - generatedOnlyForms)
        // كل أصل تليه صيغه مباشرة بترتيب الأصول نفسه، فلا تدفن صيغة أصل
        // مهم مبكر مثل writing من write خلف آلاف الأصول اللاحقة عند حد
        // السبعة. وصيغ من صيغ: nation تولّد national ثم nationality،
        // وeducate تولّد education ثم educational، فلا تضيع المشتقة
        // الثانية. وما كان أصلاً لا يعاد توليده حتى لا تتكرر صيغه.
        val rootSet = roots.toSet()
        roots.flatMap { word ->
            val direct = englishFormsOf(word).map { it.second }
            val chained = direct.filter { it !in rootSet }
                .flatMap { form -> englishFormsOf(form).map { it.second } }
            // مستوى ثالث: confidentially من confidential من confidence،
            // فلا تضيع صيغة مدرجة في دالتها لأن أساسها مشتق ثانٍ.
            val chainedTwice = chained.filter { it !in rootSet }
                .flatMap { form -> englishFormsOf(form).map { it.second } }
            direct + chained + chainedTwice
        }.distinct()
    }

    // ------------------------------------------------------------
    // All suggestion forms and their first-letters index
    // كل كلمات الاقتراحات: الأصول وصيغها المولدة بلا تكرار، مفهرسة
    // بأحرفها الأولى الثلاثة حتى لا يُبحث في الكل عند كل حرف فلا تعليق.
    // ------------------------------------------------------------
    /** كل كلمات الاقتراحات الإنجليزية: الأصول المصنفة وصيغها، بلا تكرار. */
    fun englishAllSuggestionForms(): List<String> = allSuggestionForms

    private val allSuggestionForms: List<String> by lazy {
        val roots = ((plainWords + verbs + countableNouns + plainNouns + gradableAdjectives +
            fulNouns + lessNouns + nessAdjectives + unAdjectives).distinct() - generatedOnlyForms)
        // الأصل وصيغه متجاورة بترتيب الأصول: writing بجانب write وcities
        // بجانب city، فتصل الصيغة المهمة إلى السبعة بدل دفنها بعد الأصول.
        val rootSet = roots.toSet()
        roots.flatMap { word ->
            val direct = englishFormsOf(word).map { it.second }
            val chained = direct.filter { it !in rootSet }
                .flatMap { form -> englishFormsOf(form).map { it.second } }
            val chainedTwice = chained.filter { it !in rootSet }
                .flatMap { form -> englishFormsOf(form).map { it.second } }
            listOf(word) + direct + chained + chainedTwice
        }.distinct()
    }

    // فهرس بالأحرف الأولى حتى ثلاثة، مع الصيغة بحروفها الصغيرة محسوبة
    // مرة واحدة: البحث في مجموعة الأحرف المكتوبة فقط، لا في كل الصيغ
    // ولا في كل القاموس أثناء الكتابة، فالحرف يظهر فوراً ولا تعليق.
    private val formsByFirstLetters: Map<String, List<Pair<String, String>>> by lazy {
        val index = HashMap<String, MutableList<Pair<String, String>>>()
        for (form in allSuggestionForms) {
            val lower = form.lowercase()
            val entry = form to lower
            for (length in 1..minOf(3, lower.length)) {
                index.getOrPut(lower.take(length)) { mutableListOf() }.add(entry)
            }
        }
        index
    }

    // ------------------------------------------------------------
    // SECTION 6: SUGGESTION CANDIDATES — englishMorphologyCandidates
    // قسم مرشحات الاقتراحات: سبع صيغ كحد أقصى يعيّنه المستدعي، وقاعدة 25% مطبقة هنا.
    // ------------------------------------------------------------
    /**
     * مرشحات الدوال لما كتبه المستخدم: صيغ ملتصقة كلمة واحدة تبدأ بالمكتوب،
     * وقاعدة 25% مطبقة هنا فلا تُقترح صيغة كتب أقل من 25% منها (ربع حروفها).
     */
    fun englishMorphologyCandidates(prefix: String, limit: Int, applyCoverageRule: Boolean = true): List<String> {
        val typed = prefix.lowercase()
        if (typed.isEmpty() || limit <= 0) return emptyList()
        val bucket = formsByFirstLetters[typed.take(minOf(3, typed.length))].orEmpty()
        return bucket.asSequence()
            .distinctBy { it.second }
            .filter { it.second.startsWith(typed) && it.second != typed }
            .take(20)
            .filter { !applyCoverageRule || typed.length * 4 >= it.first.length }
            .take(limit.coerceAtMost(7))
            .map { it.first }
            .toList()
    }
}
