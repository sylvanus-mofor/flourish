package app.flourish.prayer.domain

import app.flourish.prayer.data.Journal
import app.flourish.prayer.data.WallPost
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/** [days] counts practiced days only. [restDay] is true while a missed yesterday is covered by that week's grace day. */
data class Streak(val days: Int, val restDay: Boolean = false)

data class Passage(val book: String, val chapter: Int, val first: Int, val last: Int = first)
data class Reflection(val title: String, val scripture: Passage, val thought: String, val prayer: String)
enum class Tradition(val title: String) {
    Shared("Shared Christian"), Catholic("Catholic"), Protestant("Protestant"), Charismatic("Charismatic")
}
data class Prayer(val title: String, val text: String)
data class GuidedJourney(
    val title: String,
    val subtitle: String,
    val tradition: Tradition = Tradition.Shared,
    val steps: List<Reflection>
)
data class FaithfulnessReview(
    val year: Int,
    val totalEntries: Int,
    val answeredCount: Int,
    val activeCount: Int,
    val topThemes: List<Pair<String, Int>>,
    val busiestMonth: String?,
    val answeredHighlights: List<Journal>,
    val reflectionPrompt: String,
    val monthlyCounts: List<Int> = List(12) { 0 },
    val daysPracticed: Int = 0,
    val longestStreak: Int = 0,
    /** Null for past years, where a running streak has no meaning. */
    val currentStreak: Int? = null,
    val journeysFinished: Int = 0,
    val journeyDaysDone: Int = 0,
    val requestsShared: Int = 0,
    val prayersReceived: Int = 0,
    val testimoniesShared: Int = 0
)

object ThanksgivingPolicy {
    const val COOLDOWN_MS = 90L * 24 * 60 * 60 * 1000

    fun shouldShow(answeredCount: Int, lastPromptAt: Long, dismissedForever: Boolean, now: Long): Boolean {
        if (dismissedForever || answeredCount < 2) return false
        return lastPromptAt == 0L || now - lastPromptAt >= COOLDOWN_MS
    }
}

object Content {
    val devotionals = listOf(
        Reflection("Grace for today", Passage("MAT", 6, 34), "You do not have to carry the whole week at once. Ask God for grace for the next thing in front of you.", "Jesus, keep me present to you today. Amen."),
        Reflection("Room to rest", Passage("MAT", 11, 28, 30), "Rest is not a reward for finishing everything. Jesus invites the tired to come as they are.", "Christ, help me receive your rest without guilt. Amen."),
        Reflection("A quiet heart", Passage("PSA", 46, 10), "Take a breath before you reach for an answer. Silence can make room to remember who holds you.", "God, quiet my heart and renew my trust. Amen."),
        Reflection("A small light", Passage("MAT", 5, 14, 16), "Faithfulness can look like one kind word or one honest apology. Let a small act of love point toward God today.", "Lord, make my life a light for someone today. Amen."),
        Reflection("Mercies renewed", Passage("LAM", 3, 22, 24), "Yesterday's failures are not the whole story. God's mercy makes room for a fresh beginning.", "Father, thank you for mercy that meets me this morning. Amen."),
        Reflection("Love in practice", Passage("1JN", 3, 18), "Think of someone you can serve in a way they will actually find helpful.", "Jesus, teach me to love with my actions as well as my words. Amen."),
        Reflection("Peace that stays", Passage("JHN", 14, 27), "Peace can be present even when nothing has been resolved. Bringing your worry to Jesus is not denying it.", "Jesus, let your peace make me steady and gentle. Amen."),
        Reflection("Ask for wisdom", Passage("JAS", 1, 5), "Before a hard decision, ask for wisdom and listen to someone trustworthy.", "God, give me wisdom and humility to receive it. Amen."),
        Reflection("Known by God", Passage("PSA", 139, 1, 6), "You do not need to find polished words before you pray. God knows what you are struggling to say.", "Lord, help me pray honestly and receive your love. Amen."),
        Reflection("Carry one another", Passage("GAL", 6, 2), "You can receive help and still be faithful. Consider whose burden you can share and who could share yours.", "Christ, help me give and receive care gladly. Amen."),
        Reflection("Fruit takes time", Passage("GAL", 5, 22, 23), "Choose one fruit of the Spirit to practice today. Growth is often quieter than we expect.", "Holy Spirit, grow what is good in me at your pace. Amen."),
        Reflection("When words fail", Passage("ROM", 8, 26), "If you cannot find the words, sit with God for a moment. Your silence is not a failure.", "Holy Spirit, help me in my weakness. Amen."),
        Reflection("Make room for thanks", Passage("PSA", 103, 1, 5), "Name one gift you usually overlook. Give thanks without pretending the hard things are easy.", "Father, open my eyes to the gifts I have received. Amen."),
        Reflection("Hope for the road", Passage("ROM", 15, 13), "Hope is not a demand to feel cheerful. It is permission to trust that God has not finished the story.", "God of hope, guide me through the next step. Amen.")
    )

    fun defaultMoment(time: LocalTime) = when (time.hour) {
        in 5..11 -> "Morning"
        in 12..19 -> "Afternoon"
        else -> "Bedtime"
    }

    /** Each moment has a pool of prayers per tradition. */
    val moments: Map<String, Map<Tradition, List<Prayer>>> = sharedMoments.keys.associateWith { moment ->
        mapOf(
            Tradition.Shared to sharedMoments.getValue(moment),
            Tradition.Catholic to catholicMoments.getValue(moment),
            Tradition.Protestant to protestantMoments.getValue(moment),
            Tradition.Charismatic to charismaticMoments.getValue(moment)
        )
    }

    /** One prayer per day, rotating through the pool for the moment and tradition. */
    fun prayer(moment: String, tradition: Tradition, day: LocalDate): Prayer {
        val pool = moments.getValue(moment).getValue(tradition)
        return pool[Math.floorMod(day.toEpochDay(), pool.size.toLong()).toInt()]
    }

    private data class Topic(
        val title: String,
        val readings: List<Reflection>,
        val extraPassages: List<Passage>,
        val keywords: Set<String>
    ) {
        // Keywords may be single words or short phrases; both are compared as stemmed word sequences
        val stemmedKeywords: Map<String, Int> = keywords.map(::stemPhrase).filter(String::isNotEmpty)
            .associateWith { it.count { c -> c == ' ' } + 1 }
    }

    private fun stem(word: String): String {
        var s = word
        fun strip(suffix: String, replacement: String = ""): Boolean {
            if (!s.endsWith(suffix) || s.length - suffix.length < 3) return false
            s = s.dropLast(suffix.length) + replacement
            return true
        }
        if (!strip("ies", "y") && !strip("es") && !s.endsWith("ss")) strip("s")
        val inflected = strip("ing") || strip("ed")
        if (inflected && s.length > 3 && s.last() == s[s.length - 2] && s.last() !in "lsz") s = s.dropLast(1)
        strip("e")
        if (s.length >= 3 && s.endsWith("y")) s = s.dropLast(1) + "i"
        return s
    }

