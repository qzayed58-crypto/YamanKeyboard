package com.yaman.keyboard.ime

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import java.util.Locale
import kotlin.random.Random

/**
 * أصوات المفاتيح: مؤثرات قصيرة من ملفات assets/sounds، وأصوات منطوقة بصوت
 * الهاتف العربي المحلي إن وُجد وإلا من المقاطع المرفقة. «نطق الحروف» يعمل
 * بأي لغة لها صوت على الهاتف، ولا يعمل في الحقول السرية.
 */
internal object KeySounds {
    const val PREFERENCE_KEY = "key_sound"
    const val SPEAK = "speak"
    private const val CRY = "cry"
    private const val LAUGH = "laugh"

    class Voice(val asset: String, val text: String, val pitch: Float, val rate: Float)

    /** (المعرف، الاسم العربي، الاسم الإنجليزي) */
    val options: List<Triple<String, String, String>> = listOf(
        Triple("", "بلا صوت", "No sound"),
        Triple("click", "تكّة", "Click"),
        Triple("type", "آلة كاتبة", "Typewriter"),
        Triple("wood", "نقر على خشب", "Wood tap"),
        Triple("water", "قطرة ماء", "Water drop"),
        Triple("bubble", "فقاعة", "Bubble"),
        Triple("pop", "فرقعة", "Pop"),
        Triple("clap", "تصفيقة", "Clap"),
        Triple("paper", "خشخشة ورق", "Paper rustle"),
        Triple("step", "خطوة", "Footstep"),
        Triple("spring", "زنبرك «بوينغ»", "Boing spring"),
        Triple("duck", "بطة", "Duck"),
        Triple("cat", "قطة", "Cat"),
        Triple("frog", "ضفدع", "Frog"),
        Triple("laser", "ليزر", "Laser"),
        Triple("glass", "طرق على زجاج", "Glass tap"),
        Triple("squeak", "صرير لعبة", "Toy squeak"),
        Triple("laugh", "ضحكة", "Laugh"),
        Triple("mech", "كيبورد ميكانيكي", "Mechanical keyboard"),
        Triple("switch", "مفتاح كهرباء", "Light switch"),
        Triple("snap", "طقطقة أصابع", "Finger snap"),
        Triple("marble", "كرة زجاجية", "Marble"),
        Triple("rain", "قطرة مطر", "Raindrop"),
        Triple("heart", "نبضة قلب", "Heartbeat"),
        Triple("zip", "سحّاب", "Zipper"),
        Triple("balloon", "بالون", "Balloon"),
        Triple("robot", "روبوت", "Robot"),
        Triple("whoosh", "هبّة هواء", "Whoosh"),
        Triple("knock", "طرق على الباب", "Door knock"),
        Triple("slime", "عجينة لزجة", "Slime"),
        Triple("v0", "عطسة «أتشو»", "Sneeze"),
        Triple("v1", "«واو!»", "Wow!"),
        Triple("v2", "«أوه!»", "Oh!"),
        Triple("v3", "«هوب!»", "Hop!"),
        Triple("v4", "ديك", "Rooster"),
        Triple("v5", "خروف", "Sheep"),
        Triple("v6", "بقرة", "Cow"),
        Triple("v7", "كلب", "Dog"),
        Triple("v8", "طفل «ننن»", "Baby babble"),
        Triple("v9", "«يممم»", "Yum"),
        Triple("speak", "نطق الحروف", "Speak letters"),
        Triple("cry", "صراخ «آي آي!»", "Ouch!"),
    )

    private val ids = options.mapTo(HashSet()) { it.first }

