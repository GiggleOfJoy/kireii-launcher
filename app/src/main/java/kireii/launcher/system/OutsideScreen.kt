package kireii.launcher.system

import android.annotation.SuppressLint
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.system.Os
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * A small card with an emote, the time and the date on the outside screen of
 * Kyocera flip phones. The phone draws its own clock there, which apps cannot
 * change, but it shows cards of apps for a few seconds while it is closed.
 *
 * The card is drawn by the phone's system itself, so nothing unusual goes in:
 * simple layouts, pictures and only text its font has. It takes one picture and
 * three texts; tools/bigtime.py tells how the big time comes about with that.
 */
object OutsideScreen {
    const val OFF = "off"
    const val BY_TIME = "time"
    const val FAVORITES = "favorites"
    val MODES: List<Pair<String, Int>> = listOf(
        OFF to R.string.k_sound_off,
        BY_TIME to R.string.o_by_time,
        FAVORITES to R.string.o_favorites
    )
    val SIZES: List<Pair<String, Int>> = listOf(
        "big" to R.string.o_big, "small" to R.string.o_small
    )

    /**
     * [small] is the emote alone, 0 when there is none. [layout] is the card
     * with the big time; [preview] shows how that one looks.
     */
    class Emote(val id: String, val small: Int, val layout: Int, val preview: Int)

    val EMOTES = listOf(
        Emote("petals", 0, R.layout.o_petals, R.drawable.o_p_petals),
        Emote("sparkles", 0, R.layout.o_sparkles, R.drawable.o_p_sparkles),
        Emote("hearts", 0, R.layout.o_hearts, R.drawable.o_p_hearts),
        Emote("moonlight", 0, R.layout.o_moonlight, R.drawable.o_p_moonlight),
        Emote("sunny", R.drawable.emote_sunny, R.layout.o_sunny, R.drawable.o_p_sunny),
        Emote("wake", R.drawable.emote_wake, R.layout.o_wake, R.drawable.o_p_wake),
        Emote("coffee", R.drawable.emote_coffee, R.layout.o_coffee, R.drawable.o_p_coffee),
        Emote("morning", R.drawable.emote_morning, R.layout.o_morning, R.drawable.o_p_morning),
        Emote("love", R.drawable.emote_love, R.layout.o_love, R.drawable.o_p_love),
        Emote("flower", R.drawable.emote_flower, R.layout.o_flower, R.drawable.o_p_flower),
        Emote("joy", R.drawable.emote_joy, R.layout.o_joy, R.drawable.o_p_joy),
        Emote("smile", R.drawable.emote_smile, R.layout.o_smile, R.drawable.o_p_smile),
        Emote("cheer", R.drawable.emote_cheer, R.layout.o_cheer, R.drawable.o_p_cheer),
        Emote("wink", R.drawable.emote_wink, R.layout.o_wink, R.drawable.o_p_wink),
        Emote("bear", R.drawable.emote_bear, R.layout.o_bear, R.drawable.o_p_bear),
        Emote("cat", R.drawable.emote_cat, R.layout.o_cat, R.drawable.o_p_cat),
        Emote("blush", R.drawable.emote_blush, R.layout.o_blush, R.drawable.o_p_blush),
        Emote("hug", R.drawable.emote_hug, R.layout.o_hug, R.drawable.o_p_hug),
        Emote("magic", R.drawable.emote_magic, R.layout.o_magic, R.drawable.o_p_magic),
        Emote("star", R.drawable.emote_star, R.layout.o_star, R.drawable.o_p_star),
        Emote("calm", R.drawable.emote_calm, R.layout.o_calm, R.drawable.o_p_calm),
        Emote("bath", R.drawable.emote_bath, R.layout.o_bath, R.drawable.o_p_bath),
        Emote("cosy", R.drawable.emote_cosy, R.layout.o_cosy, R.drawable.o_p_cosy),
        Emote("evening", R.drawable.emote_evening, R.layout.o_evening, R.drawable.o_p_evening),
        Emote("sleep", R.drawable.emote_sleep, R.layout.o_sleep, R.drawable.o_p_sleep),
        Emote("night", R.drawable.emote_night, R.layout.o_night, R.drawable.o_p_night),
        Emote("sleepycat", R.drawable.emote_sleepycat, R.layout.o_sleepycat, R.drawable.o_p_sleepycat),
        Emote("dream", R.drawable.emote_dream, R.layout.o_dream, R.drawable.o_p_dream)
    )