    private fun stemPhrase(text: String): String {
        val plain = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return Regex("[\\p{L}]+").findAll(plain).joinToString(" ") { stem(it.value) }
    }

    private val topics = listOf(
        Topic(
            title = "Anxiety",
            readings = listOf(
                Reflection("Anxiety", Passage("PHP", 4, 6, 7), "Bring one specific worry to God. If it is overwhelming, consider asking a trusted person or professional for support.", "God, hold what I cannot carry by myself. Amen."),
                Reflection("Anxiety", Passage("1PE", 5, 7), "Name the exact burden weighing on your chest and hand it over in plain words. You are cared for even while answers wait.", "Lord, I place this worry in your hands because you care for me. Amen."),
                Reflection("Anxiety", Passage("ISA", 41, 10), "Fear often shrinks when you remember you are not facing the day alone. Take one slow breath and take only the next faithful step.", "God, steady my mind and remind me that you are with me. Amen."),
                Reflection("Anxiety", Passage("PSA", 94, 19), "When thoughts race and multiply, you do not have to untangle every one tonight. Let God's comfort meet you right in the middle of the noise.", "Father, quiet my racing thoughts and give me steadiness. Amen.")
            ),
            extraPassages = listOf(Passage("MAT", 6, 25, 27), Passage("PSA", 55, 22), Passage("JHN", 14, 27)),
            keywords = setOf(
                "anxious", "anxiety", "worry", "panic", "panicking", "fear", "nervous", "overwhelmed", "afraid", "scared",
                "terrified", "dread", "uneasy", "restless", "insomnia", "sleepless", "uncertain", "uncertainty",
                "unsettled", "troubled", "can't sleep", "cannot sleep", "racing thoughts", "on edge", "what if", "frightened", "tension", "tense", "nerves", "apprehensive",
                "overthinking", "paranoid", "freaking out", "mind racing", "worst case", "sleepless nights"
            )
        ),
        Topic(
            title = "Grief",
            readings = listOf(
                Reflection("Grief", Passage("PSA", 34, 18), "Give sorrow room. You do not have to explain it away or grieve alone.", "Lord, stay near to me and to those who mourn. Amen."),
                Reflection("Grief", Passage("MAT", 5, 4), "Tears are not a lack of faith. Jesus meets mourners with tenderness rather than haste.", "Jesus, sit with me in my sorrow and bring your comfort. Amen."),
                Reflection("Grief", Passage("2CO", 1, 3, 4), "Let someone safe check in on you today. God's comfort often arrives through quiet presence and honest community.", "God of all comfort, hold my heart and surround me with care. Amen."),
                Reflection("Grief", Passage("REV", 21, 4), "Loss feels heavy because love is real. Hold both your grief today and the promise that sorrow will not have the final word.", "Lord, carry my grief today and keep my hope alive. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 147, 3), Passage("JHN", 11, 33, 35), Passage("ISA", 53, 3, 4)),
            keywords = setOf(
                "grief", "grieve", "loss", "mourning", "mourn", "bereaved", "bereavement", "death", "sorrow", "died", "dies",
                "dying", "funeral", "widow", "widowed", "deceased", "miscarriage", "heartbroken", "heartbreak", "sad",
                "sadness", "tears", "crying", "passed away", "lost my mom", "lost my dad", "lost my mother",
                "lost my father", "lost my husband", "lost my wife", "lost my son", "lost my daughter",
                "lost my friend", "lost a loved one", "loved one", "depressed", "depression", "hopeless", "despair",
                "brokenhearted", "heartache", "devastated", "bereft", "burial", "cemetery", "memorial", "condolences",
                "breakup", "break up", "broke up", "my ex", "missing him", "missing her", "missing them", "passed on"
            )
        ),
        Topic(
            title = "Marriage",
            readings = listOf(
                Reflection("Marriage", Passage("COL", 3, 12, 15), "Let patience shape one conversation. If you are unsafe, seek help rather than trying to carry it alone.", "Jesus, guide us toward honesty, kindness and safety. Amen."),
                Reflection("Marriage", Passage("1CO", 13, 4, 7), "Choose one concrete act of patience or listening today instead of keeping score.", "Lord, teach us to love each other with humility and grace. Amen."),
                Reflection("Marriage", Passage("EPH", 4, 2, 3), "Protecting peace does not mean hiding the truth. Speak gently and listen to understand before replying.", "Father, give us gentle words and a willing spirit to repair. Amen."),
                Reflection("Marriage", Passage("ECC", 4, 9, 10), "Remember that you are on the same side. Ask what burden your spouse is carrying right now and how you can help.", "God, strengthen our bond and help us lift each other up. Amen.")
            ),
            extraPassages = listOf(Passage("PRO", 15, 1), Passage("EPH", 4, 32), Passage("1PE", 4, 8)),
            keywords = setOf(
                "marriage", "marry", "spouse", "husband", "wife", "wives", "partner", "divorce", "separation", "separated",
                "relationship", "couple", "argument", "arguing", "marital", "infidelity", "unfaithful", "reconcile",
                "reconciliation", "anniversary", "boyfriend", "girlfriend", "dating", "cheating", "affair", "in laws",
                "newly married"
            )
        ),
        Topic(
            title = "Work stress",
            readings = listOf(
                Reflection("Work stress", Passage("PSA", 90, 17), "Identify one task you can finish or one boundary you can set today.", "God, guide the work of my hands and teach me to rest. Amen."),
                Reflection("Work stress", Passage("MAT", 11, 28, 30), "Your worth is not measured by your output. Step away for a few quiet minutes and let your shoulders drop.", "Jesus, take the heaviness of my workload and renew my strength. Amen."),
                Reflection("Work stress", Passage("COL", 3, 23, 24), "Focus on doing one honest piece of work well, and release the pressure to impress everyone.", "Lord, help me work with integrity and leave the results to you. Amen."),
                Reflection("Work stress", Passage("PSA", 127, 2), "Overworking cannot secure what only God can provide. Give yourself permission to stop when the day's work is done.", "Father, help me trust you enough to rest when I need to. Amen.")
            ),
            extraPassages = listOf(Passage("EXO", 33, 14), Passage("PRO", 16, 3), Passage("ISA", 40, 31)),
            keywords = setOf(
                "work", "job", "burnout", "burnt out", "overworked", "overwork", "stress", "career", "deadline", "boss",
                "coworker", "colleague", "workload", "overtime", "office", "manager", "exhausted",
                "exhaustion", "pressure", "busy", "employer", "workplace", "shift", "burned out", "burn out", "workaholic", "long hours", "supervisor", "client", "customer",
                "business", "startup", "entrepreneur", "micromanaging", "toxic workplace", "unappreciated"
            )
        ),
        Topic(
            title = "Spiritual dryness",
            readings = listOf(
                Reflection("Spiritual dryness", Passage("PSA", 42, 1, 5), "Pray honestly about what feels distant. A short prayer still counts.", "Lord, meet me where my faith feels tired. Amen."),
                Reflection("Spiritual dryness", Passage("PSA", 63, 1, 3), "Longing for God in a dry season is itself a form of prayer. Stay present even when feelings are quiet.", "God, you know my thirst for you; meet me in this dry place. Amen."),
                Reflection("Spiritual dryness", Passage("ISA", 43, 19), "Quiet seasons are not wasted seasons. Trust that God can bring fresh life where things feel worn out.", "Lord, open my eyes to the quiet work you are doing in me. Amen."),
                Reflection("Spiritual dryness", Passage("HEB", 13, 5), "God's nearness does not depend on how emotional your prayer feels. Rest in the promise that you are not abandoned.", "Christ, anchor me in your faithfulness when my feelings fade. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 143, 6, 8), Passage("JAS", 4, 8), Passage("LAM", 3, 25, 26)),
            keywords = setOf(
                "dryness", "dry", "doubt", "distant", "distance", "faith", "numb", "empty", "lukewarm", "wilderness",
                "disconnected", "stagnant", "apathy", "apathetic", "unmotivated", "discouraged", "discouragement",
                "silence", "silent", "far from god", "can't pray", "cannot pray", "can't feel god", "lost faith", "losing faith", "faith crisis", "backslide",
                "backsliding", "prayer life", "unanswered", "feel nothing", "feeling nothing", "dry season", "hardened",
                "where is god", "god is silent", "bored", "going through the motions", "no motivation", "struggling to pray"
            )
        ),
        Topic(
            title = "Temptation",
            readings = listOf(
                Reflection("Temptation", Passage("1CO", 10, 13), "Temptation is common and God stays faithful in the middle of it. Look for the way out he provides, such as leaving the room, putting the device down or calling someone you trust.", "Lord, show me the way out and give me the strength to take it. Amen."),
                Reflection("Temptation", Passage("HEB", 4, 15, 16), "Jesus understands being tempted and does not meet you with disgust. Come to him now, before or after a struggle, and ask for mercy and help.", "Jesus, you know how hard this is. Give me mercy and grace in this moment. Amen."),
                Reflection("Temptation", Passage("MAT", 26, 41), "Willpower alone wears thin. Pray early, stay honest about your weak points and put a simple safeguard in place today.", "Lord, my spirit is willing and my body is weak. Keep me alert and steady. Amen."),
                Reflection("Temptation", Passage("1JN", 1, 9), "Falling does not end your story. Confess plainly, receive forgiveness and tell one trusted person so you do not carry it in secret.", "Father, I bring this to you without hiding. Forgive me, cleanse me and help me begin again. Amen.")
            ),
            extraPassages = listOf(Passage("2TI", 2, 22), Passage("PSA", 119, 9, 11), Passage("ROM", 6, 12, 14)),
            keywords = setOf(
                "temptation", "tempted", "lust", "lustful", "porn", "pornography", "fornication", "masturbation",
                "masturbate", "sexual sin", "sexual immorality", "sexual temptation", "impure", "impurity", "purity",
                "adultery", "premarital sex", "sex outside marriage", "sex addiction", "sexual addiction", "hookup",
                "sleeping around", "sin", "sinful", "sinning", "stronghold", "bondage", "accountability", "urge", "craving",
                "relapse", "gambling", "keep falling", "fell again", "gave in", "give in"
            )
        ),
        Topic(
            title = "Gratitude",
            readings = listOf(
                Reflection("Gratitude", Passage("1TH", 5, 16, 18), "Name one person or ordinary gift you are thankful for today.", "Father, turn my gratitude into generosity. Amen."),
                Reflection("Gratitude", Passage("PSA", 107, 1), "Pause to recall one moment this week where you were helped or sustained, and thank God for it specifically.", "Lord, thank you for your steady goodness in my life. Amen."),
                Reflection("Gratitude", Passage("COL", 3, 15, 17), "Let thankfulness spill into action today by sending a brief note of appreciation to someone who has encouraged you.", "Jesus, fill my heart with peace and thankful words today. Amen."),
                Reflection("Gratitude", Passage("JAS", 1, 17), "Notice three small mercies around you right now: light, breath, shelter or friendship.", "Father, thank you for every good gift you have placed in my day. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 100, 4, 5), Passage("PSA", 118, 24), Passage("1CH", 16, 34)),
            keywords = setOf(
                "grateful", "gratitude", "thankful", "thank", "thanks", "thanksgiving", "joy", "joyful", "blessed", "blessing",
                "appreciate", "appreciation", "praise", "celebrate", "celebration", "happy", "glad", "answered prayer", "rejoice", "delighted", "thrilled",
                "miracle", "good news", "breakthrough", "testimony", "victory", "contentment", "worship", "promotion",
                "god is good"
            )
        ),
        Topic(
            title = "Healing",
            readings = listOf(
                Reflection("Healing", Passage("PSA", 147, 3), "Prayer can accompany medical care and support. Consider one practical step toward care today.", "God, bring comfort, wisdom and healing. Amen."),
                Reflection("Healing", Passage("JER", 17, 14), "Bring both your body and your weariness to God. Recovery often unfolds one patient step at a time.", "Lord, strengthen my body and give wisdom to those caring for me. Amen."),
                Reflection("Healing", Passage("PSA", 41, 3), "Rest is part of healing, not a delay to it. Let yourself receive help without apologizing.", "God, sustain me in weakness and surround me with steady care. Amen."),
                Reflection("Healing", Passage("ISA", 40, 29), "When your energy runs low, ask for just enough strength for this hour rather than the whole month.", "Father, renew my strength and grant me peace as I recover. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 30, 2), Passage("JAS", 5, 14, 15), Passage("2CO", 12, 9)),
            keywords = setOf(
                "healing", "illness", "sick", "sickness", "pain", "painful", "recovery", "recover", "health", "disease",
                "cancer", "surgery", "hospital", "injury", "injured", "chronic", "diagnosis", "treatment", "medical",
                "medication", "unwell", "chemo", "chemotherapy", "ill", "fever", "infection", "ache", "diagnosed", "tumor", "tumour", "dialysis", "stroke", "heart attack", "covid",
                "flu", "virus", "migraine", "arthritis", "diabetes", "operation", "accident", "disability", "get well",
                "feel better", "rehab", "addiction", "addicted", "sober", "sobriety", "mental health", "counseling",
                "counselling", "fatigue", "transplant"
            )
        ),
        Topic(
            title = "Wedding",
            readings = listOf(
                Reflection("Wedding", Passage("RUT", 1, 16), "Vows are promises made before God and the people who love you. Ask for the grace to keep them on ordinary days as well as joyful ones.", "Lord, bless this couple and make their promises strong and sincere. Amen."),
                Reflection("Wedding", Passage("JHN", 2, 1, 11), "Jesus was present at a wedding and cared that the celebration did not run dry. Invite him into the planning, the nerves and the day itself.", "Jesus, be the honored guest at this wedding and fill it with joy. Amen."),
                Reflection("Wedding", Passage("SNG", 8, 6, 7), "Love that lasts is guarded and tended. Take a quiet moment to thank God for the person you are marrying or celebrating with.", "God of love, seal this union with your faithfulness. Amen."),
                Reflection("Wedding", Passage("ROM", 12, 9, 10), "A good marriage begins with honor, sincerity and small kindnesses repeated over time. Choose one way to put the other first today.", "Father, teach us to love without pretending and to honor each other. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 127, 1), Passage("PRO", 18, 22), Passage("1JN", 4, 12)),
            keywords = setOf(
                "wedding", "wed", "engaged", "engagement", "fiance", "fiancee", "bride", "groom", "newlywed", "bridal",
                "bridesmaid", "groomsman", "reception", "honeymoon", "vows", "ceremony", "nuptials", "getting married",
                "get married", "getting engaged", "propose", "proposal", "bachelorette", "bachelor party", "best man",
                "maid of honor", "officiant", "wedding planning", "save the date", "marrying", "will marry"
            )
        ),
        Topic(
            title = "Childbirth",
            readings = listOf(
                Reflection("Childbirth", Passage("PSA", 139, 13, 14), "This child is known and loved by God before taking a first breath. Give thanks for the life being knit together.", "Creator God, thank you for this new life. Keep mother and baby safe. Amen."),
                Reflection("Childbirth", Passage("ISA", 41, 13), "Fear and pain are real in labor, and so is God's steady hand. Pray alongside your medical team and lean on those who are with you.", "Lord, hold my hand through every moment and give strength and calm. Amen."),
                Reflection("Childbirth", Passage("JHN", 16, 21), "Joy often follows the hardest hours. Hold on to the hope of meeting your child.", "Jesus, carry us through the pain and turn it into gladness. Amen."),
                Reflection("Childbirth", Passage("1SA", 1, 27), "Whether the child came easily or after long waiting, this is a gift to receive with thanks. Dedicate the days ahead to God.", "Father, thank you for this child. Help us raise them in your love. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 22, 9, 10), Passage("ISA", 40, 11), Passage("PSA", 121, 7, 8)),
            keywords = setOf(
                "childbirth", "pregnant", "pregnancy", "labor", "delivery", "baby", "newborn", "birth", "expecting",
                "maternity", "midwife", "contractions", "c-section", "cesarean", "due date", "giving birth", "new baby",
                "ultrasound", "prenatal", "postpartum", "expectant", "mom to be", "baby shower", "nursery", "epidural", "doula",
                "breastfeeding", "going into labor", "c section", "conceive", "conception", "fertility", "infertility", "ivf",
                "trying for a baby", "birthing", "infant"
            )
        ),
        Topic(
            title = "Homecoming",
            readings = listOf(
                Reflection("Homecoming", Passage("LUK", 15, 20), "A welcome home can be full of joy and a little awkward. Let love lead and let the past rest, as the father in Jesus' story did.", "Father, help us welcome one another home with open arms. Amen."),
                Reflection("Homecoming", Passage("PSA", 121, 7, 8), "God keeps watch over every going out and coming in. Give thanks for a safe return.", "Lord, thank you for bringing us home safely. Keep watch over us now. Amen."),
                Reflection("Homecoming", Passage("PSA", 126, 1, 3), "Some returns feel like a dream after a long absence. Let gladness and gratitude have room to speak.", "God, you have done great things for us and we are glad. Amen."),
                Reflection("Homecoming", Passage("NUM", 6, 24, 26), "Coming home can bring change, tiredness and adjustment. Speak a blessing over the people and places you return to.", "Lord, bless us and keep us and give us peace as we settle together. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 122, 1), Passage("LUK", 15, 24), Passage("PSA", 107, 30)),
            keywords = setOf(
                "homecoming", "reunion", "returning", "deployment", "deploy", "welcome home", "coming home",
                "come home", "back home", "home from", "reunite", "reunited", "military", "soldier", "homesick", "safe return", "safely home", "home safely", "coming back", "come back",
                "back from", "veteran", "visit home", "visiting family", "welcome back", "missed you"
            )
        ),
        Topic(
            title = "New home",
            readings = listOf(
                Reflection("New home", Passage("JOS", 24, 15), "A new place is a chance to decide what kind of home you want to build. Choose one habit that will keep God at the center.", "Lord, may this home be a place that serves you. Amen."),
                Reflection("New home", Passage("PSA", 127, 1), "Boxes and paperwork are not the foundation of a home. Ask God to build what only he can build here.", "God, build this house with your peace and protect all who live in it. Amen."),
                Reflection("New home", Passage("PSA", 84, 3), "Even the sparrow finds a place to rest near God. Trust that you will find yours in this new setting.", "Father, help us feel at home and find belonging here. Amen."),
                Reflection("New home", Passage("DEU", 31, 8), "Leaving the familiar can be unsettling. God goes ahead of you into every room and every new street.", "Lord, go before us and help us not to be afraid. Amen.")
            ),
            extraPassages = listOf(Passage("PRO", 24, 3, 4), Passage("PSA", 16, 5, 6), Passage("JOS", 1, 9)),
            keywords = setOf(
                "moving", "move", "relocating", "relocation", "relocate", "apartment", "house", "housewarming", "mortgage",
                "new home", "new house", "new city", "new town", "landlord", "lease", "buying a home", "buying a house",
                "homeowner", "packing", "movers", "housing", "homeless", "neighbor", "neighbour", "neighborhood", "condo",
                "settle in", "unpacking", "renovation", "remodel", "house hunting", "new place", "new apartment",
                "new neighborhood", "new area", "move in", "rental", "renting"
            )
        ),
        Topic(
            title = "Travel",
            readings = listOf(
                Reflection("Travel", Passage("PSA", 91, 11, 12), "Before you set out, name the people and plans you are leaving in God's care. Then travel with a lighter heart.", "Lord, guard me on the road and bring me safely to my destination. Amen."),
                Reflection("Travel", Passage("ISA", 43, 2), "Delays and unfamiliar places can be stressful. You do not cross them alone.", "God, be with me through every wait and every crossing. Amen."),
                Reflection("Travel", Passage("PSA", 139, 9, 10), "No distance takes you out of God's reach. Wherever you land, his hand is there to guide you.", "Father, hold me close wherever I am. Amen."),
                Reflection("Travel", Passage("PRO", 3, 5, 6), "A journey rarely goes exactly to plan. Ask for wisdom and flexibility along the way.", "Lord, direct my steps and help me trust you when plans change. Amen.")
            ),
            extraPassages = listOf(Passage("GEN", 28, 15), Passage("PSA", 32, 8), Passage("JOS", 1, 9)),
            keywords = setOf(
                "travel", "trip", "journey", "flight", "voyage", "pilgrimage", "vacation", "holiday", "airport", "abroad",
                "road trip", "mission trip", "overseas", "passport", "luggage", "cruise", "hiking", "camping", "visa", "immigration", "immigrate", "migrate", "fly",
                "plane", "airline", "layover", "safe travels", "going away", "away from home", "getaway"
            )
        ),
        Topic(
            title = "Job search",
            readings = listOf(
                Reflection("Job search", Passage("JER", 29, 11), "Waiting for the right opening is hard. Hold on to the truth that God has not forgotten you and still has plans for your future.", "Lord, you know my future. Open the right door at the right time. Amen."),
                Reflection("Job search", Passage("PSA", 25, 4, 5), "Ask for guidance before you send the next application or attend the next interview. Do the next faithful thing.", "God, show me your ways and teach me your paths. Amen."),
                Reflection("Job search", Passage("PSA", 37, 5), "Rejection can sting. Commit this season to God and let him carry what you cannot control.", "Father, I commit my search to you. Help me trust you with the outcome. Amen."),
                Reflection("Job search", Passage("MAT", 6, 31, 33), "Worry about provision is natural. Take one practical step today and trust that God knows what you need.", "Jesus, help me seek you first and trust you for what I need. Amen.")
            ),
            extraPassages = listOf(Passage("PRO", 16, 9), Passage("PSA", 32, 8), Passage("ISA", 40, 31)),
            keywords = setOf(
                "unemployed", "unemployment", "interview", "jobless", "layoff", "laid off", "hiring", "hire", "redundant",
                "redundancy", "resume", "cv", "job search", "job hunt", "job hunting", "looking for work", "looking for a job",
                "lost my job", "need a job", "applying for jobs", "job application", "recruiter", "terminated", "got fired", "was fired", "been fired", "let go", "out of work", "between jobs",
                "employment", "job loss", "made redundant", "job opening", "cover letter", "networking", "career change",
                "change careers", "no job", "need work", "need employment"
            )
        ),
        Topic(
            title = "Exams",
            readings = listOf(
                Reflection("Exams", Passage("PRO", 2, 6), "Wisdom is a gift as well as an effort. Study with focus, then ask God to help you recall and understand.", "Lord, give me a clear mind and wisdom for this exam. Amen."),
                Reflection("Exams", Passage("2TI", 1, 7), "Nerves are normal. Ask for a spirit of power and a sound mind rather than fear.", "God, replace my fear with calm and steady confidence. Amen."),
                Reflection("Exams", Passage("PHP", 4, 13), "Your worth is not defined by a grade. Do your best and rest in the strength God provides.", "Christ, give me the strength I need and peace about the result. Amen."),
                Reflection("Exams", Passage("JHN", 14, 26), "Prepare well, then trust the Spirit to bring what you have learned back to mind.", "Holy Spirit, help me remember what I have studied. Amen.")
            ),
            extraPassages = listOf(Passage("PRO", 1, 7), Passage("PSA", 119, 105), Passage("ISA", 26, 3)),
            keywords = setOf(
                "exam", "finals", "study", "school", "graduation", "semester", "midterm", "quiz", "homework",
                "college", "university", "student", "grades", "thesis", "assignment", "tuition", "classes", "gpa", "examination", "my test", "big test", "driving test", "entrance test", "essay",
                "dissertation", "retake", "scholarship", "admission", "teacher", "professor", "lecture", "degree", "diploma",
                "certification", "board exam", "failing class", "failed my", "pass my", "cramming", "revision", "grad school"
            )
        ),
        Topic(
            title = "Finances",
            readings = listOf(
                Reflection("Finances", Passage("MAT", 6, 26), "Money worries can crowd out everything else. Write down what you truly need this week and bring it to God plainly.", "Father, you care for me. Help me trust you with my needs. Amen."),
                Reflection("Finances", Passage("PRO", 30, 8, 9), "Ask for enough rather than more. Contentment and honesty with money are gifts worth praying for.", "Lord, give me what I need and keep my heart free from fear and greed. Amen."),
                Reflection("Finances", Passage("PHP", 4, 19), "God supplies what is needed, often through people and practical help. Do not be too proud to ask or to accept it.", "God, meet my needs and help me receive support with gratitude. Amen."),
                Reflection("Finances", Passage("2CO", 9, 8), "Even in tight seasons, God can provide enough for today and something to share. Take one small step toward a plan.", "Lord, provide for my household and give me wisdom with what I have. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 34, 10), Passage("HEB", 13, 5, 6), Passage("PSA", 37, 25)),
            keywords = setOf(
                "money", "debt", "bills", "financial", "finance", "rent", "broke", "poverty", "afford", "budget", "loan",
                "savings", "income", "salary", "paycheck", "expenses", "bankruptcy", "credit card", "poor", "eviction",
                "can't pay", "cannot pay", "struggling to pay", "owe", "creditor", "foreclosure", "tax", "wage", "payday",
                "cash", "penniless", "groceries", "food bank", "tithe", "tithing", "stewardship", "payments", "investment",
                "retirement", "pension", "inheritance", "insurance", "behind on", "living paycheck to paycheck"
            )
        ),
        Topic(
            title = "Parenting",
            readings = listOf(
                Reflection("Parenting", Passage("DEU", 6, 6, 7), "Faith is passed on in ordinary moments such as meals, car rides and bedtime. Pick one moment today to share it.", "Lord, help me teach my children about you through how I live. Amen."),
                Reflection("Parenting", Passage("PRO", 22, 6), "Guidance takes patience over many years. Pray for your child's character more than for quick results.", "Father, guide my child's steps and give me patience to guide them well. Amen."),
                Reflection("Parenting", Passage("EPH", 6, 4), "Firm love and gentleness belong together. Ask what your child needs from you today.", "God, make me gentle and firm in the right measure. Amen."),
                Reflection("Parenting", Passage("MAT", 19, 14), "Jesus welcomed children and still does. Bring your child's worries and your own to him.", "Jesus, bless my child and keep them close to you. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 127, 3), Passage("3JN", 1, 4), Passage("ISA", 54, 13)),
            keywords = setOf(
                "parenting", "parent", "child", "children", "kid", "toddler", "teenager", "teen", "son", "daughter", "motherhood", "fatherhood",
                                "grandchild", "grandchildren", "prodigal", "tantrum", "discipline", "homeschool", "single parent", "adolescent", "preteen", "tween", "stepchild", "stepson",
                "stepdaughter", "foster", "adopt", "adoption", "custody", "coparent", "grandson", "granddaughter", "grandkids",
                "daycare", "babysitter", "nanny", "bullying", "rebellious", "defiant", "teenage", "wayward", "raising kids",
                "raising children", "raising a child"
            )
        ),
        Topic(
            title = "Loneliness",
            readings = listOf(
                Reflection("Loneliness", Passage("PSA", 25, 16), "Tell God honestly how isolated you feel. He is not put off by it.", "Lord, turn to me and be gracious, for I feel alone. Amen."),
                Reflection("Loneliness", Passage("DEU", 31, 6), "Feeling alone does not mean you are. Take a small step toward someone today, even a short message.", "God, you never leave me. Help me reach out to someone. Amen."),
                Reflection("Loneliness", Passage("PSA", 68, 6), "God places the lonely in families and communities. Ask where he may be opening a door for you.", "Father, set me among people who will care for me and let me care for them. Amen."),
                Reflection("Loneliness", Passage("MAT", 28, 20), "Jesus promises his presence to the end of the age. Sit quietly and let that be enough for this moment.", "Jesus, be near to me now and make your presence known. Amen.")
            ),
            extraPassages = listOf(Passage("PSA", 27, 10), Passage("ISA", 49, 15), Passage("JHN", 14, 18)),
            keywords = setOf(
                "lonely", "loneliness", "alone", "isolated", "isolation", "friendless", "no friends", "left out", "abandoned",
                "forgotten", "unloved", "outcast", "new to town", "don't belong", "no one cares", "nobody cares", "lonesome", "by myself", "on my own", "all alone", "no one to talk to",
                "unwanted", "rejected", "excluded", "ignored", "outsider", "misunderstood", "friendship", "need friends",
                "make friends", "left behind", "have no one", "have nobody", "no one understands", "nobody understands"
            )
        )
    )
    val categories = topics.map { it.title }

    private val crisisPhrases = setOf(
        "suicide", "suicidal", "kill myself", "end my life", "end it all", "take my own life", "want to die",
        "wish i was dead", "wish i were dead", "better off dead", "don't want to live", "no reason to live",
        "self harm", "self-harm", "harm myself", "hurt myself", "cut myself", "cutting myself", "overdose"
    ).map(::stemPhrase)

    // Runs on the device only; the text is never stored or sent
    fun needsCrisisSupport(description: String): Boolean {
        val text = " ${stemPhrase(description)} "
        return crisisPhrases.any { text.contains(" $it ") }
    }

    fun recommend(category: String?, description: String, offsets: Map<String, Int> = emptyMap()): List<Reflection> {
        val text = " ${stemPhrase(description)} "
        val selected = topics.firstOrNull { it.title == category }
        // Longer phrase matches outrank single words; ties keep the topic list order
        val matches = topics.filter { it != selected }
            .map { topic -> topic to topic.stemmedKeywords.filterKeys { text.contains(" $it ") }.values.sum() }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
        return (listOfNotNull(selected) + matches).take(3).map { topic ->
            val index = Math.floorMod(offsets[topic.title] ?: 0, topic.readings.size)
            topic.readings[index]
        }
    }

    fun reflectionAt(topicTitle: String, offset: Int): Reflection? {
        val topic = topics.firstOrNull { it.title == topicTitle } ?: return null
        return topic.readings[Math.floorMod(offset, topic.readings.size)]
    }

    fun relatedPassages(reflection: Reflection): List<Passage> {
        val topic = topics.firstOrNull { it.title == reflection.title } ?: return emptyList()
        return (topic.readings.map(Reflection::scripture) + topic.extraPassages)
            .distinct()
            .filter { it != reflection.scripture }
    }

    val guidedJourneys = listOf(
        GuidedJourney(
            title = "Lent: Walking toward Easter",
            subtitle = "Seven days of repentance, mercy and quiet hope.",
            tradition = Tradition.Shared,
            steps = listOf(
                Reflection("Return with your whole heart", Passage("JOL", 2, 12, 13), "Lent begins with honesty, not performance. Bring your real heart to a merciful God.", "Lord, turn my heart back to you with honesty and trust. Amen."),
                Reflection("Create a clean heart", Passage("PSA", 51, 10, 12), "Ask God to renew what has grown tired or hardened inside you.", "God, create a clean heart in me and restore the joy of your care. Amen."),
                Reflection("Seen in secret", Passage("MAT", 6, 1, 4), "Practice one quiet act of kindness today that nobody else needs to notice.", "Father, teach me to love quietly and faithfully. Amen."),
                Reflection("Guided in the wilderness", Passage("LUK", 4, 1, 4), "Dry seasons are not wasted seasons. Lean on Scripture when comfort feels thin.", "Jesus, keep me grounded in your word when the road feels dry. Amen."),
                Reflection("Carry the cross daily", Passage("LUK", 9, 23, 24), "Name one small selfishness you can lay down today for someone else's good.", "Christ, show me how to follow you in small, concrete choices today. Amen."),
                Reflection("Love to the end", Passage("JHN", 13, 1, 5), "Jesus stooped to wash dusty feet. Look for one humble way to serve today.", "Lord Jesus, make me willing to serve with gentleness. Amen."),
                Reflection("Hope beyond the stone", Passage("ROM", 8, 11), "No dark Friday has the last word. Wait in steady hope for God's renewal.", "Living God, fill my waiting with resurrection hope. Amen.")
            )
        ),
        GuidedJourney(
            title = "Advent: Waiting in hope",
            subtitle = "Five days of stillness, watchfulness and expectancy.",
            tradition = Tradition.Shared,
            steps = listOf(
                Reflection("Light in the dark", Passage("ISA", 9, 2), "Waiting does not mean God is absent. Notice one place where light is already breaking in.", "God of light, steady my heart while I wait for you. Amen."),
                Reflection("Prepare the way", Passage("ISA", 40, 3, 5), "Clear a little noise from your schedule today so you have room to listen.", "Lord, make room in my hurried day to welcome you. Amen."),
                Reflection("Let it be to me", Passage("LUK", 1, 38), "Mary answered with quiet trust before she could see the whole road.", "Father, give me courage to say yes to what you ask of me. Amen."),
                Reflection("Joy that leaps", Passage("LUK", 1, 46, 49), "Recall one unexpected mercy from this year and thank God aloud for it.", "Lord, my soul magnifies you for the good you have done. Amen."),
                Reflection("God with us", Passage("MAT", 1, 23), "Christ enters ordinary homes and ordinary days. Welcome him into yours tonight.", "Emmanuel, stay close to me and to everyone I love. Amen.")
            )
        ),
        GuidedJourney(
            title = "Novena for peace and trust",
            subtitle = "Nine steady days of surrender and intercession.",
            tradition = Tradition.Catholic,
            steps = listOf(
                Reflection("Day 1: Place it in God's hands", Passage("1PE", 5, 7), "Name the intention you are carrying for these nine days and entrust it to Christ.", "Jesus, I trust in you. Receive this intention into your hands. Amen."),
                Reflection("Day 2: Peace in the storm", Passage("MRK", 4, 39, 40), "When circumstances stay loud, ask for calm inside your own heart first.", "Lord, speak peace over the storm inside me today. Amen."),
                Reflection("Day 3: Daily bread", Passage("MAT", 6, 11), "Ask only for what is needed today instead of borrowing tomorrow's fear.", "Father, give us our daily bread and quiet our anxious striving. Amen."),
                Reflection("Day 4: Mercy for others", Passage("COL", 3, 13), "Release one resentment that keeps stealing your peace.", "Christ, soften my heart and help me forgive as you forgive. Amen."),
                Reflection("Day 5: Walking in the light", Passage("PSA", 27, 1), "Remember that God is your light even when the next step feels unclear.", "Lord, be my light and my stronghold today. Amen."),
                Reflection("Day 6: Surrender of timing", Passage("PSA", 31, 14, 15), "Offer not only the outcome to God, but the timing too.", "God, my times are in your hands. Teach me patient trust. Amen."),
                Reflection("Day 7: Care for the weary", Passage("MAT", 11, 28, 30), "Pray for someone else who is carrying a heavy burden this week.", "Jesus, bring your rest to everyone who feels worn out today. Amen."),
                Reflection("Day 8: Gratitude in advance", Passage("PHP", 4, 6, 7), "Thank God for his faithfulness before you see the full answer.", "Lord, let your peace guard my heart and mind in Christ. Amen."),
                Reflection("Day 9: Resting in God's will", Passage("ROM", 8, 28), "Close these nine days with open hands, trusting God's care for what comes next.", "Father, into your hands I entrust this prayer and my whole life. Amen.")
            )
        ),
        GuidedJourney(
            title = "Rooted in Scripture",
            subtitle = "Five days of dwelling deeply in God's promises.",
            tradition = Tradition.Protestant,
            steps = listOf(
                Reflection("Planted by streams", Passage("PSA", 1, 1, 3), "Read today's passage twice slowly and underline one phrase to carry into your afternoon.", "Lord, plant my life deeply in your word. Amen."),
                Reflection("A lamp for the next step", Passage("PSA", 119, 105), "Scripture rarely lights the whole year at once. It lights the next faithful step.", "God, guide my feet today by your truth. Amen."),
                Reflection("Saved by grace", Passage("EPH", 2, 8, 9), "Rest in the gift of grace instead of trying to earn God's approval today.", "Father, thank you for grace I could never earn. Amen."),
                Reflection("Firm foundation", Passage("MAT", 7, 24, 25), "Choose one teaching of Jesus to put into practice in a real conversation today.", "Jesus, make me a doer of your word, not only a hearer. Amen."),
                Reflection("Nothing can separate us", Passage("ROM", 8, 38, 39), "End this series remembering that God's love in Christ holds steady.", "Lord, anchor my confidence in your unfailing love. Amen.")
            )
        ),
        GuidedJourney(
            title = "Walking in the Spirit",
            subtitle = "Five days of attentiveness, courage and renewal.",
            tradition = Tradition.Charismatic,
            steps = listOf(
                Reflection("Fresh wind", Passage("JHN", 14, 26), "Pause and welcome the Holy Spirit as your counselor before you begin your tasks.", "Holy Spirit, be my helper and teacher today. Amen."),
                Reflection("Boldness with gentleness", Passage("2TI", 1, 7), "Where fear has kept you quiet, ask for power, love and a sound mind.", "Lord, replace my fear with courage and love. Amen."),
                Reflection("Praying in weakness", Passage("ROM", 8, 26, 27), "When you run out of words, let a simple honest prayer be enough.", "Holy Spirit, intercede for me where my own words fall short. Amen."),
                Reflection("Growing good fruit", Passage("GAL", 5, 22, 23), "Ask the Spirit to show up in one specific relationship with patience and kindness.", "Holy Spirit, grow your fruit in my words and tone today. Amen."),
                Reflection("Overflowing hope", Passage("ROM", 15, 13), "Ask God to fill you with joy and peace so your life encourages someone else.", "God of hope, fill me by the power of the Holy Spirit. Amen.")
            )
        ),
        GuidedJourney(
            title = "Household and family prayers",
            subtitle = "Five shared prayers for meals, home and bedtime.",
            tradition = Tradition.Shared,
            steps = listOf(
                Reflection("Blessing this home", Passage("JOS", 24, 15), "Ask God to make your home a place of welcome, honesty and peace.", "Lord, bless everyone who lives in or visits this home. Amen."),
                Reflection("Around the table", Passage("PSA", 136, 1), "Before a meal, let each person name one small thing they are thankful for today.", "Father, thank you for this food and for the gift of sharing it together. Amen."),
                Reflection("Patience under one roof", Passage("COL", 3, 12, 14), "Close quarters test patience. Choose a gentle tone before correcting someone today.", "Jesus, clothe our household with compassion, kindness and patience. Amen."),
                Reflection("Watching over loved ones", Passage("PSA", 121, 7, 8), "Pray by name for family members near and far as they go about their day.", "Lord, watch over our coming and going today. Amen."),
                Reflection("Peace at bedtime", Passage("PSA", 4, 8), "End the day together by thanking God for one good moment and laying down worries.", "God, grant this home quiet rest and peaceful sleep tonight. Amen.")
            )
        ),
        GuidedJourney(
            title = "Peace in uncertain days",
            subtitle = "Five days for steadiness when life feels unsettled.",
            tradition = Tradition.Shared,
            steps = listOf(devotionals[0], devotionals[1], devotionals[6], devotionals[11], devotionals[13])
        ),
        GuidedJourney(
            title = "Faith in action",
            subtitle = "Five days for living out love in ordinary work.",
            tradition = Tradition.Shared,
            steps = listOf(devotionals[3], devotionals[5], devotionals[7], devotionals[9], devotionals[10])
        ),
        GuidedJourney(
            title = "Learning gratitude",
            subtitle = "Three days for noticing quiet gifts.",
            tradition = Tradition.Shared,
            steps = listOf(devotionals[4], devotionals[8], devotionals[12])
        )
    )

    val growthPlans: Map<String, List<Reflection>> = guidedJourneys.associate { it.title to it.steps }

    fun journeysFor(tradition: Tradition): List<GuidedJourney> =
        if (tradition == Tradition.Shared) guidedJourneys
        else guidedJourneys.sortedBy { if (it.tradition == tradition) 0 else if (it.tradition == Tradition.Shared) 1 else 2 }

    /** Journal and journey figures for [year]. Journey progress has no dates, so it covers all time. */
    fun faithfulnessReview(
        entries: List<Journal>,
        year: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
        practiced: Set<LocalDate> = emptySet(),
        journeyProgress: Collection<List<Boolean>> = emptyList(),
        wall: List<WallPost> = emptyList(),
        today: LocalDate = LocalDate.now(zoneId)
    ): FaithfulnessReview {
        val inYear = entries.filter {
            Instant.ofEpochMilli(it.created).atZone(zoneId).year == year
        }.sortedByDescending { it.updated }
        val answered = inYear.filter { it.answered }
        val themes = inYear
            .flatMap { it.tags.split(',').map(String::trim) }
            .filter(String::isNotBlank)
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(5)
            .map { it.key to it.value }
        val busiestMonth = inYear
            .groupingBy { Instant.ofEpochMilli(it.created).atZone(zoneId).month }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
            ?.getDisplayName(TextStyle.FULL, Locale.getDefault())
        val prompt = when {
            inYear.isEmpty() -> "Your private journal is ready whenever you want to look back on what you prayed."
            answered.isEmpty() -> "You brought ${inYear.size} honest ${if (inYear.size == 1) "prayer" else "prayers"} before God in $year. Keep watching for quiet faithfulness."
            else -> "In $year you recorded ${inYear.size} ${if (inYear.size == 1) "prayer" else "prayers"} and marked ${answered.size} answered. Pause to thank God for how he met you."
        }
        val practicedInYear = practiced.filter { it.year == year }.toSet()
        val shared = wall.filter {
            it.mine && it.status == "Published" && Instant.ofEpochMilli(it.created).atZone(zoneId).year == year
        }
        val requests = shared.filter { it.kind == "prayer" }
        return FaithfulnessReview(
            year = year,
            totalEntries = inYear.size,
            answeredCount = answered.size,
            activeCount = inYear.size - answered.size,
            topThemes = themes,
            busiestMonth = busiestMonth,
            answeredHighlights = answered.take(5),
            reflectionPrompt = prompt,
            monthlyCounts = List(12) { month ->
                inYear.count { Instant.ofEpochMilli(it.created).atZone(zoneId).monthValue == month + 1 }
            },
            daysPracticed = practicedInYear.size,
            longestStreak = longestStreak(practicedInYear),
            currentStreak = if (year == today.year) streak(practiced, today) else null,
            journeysFinished = journeyProgress.count { days -> days.isNotEmpty() && days.all { it } },
            journeyDaysDone = journeyProgress.sumOf { days -> days.count { it } },
            requestsShared = requests.size,
            prayersReceived = requests.sumOf { it.prayerCount },
            testimoniesShared = shared.count { it.kind == "testimony" }
        )
    }

    /** The journey and day a Supporter should open next: finish what is started, otherwise begin the next fresh journey. */
    fun nextStep(journeys: List<GuidedJourney>, done: (String, Int) -> Boolean): Pair<GuidedJourney, Int> {
        fun doneCount(journey: GuidedJourney) = journey.steps.indices.count { done(journey.title, it) }
        val started = journeys.firstOrNull { doneCount(it) in 1 until it.steps.size }
        val journey = started ?: journeys.firstOrNull { doneCount(it) == 0 } ?: journeys.first()
        val day = journey.steps.indices.firstOrNull { !done(journey.title, it) } ?: 0
        return journey to day
    }

    /**
     * How many journey days are open: one per calendar day since the journey was started, so missed days stay open
     * for catching up. Days already done always stay open. Progress saved before start dates were recorded opens one day past the furthest day done.
     */
    fun unlockedDays(start: LocalDate?, today: LocalDate, done: List<Boolean>): Int {
        val doneSpan = done.lastIndexOf(true) + 1
        val open = if (start != null) {
            maxOf(ChronoUnit.DAYS.between(start, today).toInt().coerceAtLeast(0) + 1, doneSpan)
        } else {
            doneSpan + 1
        }
        return open.coerceIn(1, done.size.coerceAtLeast(1))
    }

    private fun weekOf(day: LocalDate) = day.get(IsoFields.WEEK_BASED_YEAR) * 100 + day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

    /**
     * Consecutive practice days ending today, or yesterday when today is not practiced yet.
     * One missed day per calendar week is forgiven when practice resumes the day before it.
     */
    fun streakState(practiced: Set<LocalDate>, today: LocalDate): Streak {
        var day = if (today in practiced) today else today.minusDays(1)
        var count = 0
        var restDay = false
        val forgiven = mutableSetOf<Int>()
        while (true) {
            if (day in practiced) count++
            else if (day.minusDays(1) in practiced && forgiven.add(weekOf(day))) {
                if (today !in practiced && day == today.minusDays(1)) restDay = true
            } else break
            day = day.minusDays(1)
        }
        return Streak(count, restDay)
    }

    fun streak(practiced: Set<LocalDate>, today: LocalDate): Int = streakState(practiced, today).days

    /** The longest run of practice days, with the same weekly grace day as [streakState]. */
    fun longestStreak(practiced: Set<LocalDate>): Int {
        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        val forgiven = mutableSetOf<Int>()
        practiced.sorted().forEach { day ->
            val last = previous
            run = when {
                last == null -> 1
                last.plusDays(1) == day -> run + 1
                last.plusDays(2) == day && forgiven.add(weekOf(last.plusDays(1))) -> run + 1
                else -> { forgiven.clear(); 1 }
            }
            longest = maxOf(longest, run)
            previous = day
        }
        return longest
    }

    val streakMilestones = listOf(7, 30, 100)

    /** The highest milestone newly reached by [streak], or null when none is beyond [celebrated]. */
    fun milestoneReached(streak: Int, celebrated: Int): Int? = streakMilestones.lastOrNull { it <= streak && it > celebrated }

    fun milestoneVerse(milestone: Int) = when {
        milestone >= 100 -> Passage("PSA", 92, 12, 13)
        milestone >= 30 -> Passage("GAL", 6, 9)
        else -> Passage("LAM", 3, 22, 23)
    }

    /** Reflections matched on-device to the user's journal tags and unanswered prayers. */
    fun suggestionsFor(entries: List<Journal>): List<Reflection> {
        val recent = entries.sortedByDescending { it.updated }
        val text = recent.filterNot { it.answered }.take(10).joinToString(" ") { "${it.tags} ${it.body}" } +
            " " + recent.take(20).joinToString(" ") { it.tags }
        return recommend(null, text)
    }
}