    val phrases: List<Voice> = listOf(
        Voice("vox_0", "أَتْشُووو!", 1.3f, 1.1f),
        Voice("vox_1", "وَاااو!", 1.6f, 1.1f),
        Voice("vox_2", "أُووووه!", 1.2f, 1.0f),
        Voice("vox_3", "هُوب!", 1.5f, 1.4f),
        Voice("vox_4", "كُوكُو كُوووكو!", 1.8f, 1.3f),
        Voice("vox_5", "مَاااء!", 1.4f, 0.9f),
        Voice("vox_6", "مُووووو!", 0.5f, 0.8f),
        Voice("vox_7", "هَوْ هَوْ!", 0.8f, 1.4f),
        Voice("vox_8", "نِنِنِنِ!", 2.0f, 1.5f),
        Voice("vox_9", "يَمممم!", 1.1f, 0.9f),
    )
    val cries: List<Voice> = listOf(
        Voice("cry_0", "آي!", 1.8f, 1.3f),
        Voice("cry_1", "آي آي!", 1.8f, 1.3f),
        Voice("cry_2", "آخ!", 1.8f, 1.3f),
        Voice("cry_3", "أوه!", 1.8f, 1.3f),
        Voice("cry_4", "يا ويلي!", 1.8f, 1.3f),
    )
    val laughs: List<Voice> = listOf(
        Voice("laugh_0", "هاها!", 1.7f, 1.4f),
        Voice("laugh_1", "هيهي!", 1.7f, 1.4f),
        Voice("laugh_2", "هوهو!", 1.7f, 1.4f),
    )
    val letterNames: Map<Char, String> = mapOf(
        'ض' to "ضاد",
        'ص' to "صاد",
        'ث' to "ثاء",
        'ق' to "قاف",
        'ف' to "فاء",
        'غ' to "غين",
        'ع' to "عين",
        'ه' to "هاء",
        'خ' to "خاء",
        'ح' to "حاء",
        'ج' to "جيم",
        'ش' to "شين",
        'س' to "سين",
        'ي' to "ياء",
        'ب' to "باء",
        'ل' to "لام",
        'ا' to "ألف",
        'ت' to "تاء",
        'ن' to "نون",
        'م' to "ميم",
        'ك' to "كاف",
        'ط' to "طاء",
        'ز' to "زاي",
        'ر' to "راء",
        'ذ' to "ذال",
        'د' to "دال",
        'أ' to "همزة",
        'ى' to "ألف مقصورة",
        'ء' to "همزة",
        'ة' to "تاء مربوطة",
        'و' to "واو",
        'ظ' to "ظاء",
    )

    fun normalize(value: String?): String = value?.takeIf { it in ids }.orEmpty()

    fun letterAsset(letter: Char): String = "letter_%04x".format(Locale.ROOT, letter.code)

    private fun voices(sound: String): List<Voice>? = when {
        sound == CRY -> cries
        sound == LAUGH -> laughs
        sound.length == 2 && sound[0] == 'v' -> listOfNotNull(phrases.getOrNull(sound[1] - '0'))
        else -> null
    }

    /** رقم آخر تشغيل ناجح (صفر إن لم يبدأ صوت)؛ للاختبار على الجهاز. */
    @Volatile var lastStreamId = 0
        internal set

    private var pool: SoundPool? = null
    private val samples = HashMap<String, Int>()
    private val ready = HashSet<Int>()
    private var waiting = 0
    private var waitingSince = 0L
    private var speech: TextToSpeech? = null
    private var speechReady = false

    private val attributes: AudioAttributes
        get() = AudioAttributes.Builder()
            // صوت الوسائط: صوت النظام صامت في هواتف كثيرة (الصامت والاهتزاز).
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

    /** تحميل مسبق حتى لا تضيع أول نقرة. */
    fun prepare(context: Context, sound: String) {
        if (sound.isEmpty()) return
        val voices = voices(sound)
        when {
            sound == SPEAK -> {
                engine(context)
                letterNames.keys.forEach { sample(context, letterAsset(it)) }
            }
            voices != null -> {
                engine(context)
                voices.forEach { sample(context, it.asset) }
            }
            else -> sample(context, sound)
        }
    }