    /** The faces as text, to start an own card from. The drawn scenes have none. */
    val FACE_TEXTS: Map<String, Pair<String, String>> = mapOf(
        "sunny" to ("☀(´" to "`)ﾉ"),
        "wake" to ("ヽ(^" to "^)ﾉ"),
        "coffee" to ("(´" to "`)☕"),
        "morning" to ("(*ﾟ" to "ﾟ*)☆"),
        "love" to ("(｡♥" to "♥｡)"),
        "flower" to ("(◕" to "◕✿)"),
        "joy" to ("(≧" to "≦)♡"),
        "smile" to ("(*^" to "^*)♪"),
        "cheer" to ("٩(◕" to "◕)۶"),
        "wink" to ("(^" to "~)☆"),
        "bear" to ("ʕ•" to "•ʔ♡"),
        "cat" to ("=^･" to "･^="),
        "blush" to ("(⁄⁄" to "⁄⁄)"),
        "hug" to ("づ◕" to "◕)づ"),
        "magic" to ("(∩^" to "^)⊃☆"),
        "star" to ("☆(>" to "<)☆"),
        "calm" to ("(⌒" to "⌒)♪"),
        "bath" to ("(´" to "`)♨"),
        "cosy" to ("(*´" to "`*)♡"),
        "evening" to ("☆(´" to "`)☽"),
        "sleep" to ("(-" to "-)zZ"),
        "night" to ("☾(˘" to "˘)☆"),
        "sleepycat" to ("(=˘" to "˘=)zZ"),
        "dream" to ("(￣" to "￣)zZ")
    )

    private val MORNING = listOf("sunny", "wake", "coffee", "morning", "sparkles")
    private val DAY = listOf(
        "petals", "love", "flower", "joy", "smile", "cheer", "wink", "bear", "cat", "hug",
        "magic", "star"
    )
    private val EVENING = listOf("calm", "bath", "cosy", "evening", "blush", "hearts")
    private val NIGHT = listOf("sleep", "night", "sleepycat", "dream", "moonlight")

    private const val LIBRARY = "jp.kyocera.sublcd"
    private const val SCREEN_STATE = "jp.kyocera.sublcd.SCREEN_STATE"
    private const val SMALL_LAYOUT = "k_sublcd_template_1"
    private const val CARD = 1
    private const val SHOWN_FOR = 6000
    /** A key press this soon after a card shows the phone's own clock instead. */
    private const val PAUSE = 10_000L

    private var lastCard = -PAUSE

    /** The phone's own layout for a small card: a picture with a line of text below. */
    @SuppressLint("DiscouragedApi")
    private fun smallLayout(context: Context) =
        context.resources.getIdentifier(SMALL_LAYOUT, "layout", "android")

    fun exists(context: Context): Boolean = try {
        context.packageManager.systemSharedLibraryNames?.contains(LIBRARY) == true
    } catch (_: Exception) {
        false
    }