    fun preview(context: Context, sound: String) {
        prepare(context, sound)
        play(context, sound, "ب", "ar", private = false)
    }

    fun play(context: Context, sound: String, text: String?, layoutId: String, private: Boolean) {
        if (sound.isEmpty()) return
        val voices = voices(sound)
        when {
            sound == SPEAK -> if (!private) speakKey(context, text, layoutId)
            voices != null -> {
                if (voices.isEmpty()) return
                val voice = voices[Random.nextInt(voices.size)]
                if (!speak(context, voice.text, Locale("ar"), voice.pitch, voice.rate)) start(context, voice.asset, 1f)
            }
            else -> start(context, sound, 1f + Random.nextFloat() * 0.1f)
        }
    }

    private fun speakKey(context: Context, text: String?, layoutId: String) {
        val letter = text?.singleOrNull()?.takeIf { it.isLetterOrDigit() } ?: return
        val layoutLanguage = layoutId.substringBefore('-')
        val language = when (Character.UnicodeScript.of(letter.code)) {
            Character.UnicodeScript.ARABIC -> "ar"
            Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> "ja"
            Character.UnicodeScript.HANGUL -> "ko"
            Character.UnicodeScript.HAN -> "zh"
            Character.UnicodeScript.LATIN -> layoutLanguage.takeIf { it == "tr" || it == "id" } ?: "en"
            else -> layoutLanguage
        }
        val words = if (language == "ar") letterNames[letter] ?: letter.toString() else letter.toString()
        if (!speak(context, words, Locale(language), 1f, 1.1f) && letter in letterNames) {
            start(context, letterAsset(letter), 1f)
        }
    }

    private fun engine(context: Context): TextToSpeech? {
        speech?.let { return it }
        return runCatching {
            TextToSpeech(context.applicationContext) { status -> speechReady = status == TextToSpeech.SUCCESS }
        }.getOrNull()?.also { speech = it }
    }

    /** صوت محلي فقط: لا يُرسل ما يُكتب إلى خدمة نطق على الإنترنت. */
    private fun speak(context: Context, words: String, locale: Locale, pitch: Float, rate: Float): Boolean {
        val tts = engine(context) ?: return false
        if (!speechReady) return false
        return runCatching {
            val voice = tts.voices.orEmpty().firstOrNull {
                it.locale.language == locale.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            } ?: return false
            tts.voice = voice
            tts.setAudioAttributes(attributes)
            tts.setPitch(pitch)
            tts.setSpeechRate(rate)
            tts.speak(words, TextToSpeech.QUEUE_FLUSH, null, "key") == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }

    private fun sample(context: Context, asset: String): Int {
        samples[asset]?.let { return it }
        val current = pool ?: SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build().also { created ->
            created.setOnLoadCompleteListener { loaded, id, status ->
                if (status != 0) return@setOnLoadCompleteListener
                ready.add(id)
                if (id == waiting && SystemClock.uptimeMillis() - waitingSince < 600) lastStreamId = loaded.play(id, 1f, 1f, 1, 0, 1f)
                if (id == waiting) waiting = 0
            }
            pool = created
        }
        val id = runCatching {
            context.applicationContext.assets.openFd("sounds/$asset.ogg").use { current.load(it, 1) }
        }.getOrDefault(0)
        if (id != 0) samples[asset] = id
        return id
    }

    private fun start(context: Context, asset: String, rate: Float) {
        val id = sample(context, asset)
        if (id == 0) return
        if (id in ready) {
            lastStreamId = pool?.play(id, 1f, 1f, 1, 0, rate) ?: 0
        } else {
            waiting = id
            waitingSince = SystemClock.uptimeMillis()
        }
    }

    fun release() {
        pool?.release()
        pool = null
        samples.clear()
        ready.clear()
        waiting = 0
        speech?.shutdown()
        speech = null
        speechReady = false
    }
}