    /** Must be registered while the app runs: Android sends this to no one else. */
    fun listen(context: Context) {
        if (!exists(context)) return
        OutsideTexts.list(Prefs(context)) // Takes over the text of V1.4.
        checkRestart(context)
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.getBooleanExtra("state", false)) lightsUp(context) else survived(context)
            }
        }, IntentFilter(SCREEN_STATE))
    }

    /** The outside screen went on, or its key was pressed. A card causes this too. */
    private fun lightsUp(context: Context) {
        note(context, "signal", "")
        if (Prefs(context).outsideMode == OFF) return
        if (SystemClock.elapsedRealtime() - lastCard >= PAUSE) show(context)
    }

    private fun show(context: Context) {
        lastCard = SystemClock.elapsedRealtime()
        val result = try {
            store(context).edit().putInt(PENDING, Os.getppid()).commit()
            main.postDelayed({ survived(context) }, PAUSE)
            send(context, card(context, Calendar.getInstance()))
            L.s(R.string.o_sent)
        } catch (e: Throwable) {
            // A phone that differs must not cost the home screen.
            survived(context)
            L.s(R.string.o_failed) + " (" + (e.cause ?: e).javaClass.simpleName + ")"
        }
        note(context, "card", result)
    }

    // The phone's system draws the card. Should it ever stumble over one, the
    // whole phone restarts, and it must not do so again at every closing.

    private const val PENDING = "pending"
    private val main = Handler(Looper.getMainLooper())

    private fun survived(context: Context) {
        store(context).edit().remove(PENDING).apply()
    }

    /**
     * All apps are started by one process of the system, which only changes
     * when the system restarts. After that during a card, a simpler one is used.
     */
    private fun checkRestart(context: Context) {
        val before = store(context).getInt(PENDING, 0)
        survived(context)
        if (before == 0 || before == Os.getppid()) return
        val prefs = Prefs(context)
        if (prefs.outsideBig) {
            prefs.outsideBig = false // Own texts need the big card, so they rest too.
        } else prefs.outsideMode = OFF
        note(context, "card", L.s(R.string.o_restarted))
    }

    /** The emotes to choose from with the chosen size of the time. */
    fun available(prefs: Prefs): List<Emote> = EMOTES.filter { prefs.outsideBig || it.small != 0 }

    /** The emotes that may show now, in the order of the list. */
    fun choices(prefs: Prefs, hour: Int): List<String> {
        val own = if (prefs.outsideBig) OutsideTexts.list(prefs).map { it.id } else emptyList()
        val available = own + available(prefs).map { it.id }
        val favorites = available.filter { it in prefs.outsideEmotes }
        if (prefs.outsideMode == FAVORITES && favorites.isNotEmpty()) return favorites
        return when (hour) {
            in 5..10 -> MORNING
            in 11..17 -> DAY
            in 18..21 -> EVENING
            else -> NIGHT
        }.filter { it in available }
    }

    /**
     * Time and date in at most 16 characters, which is what fits. Only
     * characters every Japanese phone font has.
     */
    fun text(prefs: Prefs, now: Calendar): String {
        val time = SimpleDateFormat(if (prefs.clock24) "HH:mm" else "h:mm", Locale.ROOT)
            .format(now.time)
        val day = now.get(Calendar.DAY_OF_MONTH)
        val month = now.get(Calendar.MONTH) + 1
        val weekday = now.get(Calendar.DAY_OF_WEEK) - 1
        val date = when (L.locale().language) {
            "ja" -> "$month/$day(" + WEEKDAYS_JA[weekday] + ")"
            "fr" -> listOf("dim", "lun", "mar", "mer", "jeu", "ven", "sam")[weekday] +
                " $day/$month"
            else -> SimpleDateFormat("EEE d MMM", Locale.ENGLISH).format(now.time)
        }
        return "$time $date"
    }

    private const val WEEKDAYS_JA = "日月火水木金土"
    private val WEEKDAYS_EN = listOf("SU", "MO", "TU", "WE", "TH", "FR", "SA")
    private val WEEKDAYS_FR = listOf("DI", "LU", "MA", "ME", "JE", "VE", "SA")

    /** Day and month in at most five characters, to stand beside the big time. */
    fun shortDate(now: Calendar): String {
        val day = now.get(Calendar.DAY_OF_MONTH)
        val month = now.get(Calendar.MONTH) + 1
        return when (L.locale().language) {
            "ja" -> "$month/$day"
            "fr" -> "$day/$month"
            else -> "$day.$month"
        }
    }

    /** The picture of this minute. */
    @SuppressLint("DiscouragedApi")
    private fun timePicture(context: Context, prefs: Prefs, now: Calendar): Int {
        val digits = SimpleDateFormat(if (prefs.clock24) "HHmm" else "hmm", Locale.ROOT)
            .format(now.time)
        return context.resources.getIdentifier("o_t_$digits", "drawable", context.packageName)
    }

    /** What the phone's system reads from the notification. */
    fun card(context: Context, now: Calendar): Bundle {
        val prefs = Prefs(context)
        val id = next(prefs, now)
        val own = OutsideTexts.find(prefs, id)
        val card = when {
            own != null -> ownCard(context, prefs, now, own)
            prefs.outsideBig -> bigCard(context, prefs, now, emote(id))
            else -> smallCard(context, prefs, now, emote(id))
        }
        return card.apply {
            putInt("sublcd.category", 2) // Shown at once, only while closed.
            // Below every card of the phone itself: calls and messages go first.
            putInt("sublcd.driority", -1)
            putInt("sublcd.duration", SHOWN_FOR)
            putInt("sublcd.flags", 1) // The key outside ends it.
        }
    }

    private fun emote(id: String) = EMOTES.first { it.id == id }

    private var last = ""

    /** By chance one of those that may show now, but not the last one again. */
    private fun next(prefs: Prefs, now: Calendar): String {
        val choices = choices(prefs, now.get(Calendar.HOUR_OF_DAY))
        last = choices.filter { it != last }.ifEmpty { choices }.random()
        return last
    }

    private fun smallCard(context: Context, prefs: Prefs, now: Calendar, emote: Emote) = Bundle().apply {
        putInt("sublcd.layout", smallLayout(context))
        putInt("sublcd.icon", emote.small)
        putCharSequence("sublcd.text", text(prefs, now))
        // With a second text the first is taken as it is, not as a resource name.
        putCharSequence("sublcd.text2", "")
    }

    private fun bigCard(context: Context, prefs: Prefs, now: Calendar, emote: Emote) = Bundle().apply {
        val weekday = now.get(Calendar.DAY_OF_WEEK) - 1
        putInt("sublcd.layout", emote.layout)
        putInt("sublcd.icon", timePicture(context, prefs, now))
        putCharSequence(
            "sublcd.title", when (L.locale().language) {
                "ja" -> WEEKDAYS_JA[weekday].toString()
                "fr" -> WEEKDAYS_FR[weekday]
                else -> WEEKDAYS_EN[weekday]
            }
        )
        putCharSequence("sublcd.text", shortDate(now))
        putCharSequence("sublcd.text2", "")
    }

    /** Three texts are all a card takes, so the weekday is part of the layout. */
    @SuppressLint("DiscouragedApi")
    private fun ownCard(
        context: Context, prefs: Prefs, now: Calendar, own: OutsideTexts.Text
    ) = Bundle().apply {
        val language = L.locale().language.takeIf { it == "ja" || it == "fr" } ?: "en"
        val weekday = now.get(Calendar.DAY_OF_WEEK) - 1
        putInt(
            "sublcd.layout", context.resources.getIdentifier(
                "o_own_${language}_$weekday", "layout", context.packageName
            )
        )
        putInt("sublcd.icon", timePicture(context, prefs, now))
        putCharSequence("sublcd.title", OutsideFont.clean(own.left))
        // The phone splits this into two lines.
        putCharSequence(
            "sublcd.text", OutsideFont.clean(own.right) + "\n" + shortDate(now)
        )
    }

    private fun send(context: Context, card: Bundle) {
        check(card.getInt("sublcd.layout") != 0 && card.getInt("sublcd.icon") != 0)
        @Suppress("DEPRECATION")
        val notification = Notification.Builder(context)
            .setSmallIcon(card.getInt("sublcd.icon"))
            .addExtras(Bundle().apply { putBundle("sublcd.EXTENSIONS", card) })
            .build()
        try {
            val manager = Class.forName("$LIBRARY.SubLcdManager", true, context.classLoader)
            val instance = manager.getMethod("getInstance", Context::class.java)
                .invoke(null, context)
            manager.getMethod("notify", Int::class.java, Notification::class.java)
                .invoke(instance, CARD, notification)
        } catch (_: ReflectiveOperationException) {
            sendDirectly(context, notification)
        }
    }

    /** The same request without the phone's library. */
    @SuppressLint("PrivateApi")
    private fun sendDirectly(context: Context, notification: Notification) {
        val service = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "sublcd") as IBinder
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken("$LIBRARY.ISubLcdManager")
            data.writeString(context.packageName)
            data.writeString(null)
            data.writeInt(CARD)
            data.writeInt(1)
            notification.writeToParcel(data, 0)
            check(service.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0))
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    // ---- For the check in the settings ----

    private fun store(context: Context) =
        context.getSharedPreferences("outside", Context.MODE_PRIVATE)

    private fun note(context: Context, key: String, text: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        store(context).edit().putString(key, "$time  $text".trim()).apply()
    }

    fun report(context: Context): String {
        fun last(key: String) = store(context).getString(key, null) ?: L.s(R.string.m_check_never)
        return L.s(R.string.o_check_help) + "\n\n" +
            L.s(R.string.o_last_signal) + "\n" + last("signal") + "\n\n" +
            L.s(R.string.o_last_card) + "\n" + last("card")
    }
}
