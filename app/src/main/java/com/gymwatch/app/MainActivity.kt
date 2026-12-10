package com.gymwatch.app

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

class MainActivity : Activity() {

    private val routines = mutableListOf<WorkoutRoutine>()
    private var activeRoutineId = "w1"
    private var currentExerciseId: String? = null
    private var editingExerciseId: String? = null

    private enum class Screen { HOME, LIST, FOCUS, EDITOR, GUIDE, GUIDE_DETAIL }
    private var currentScreen = Screen.HOME
    private var guideBackScreen = Screen.HOME
    private var guideFilterCat = "Tutti"
    private var activeGuideSpec: MachineSpec = GymData.catalog[0]
    private var guideOpenedFromFocus = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private var uiTickerRunning = false

    private lateinit var rootContainer: FrameLayout
    private var focusRingRef: SquareRingFrame? = null
    private var focusTimerTv: TextView? = null
    private var focusStatusTv: TextView? = null

    private var edIcon = "chest"
    private var edName = ""
    private var edWeight = 30.0
    private var edSets = 4
    private var edReps = 10
    private var edRest = 60

    private val uiTickRunnable = object : Runnable {
        override fun run() {
            syncTimerAndRefreshIfNeeded()
            if (uiTickerRunning) uiHandler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadData()
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(GymPalette.bg)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        setContentView(rootContainer)

        val ts = TimerStore.load(this)
        if ((ts.state == "running" || ts.state == "paused" || ts.state == "finished") &&
            activeRoutine().exercises.any { it.id == ts.exId }
        ) {
            currentExerciseId = ts.exId
            syncTimerAndRefreshIfNeeded(forceRender = true)
        } else {
            renderHome()
        }
    }

    override fun onResume() {
        super.onResume()
        uiTickerRunning = true
        syncTimerAndRefreshIfNeeded(forceRender = currentScreen == Screen.FOCUS)
        uiHandler.removeCallbacks(uiTickRunnable)
        uiHandler.postDelayed(uiTickRunnable, 250)
    }

    override fun onPause() {
        super.onPause()
        uiTickerRunning = false
        uiHandler.removeCallbacks(uiTickRunnable)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (currentScreen) {
            Screen.HOME -> super.onBackPressed()
            Screen.LIST -> renderHome()
            Screen.FOCUS -> { currentExerciseId = null; renderList() }
            Screen.EDITOR -> {
                val cur = currentExerciseId
                if (cur != null && editingExerciseId == cur) enterFocus(cur) else renderList()
            }
            Screen.GUIDE -> if (guideBackScreen == Screen.LIST) renderList() else renderHome()
            Screen.GUIDE_DETAIL -> {
                val cur = currentExerciseId
                if (guideOpenedFromFocus && cur != null) renderFocus() else renderGuide()
            }
        }
    }

    // ==================== WALL-CLOCK TIMER SYNC ====================
    private fun syncTimerAndRefreshIfNeeded(forceRender: Boolean = false) {
        val ts = TimerStore.load(this)
        val now = System.currentTimeMillis()
        var stateChanged = false

        if (ts.state == "running") {
            if (ts.mode == "rest") {
                if (ts.endWallMs - now <= 0L) {
                    ts.state = "finished"
                    ts.pausedMs = 0L
                    if (!ts.alertFired) {
                        ts.alertFired = true
                        TimerStore.triggerAlert(this)
                    }
                    TimerStore.save(this, ts)
                    TimerStore.cancelAlarm(this)
                    TimerStore.stopFgService(this)
                    stateChanged = true
                }
            } else if (ts.mode == "cardio" && ts.totalMs > 0L) {
                val elapsed = ts.pausedMs + (now - ts.startWallMs)
                if (elapsed >= ts.totalMs && !ts.alertFired) {
                    ts.alertFired = true
                    TimerStore.save(this, ts)
                    TimerStore.triggerAlert(this)
                    stateChanged = true
                }
            }
        }

        if (forceRender || (stateChanged && currentScreen == Screen.FOCUS && currentExerciseId == ts.exId)) {
            if (currentExerciseId != null) renderFocus()
            return
        }

        if (currentScreen == Screen.FOCUS && currentExerciseId == ts.exId) {
            if (ts.mode == "rest") {
                val rem = when (ts.state) {
                    "running" -> max(0L, ts.endWallMs - now)
                    "paused" -> ts.pausedMs
                    "finished" -> 0L
                    else -> ts.totalMs
                }
                focusTimerTv?.text = fmtTime(rem, ceilMode = true)
                val p = if (ts.state == "finished") 0f else if (ts.totalMs > 0) rem.toFloat() / ts.totalMs else 1f
                focusRingRef?.setProgress(p)
            } else if (ts.mode == "cardio") {
                val elapsed = when (ts.state) {
                    "running" -> max(0L, ts.pausedMs + (now - ts.startWallMs))
                    "paused" -> ts.pausedMs
                    else -> 0L
                }
                focusTimerTv?.text = fmtTime(elapsed, ceilMode = false)
                val p = if (ts.totalMs > 0) min(1f, elapsed.toFloat() / ts.totalMs) else 1f
                focusRingRef?.setProgress(p)
                if (ts.alertFired && ts.state == "running") {
                    focusStatusTv?.text = "OBIETTIVO RAGGIUNTO! (CONTINUA O FERMA)"
                    focusStatusTv?.setTextColor(GymPalette.accent)
                }
            }
        }
    }

    // ==================== STORAGE ====================
    private fun loadData() {
        routines.clear()
        val raw = getSharedPreferences("gymwatch_prefs", Context.MODE_PRIVATE).getString("data_json", null)
        if (raw != null) {
            try {
                val root = JSONObject(raw)
                activeRoutineId = root.optString("activeId", "w1")
                val arr = root.getJSONArray("workouts")
                for (i in 0 until arr.length()) {
                    val wObj = arr.getJSONObject(i)
                    val exList = mutableListOf<ExerciseItem>()
                    val exArr = wObj.getJSONArray("exercises")
                    for (j in 0 until exArr.length()) {
                        val e = exArr.getJSONObject(j)
                        exList.add(ExerciseItem(
                            e.getString("id"), e.optString("icon", "chest"), e.getString("name"),
                            e.optDouble("weight", 30.0), e.optInt("sets", 4), e.optInt("reps", 10),
                            e.optInt("rest", 60), e.optInt("completedSets", 0)
                        ))
                    }
                    routines.add(WorkoutRoutine(wObj.getString("id"), wObj.getString("name"), exList))
                }
            } catch (_: Exception) { routines.clear() }
        }
        if (routines.isEmpty()) {
            routines.add(WorkoutRoutine("w1", "Scheda Full Body", mutableListOf(
                ExerciseItem("e1", "chest", "Chest Press", 32.5, 4, 10, 60, 0),
                ExerciseItem("e2", "lat", "Lat Machine", 45.0, 4, 10, 90, 0),
                ExerciseItem("e3", "legpress", "Leg Press", 100.0, 4, 10, 90, 0),
                ExerciseItem("e4", "adductor", "Adductor", 35.0, 3, 15, 60, 0),
                ExerciseItem("e5", "abs", "Abdominal Crunch", 25.0, 3, 15, 45, 0)
            )))
            activeRoutineId = "w1"
            saveData()
        }
    }

    private fun saveData() {
        try {
            val root = JSONObject(); root.put("activeId", activeRoutineId)
            val arr = JSONArray()
            for (w in routines) {
                val wObj = JSONObject(); wObj.put("id", w.id); wObj.put("name", w.name)
                val exArr = JSONArray()
                for (e in w.exercises) {
                    val eObj = JSONObject()
                    eObj.put("id", e.id); eObj.put("icon", e.icon); eObj.put("name", e.name)
                    eObj.put("weight", e.weight); eObj.put("sets", e.sets); eObj.put("reps", e.reps)
                    eObj.put("rest", e.rest); eObj.put("completedSets", e.completedSets)
                    exArr.put(eObj)
                }
                wObj.put("exercises", exArr); arr.put(wObj)
            }
            root.put("workouts", arr)
            getSharedPreferences("gymwatch_prefs", Context.MODE_PRIVATE).edit().putString("data_json", root.toString()).apply()
        } catch (_: Exception) {}
    }

    private fun activeRoutine(): WorkoutRoutine = routines.find { it.id == activeRoutineId } ?: routines[0]
    private fun fmtWeight(w: Double): String = if (w % 1.0 == 0.0) "${w.toInt()}" else "$w"
    private fun fmtTime(ms: Long, ceilMode: Boolean = true): String {
        val sec = if (ceilMode) max(0, ceil(ms / 1000.0).toInt()) else max(0, (ms / 1000L).toInt())
        return "%02d:%02d".format(sec / 60, sec % 60)
    }

    private fun pillBg(fill: Int, radiusDp: Int, strokeColor: Int = Color.TRANSPARENT, strokeDp: Int = 0): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(radiusDp).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
        }
    }

    private fun makeBtn(label: String, bg: Int, fg: Int, textSp: Float = 12f, radiusDp: Int = 10, padV: Int = 8, padH: Int = 10, stroke: Int = Color.TRANSPARENT, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label; setTextColor(fg); setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            background = pillBg(bg, radiusDp, stroke, if (stroke != Color.TRANSPARENT) 1 else 0)
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
            setOnClickListener { onClick() }
        }
    }

    private fun showToastMsg(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun scrollContainer(padH: Int = 12, padV: Int = 10): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this).apply { setBackgroundColor(GymPalette.bg); isVerticalScrollBarEnabled = false }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(padH), dp(padV), dp(padH), dp(14)) }
        scroll.addView(box)
        return scroll to box
    }

    private fun setScreenContent(view: View) {
        rootContainer.removeAllViews()
        rootContainer.addView(view)
    }

    // ==================== 0. HOME ====================
    private fun renderHome() {
        currentScreen = Screen.HOME
        val (scroll, box) = scrollContainer(12, 12)
        val routine = activeRoutine()
        val missingTotal = routine.exercises.filter { !GymData.isCardio(it.icon) }.sumOf { max(0, it.sets - it.completedSets) }
        val doneMachines = routine.exercises.count { it.completedSets >= it.sets }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        header.addView(View(this).apply { background = pillBg(GymPalette.accent, 2); layoutParams = LinearLayout.LayoutParams(dp(4), dp(16)).apply { rightMargin = dp(6) } })
        header.addView(TextView(this).apply { text = "GYMWATCH"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTypeface(null, Typeface.BOLD_ITALIC); layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        header.addView(TextView(this).apply { text = "PRO"; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; background = pillBg(GymPalette.surface, 5, GymPalette.border, 1); setPadding(dp(6), dp(2), dp(6), dp(2)) })
        box.addView(header)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.surface, 12, GymPalette.accent, 1); setPadding(dp(10), dp(9), dp(10), dp(9))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4); bottomMargin = dp(10) }
        }
        hero.addView(TextView(this).apply { text = "SCHEDA ATTIVA"; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD })
        hero.addView(TextView(this).apply { text = routine.name; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        hero.addView(TextView(this).apply { text = "$doneMachines/${routine.exercises.size} es. • Mancano $missingTotal serie"; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD })
        box.addView(hero)

        box.addView(makeBtn("▶ INIZIA ALLENAMENTO", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 12, 12, 10) { renderList() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        })

        val secRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        secRow.addView(makeBtn("ⓘ GUIDA", GymPalette.surface, GymPalette.text, 11f, 10, 10, 6, GymPalette.border) { guideBackScreen = Screen.HOME; renderGuide() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        secRow.addView(makeBtn("☰ SCHEDE", GymPalette.surface, GymPalette.text, 11f, 10, 10, 6, GymPalette.border) { showWorkoutPickerOverlay() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        box.addView(secRow)
        setScreenContent(scroll)
    }

    // ==================== 1. LIST ====================
    private fun renderList() {
        currentScreen = Screen.LIST
        val (scroll, box) = scrollContainer(10, 10)
        val routine = activeRoutine()
        val ts = TimerStore.load(this)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        }
        topBar.addView(makeBtn("⌂", GymPalette.surface, GymPalette.text, 13f, 8, 6, 9, GymPalette.border) { renderHome() })
        topBar.addView(makeBtn("${routine.name} ▾", GymPalette.surface, GymPalette.accent, 11f, 8, 7, 8, GymPalette.border) { showWorkoutPickerOverlay() }.apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) }
        })
        box.addView(topBar)

        val missingTotal = routine.exercises.filter { !GymData.isCardio(it.icon) }.sumOf { max(0, it.sets - it.completedSets) }
        val doneCount = routine.exercises.count { it.completedSets >= it.sets }
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = pillBg(if (missingTotal == 0 && routine.exercises.isNotEmpty()) Color.parseColor("#1B331C") else GymPalette.surface, 8, if (missingTotal == 0) GymPalette.doneGreen else GymPalette.border, 1)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        banner.addView(TextView(this).apply {
            text = if (missingTotal > 0) "MANCANO $missingTotal SERIE ($doneCount/${routine.exercises.size} es.)" else "WORKOUT COMPLETATO ✓"
            setTextColor(if (missingTotal > 0) GymPalette.accent else GymPalette.doneGreen)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f); typeface = Typeface.DEFAULT_BOLD
        })
        box.addView(banner)

        val sorted = routine.exercises.sortedWith(compareBy<ExerciseItem> { it.completedSets >= it.sets }.thenByDescending { it.completedSets in 1 until it.sets })
        if (sorted.isEmpty()) {
            box.addView(TextView(this).apply { text = "Scheda vuota.\nAggiungi un macchinario!"; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(16)) })
        } else {
            for (ex in sorted) {
                val isDone = ex.completedSets >= ex.sets
                val inProg = ex.completedSets > 0 && !isDone
                val cardio = GymData.isCardio(ex.icon)
                val missing = max(0, ex.sets - ex.completedSets)
                val timerRunningHere = ts.exId == ex.id && ts.state == "running"

                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    alpha = if (isDone) 0.58f else 1f
                    background = pillBg(GymPalette.surface, 12, if (timerRunningHere || inProg) GymPalette.accent else if (isDone) GymPalette.doneGreen else GymPalette.border, if (timerRunningHere || inProg) 2 else 1)
                    setPadding(dp(8), dp(7), dp(8), dp(7))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) }
                    setOnClickListener { enterFocus(ex.id) }
                }
                val iconWrap = FrameLayout(this).apply { background = pillBg(GymPalette.deep, 8); setPadding(dp(3), dp(3), dp(3), dp(3)); layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(8) } }
                iconWrap.addView(MachineIconView(this, ex.icon)); card.addView(iconWrap)

                val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                info.addView(TextView(this).apply { text = ex.name; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                val meta = if (cardio) {
                    val m = ex.rest / 60; if (m > 0) "Cronometro • Target ${m}m" else "Cronometro libero"
                } else {
                    val wStr = if (ex.weight > 0) "${fmtWeight(ex.weight)}kg • " else ""
                    "$wStr${ex.reps}r • ${ex.completedSets}/${ex.sets}"
                }
                info.addView(TextView(this).apply { text = meta; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f) })
                card.addView(info)

                val badgeText: String; val badgeBg: Int; val badgeFg: Int
                when {
                    timerRunningHere -> { badgeText = "⏱"; badgeBg = GymPalette.accent; badgeFg = Color.parseColor("#1A1A1A") }
                    isDone -> { badgeText = "✓"; badgeBg = Color.parseColor("#1E3B1F"); badgeFg = GymPalette.doneGreen }
                    cardio -> { val m = ex.rest / 60; badgeText = if (m > 0) "${m}m" else "GO"; badgeBg = GymPalette.deep; badgeFg = GymPalette.accent }
                    missing == 1 && ex.sets > 1 -> { badgeText = "-1"; badgeBg = GymPalette.accent; badgeFg = Color.parseColor("#1A1A1A") }
                    else -> { badgeText = "-$missing"; badgeBg = GymPalette.deep; badgeFg = GymPalette.accent }
                }
                card.addView(TextView(this).apply {
                    text = badgeText; setTextColor(badgeFg); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.DEFAULT_BOLD; background = pillBg(badgeBg, 6); setPadding(dp(7), dp(3), dp(7), dp(3))
                })
                box.addView(card)
            }
        }

        val footer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) } }
        footer.addView(makeBtn("+ MACCHINARIO", GymPalette.accent, Color.parseColor("#1A1A1A"), 11f, 10, 9, 8) { openEditor(null, null) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        footer.addView(makeBtn("ⓘ GUIDA", GymPalette.surface, GymPalette.text, 11f, 10, 9, 8, GymPalette.border) { guideBackScreen = Screen.LIST; renderGuide() })
        box.addView(footer)

        val anyDone = routine.exercises.any { it.completedSets > 0 }
        box.addView(makeBtn(
            "↺ RIPRISTINA WORKOUT",
            GymPalette.surface,
            if (anyDone) GymPalette.accent else GymPalette.muted,
            11f, 10, 9, 8,
            if (anyDone) GymPalette.accent else GymPalette.border
        ) {
            if (anyDone) showResetConfirmOverlay() else showToastMsg("Workout già pronto da zero!")
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) } })

        setScreenContent(scroll)
    }

    private fun showResetConfirmOverlay() {
        val overlay = makeOverlayBox("RIPRISTINA WORKOUT")
        overlay.second.addView(TextView(this).apply { text = "Vuoi azzerare tutte le serie completate di questa scheda?"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(12)) })
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(makeBtn("SÌ, AZZERA", GymPalette.accent, Color.parseColor("#1A1A1A"), 11f, 8, 9, 8) {
            stopAndClearTimer(); activeRoutine().exercises.forEach { it.completedSets = 0 }
            saveData(); rootContainer.removeView(overlay.first); renderList(); showToastMsg("Workout ripristinato!")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        btns.addView(makeBtn("ANNULLA", GymPalette.surface, GymPalette.text, 11f, 8, 9, 8, GymPalette.border) { rootContainer.removeView(overlay.first) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        overlay.second.addView(btns)
        rootContainer.addView(overlay.first)
    }

    // ==================== 2. FOCUS ====================
    private fun enterFocus(exId: String) {
        val ex = activeRoutine().exercises.find { it.id == exId } ?: return
        val ts = TimerStore.load(this)
        val cardio = GymData.isCardio(ex.icon)
        if (ts.exId != exId || ts.state == "idle") {
            if (ts.exId.isNotEmpty() && ts.exId != exId) { TimerStore.cancelAlarm(this); TimerStore.stopFgService(this) }
            TimerStore.save(this, TimerStore.State(
                exId = ex.id, exName = ex.name, mode = if (cardio) "cardio" else "rest",
                state = "idle", totalMs = ex.rest * 1000L, pausedMs = if (cardio) 0L else ex.rest * 1000L
            ))
        }
        currentExerciseId = exId
        renderFocus()
    }

    private fun renderFocus() {
        currentScreen = Screen.FOCUS
        val ex = activeRoutine().exercises.find { it.id == currentExerciseId } ?: return
        val cardio = GymData.isCardio(ex.icon)
        var ts = TimerStore.load(this)
        if (ts.exId != ex.id) {
            ts = TimerStore.State(exId = ex.id, exName = ex.name, mode = if (cardio) "cardio" else "rest", state = "idle", totalMs = ex.rest * 1000L, pausedMs = if (cardio) 0L else ex.rest * 1000L)
            TimerStore.save(this, ts)
        }

        val ringFrame = SquareRingFrame(this).apply { setBackgroundColor(GymPalette.bg); layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        focusRingRef = ringFrame

        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(12), dp(9), dp(12), dp(9)); layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }

        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topRow.addView(makeBtn("⇄ CAMBIA", GymPalette.surface, GymPalette.text, 10f, 8, 4, 8, GymPalette.border) { currentExerciseId = null; renderList() })
        topRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        topRow.addView(makeBtn("ⓘ", GymPalette.surface, GymPalette.text, 11f, 8, 4, 8, GymPalette.border) {
            guideOpenedFromFocus = true; activeGuideSpec = GymData.specFor(ex.icon); renderGuideDetail()
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(4) } })
        topRow.addView(makeBtn("✎", GymPalette.surface, GymPalette.text, 11f, 8, 4, 8, GymPalette.border) { openEditor(ex.id, null) })
        inner.addView(topRow)

        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, dp(2)) }
        titleRow.addView(MachineIconView(this, ex.icon).apply { layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(5) } })
        titleRow.addView(TextView(this).apply { text = ex.name.uppercase(); setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        inner.addView(titleRow)

        val now = System.currentTimeMillis()
        if (cardio) {
            val targetMin = ex.rest / 60
            inner.addView(makeBtn(if (targetMin > 0) "OBIETTIVO: $targetMin MIN ✎" else "CRONOMETRO LIBERO ✎", GymPalette.surface, GymPalette.accent, 10.5f, 8, 4, 10, GymPalette.border) { showQuickCardioMinOverlay(ex) }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3); bottomMargin = dp(4) }
            })
            val elapsed = when (ts.state) { "running" -> max(0L, ts.pausedMs + (now - ts.startWallMs)); "paused" -> ts.pausedMs; else -> 0L }
            val timerTv = TextView(this).apply { text = fmtTime(elapsed, ceilMode = false); setTextColor(if (ts.alertFired) GymPalette.accent else GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f); typeface = Typeface.DEFAULT_BOLD; fontFeatureSettings = "tnum"; gravity = Gravity.CENTER }
            focusTimerTv = timerTv; inner.addView(timerTv)

            val stText = when {
                ts.state == "running" && ts.alertFired -> "OBIETTIVO RAGGIUNTO! (CONTINUA O FERMA)"
                ts.state == "running" -> if (targetMin > 0) "CRONOMETRO IN CORSO (TARGET ${targetMin}m)" else "CRONOMETRO IN CORSO"
                ts.state == "paused" -> "CRONOMETRO IN PAUSA"
                ex.completedSets >= ex.sets -> "CARDIO COMPLETATO ✓"
                else -> "PREMI AVVIA PER INIZIARE"
            }
            val statusTv = TextView(this).apply { text = stText; setTextColor(if (ts.state == "running" || ts.alertFired) GymPalette.accent else GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(4)) }
            focusStatusTv = statusTv; inner.addView(statusTv)

            ringFrame.setProgress(if (ts.totalMs > 0) min(1f, elapsed.toFloat() / ts.totalMs) else 1f)
            inner.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })

            val mainLbl = when (ts.state) { "running" -> "PAUSA"; "paused" -> "RIPRENDI"; else -> "▶ AVVIA CRONOMETRO" }
            inner.addView(makeBtn(mainLbl, if (ts.state == "running") GymPalette.surface2 else GymPalette.accent, if (ts.state == "running") GymPalette.text else Color.parseColor("#1A1A1A"), 11f, 10, 10, 8) { handleCardioAction(ex) }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) }
            })
            val subRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            if (ts.state == "running" || ts.state == "paused") {
                subRow.addView(makeBtn("AZZERA", Color.TRANSPARENT, GymPalette.muted, 10f, 7, 4, 8, GymPalette.border) { stopAndClearTimer(ex); renderFocus() }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } })
            }
            subRow.addView(makeBtn("✓ FINE CARDIO", Color.TRANSPARENT, GymPalette.accent, 10f, 7, 4, 8, GymPalette.accent) {
                stopAndClearTimer(); ex.completedSets = ex.sets; saveData(); showToastMsg("${ex.name} ✓ Completato!"); currentExerciseId = null; renderList()
            })
            inner.addView(subRow)
        } else {
            val pillsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(3)) }
            pillsRow.addView(makeBtn("${fmtWeight(ex.weight)} kg ✎", GymPalette.surface, GymPalette.accent, 11f, 8, 4, 8, GymPalette.border) { showQuickWeightOverlay(ex) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } })
            pillsRow.addView(makeBtn("${ex.reps} rep ✎", GymPalette.surface, GymPalette.text, 11f, 8, 4, 8, GymPalette.border) { showQuickRepsOverlay(ex) })
            inner.addView(pillsRow)

            val setsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(2)) }
            for (i in 1..ex.sets) {
                val isDone = i <= ex.completedSets; val isNext = i == ex.completedSets + 1
                setsRow.addView(TextView(this).apply {
                    text = if (isDone) "✓" else "$i"
                    setTextColor(if (isDone) Color.WHITE else if (isNext) Color.parseColor("#1A1A1A") else GymPalette.muted)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    background = pillBg(if (isDone) GymPalette.doneGreen else if (isNext) GymPalette.accent else GymPalette.surface, 7, if (isDone) GymPalette.doneGreen else if (isNext) GymPalette.accent else Color.parseColor("#444444"), if (isDone || isNext) 2 else 1)
                    layoutParams = LinearLayout.LayoutParams(dp(25), dp(25)).apply { leftMargin = dp(2); rightMargin = dp(2) }
                    setOnClickListener { ex.completedSets = if (i <= ex.completedSets) i - 1 else i; saveData(); renderFocus() }
                })
            }
            inner.addView(setsRow)

            val missing = max(0, ex.sets - ex.completedSets)
            val missingMsg = when { missing == 0 -> "TUTTE LE SERIE COMPLETATE ✓"; missing == 1 && ex.sets > 1 -> "MANCA 1 SERIE (ULTIMA!)"; else -> "MANCANO $missing SERIE" }
            inner.addView(TextView(this).apply {
                text = missingMsg; setTextColor(if (missing == 0) GymPalette.doneGreen else GymPalette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f); typeface = Typeface.DEFAULT_BOLD
                background = pillBg(if (missing == 0) Color.parseColor("#1B331C") else Color.parseColor("#2E2810"), 6); setPadding(dp(8), dp(2), dp(8), dp(2))
            })

            val rem = when (ts.state) { "running" -> max(0L, ts.endWallMs - now); "paused" -> ts.pausedMs; "finished" -> 0L; else -> ts.totalMs }
            val timerTv = TextView(this).apply { text = fmtTime(rem, ceilMode = true); setTextColor(if (ts.state == "finished") GymPalette.accent else GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 35f); typeface = Typeface.DEFAULT_BOLD; fontFeatureSettings = "tnum"; gravity = Gravity.CENTER }
            focusTimerTv = timerTv; inner.addView(timerTv)

            val nextSetNum = ex.completedSets + 1; val isLastPending = ex.completedSets == ex.sets - 1
            val statusText = when (ts.state) {
                "running" -> "RECUPERO IN CORSO"
                "paused" -> "IN PAUSA"
                "finished" -> if (isLastPending) "TEMPO SCADUTO • FAI L'ULTIMA (${ex.sets}ª)!" else "TEMPO SCADUTO • FAI LA ${nextSetNum}ª SERIE!"
                else -> when { ex.completedSets >= ex.sets -> "MACCHINARIO COMPLETATO ✓"; isLastPending && ex.sets > 1 -> "ULTIMA SERIE (${ex.sets}/${ex.sets})"; else -> "FAI LA ${nextSetNum}ª SERIE" }
            }
            val statusTv = TextView(this).apply { text = statusText; setTextColor(if (ts.state == "running" || ts.state == "finished") GymPalette.accent else GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(3)) }
            focusStatusTv = statusTv; inner.addView(statusTv)

            ringFrame.setProgress(if (ts.state == "finished") 0f else if (ts.totalMs > 0) rem.toFloat() / ts.totalMs else 1f)
            inner.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) })

            val mainBtnText: String; var mainBg = GymPalette.accent; var mainFg = Color.parseColor("#1A1A1A")
            when (ts.state) {
                "running" -> { mainBtnText = "PAUSA"; mainBg = GymPalette.surface2; mainFg = GymPalette.text }
                "paused" -> mainBtnText = "RIPRENDI"
                "finished" -> mainBtnText = "OK • VAI ALLA ${nextSetNum}ª SERIE"
                else -> mainBtnText = when { ex.completedSets >= ex.sets -> "✓ PROSSIMO MACCHINARIO"; isLastPending && ex.sets > 1 -> "✓ COMPLETA ${ex.sets}ª & FINE"; ex.sets == 1 -> "✓ COMPLETA MACCHINARIO"; else -> "FINE ${nextSetNum}ª • RECUPERO (${ex.rest}s)" }
            }
            inner.addView(makeBtn(mainBtnText, mainBg, mainFg, 11f, 10, 9, 8) { handleRestFocusAction(ex) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) } })

            val subRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            if (ts.state == "running" || ts.state == "paused") {
                subRow.addView(makeBtn("SALTA", Color.TRANSPARENT, GymPalette.muted, 10f, 7, 4, 8, GymPalette.border) { stopAndClearTimer(ex); renderFocus() }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } })
            } else if (ts.state == "finished") {
                subRow.addView(makeBtn("GIÀ FATTA → RECUPERO", Color.TRANSPARENT, GymPalette.muted, 9.5f, 7, 4, 8, GymPalette.border) {
                    if (ex.completedSets == ex.sets - 1) { ex.completedSets = ex.sets; saveData(); stopAndClearTimer(); showToastMsg("${ex.name} ✓ Completato!"); currentExerciseId = null; renderList() }
                    else if (ex.completedSets < ex.sets) { ex.completedSets += 1; saveData(); startRestTimer(ex) }
                }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } })
            } else if (ex.completedSets >= ex.sets - 1 || ex.sets == 1) {
                subRow.addView(makeBtn("SOLO TIMER", Color.TRANSPARENT, GymPalette.muted, 10f, 7, 4, 8, GymPalette.border) { startRestTimer(ex) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) } })
            }
            subRow.addView(makeBtn("↩ ANNULLA", Color.TRANSPARENT, GymPalette.muted, 10f, 7, 4, 8, GymPalette.border) {
                stopAndClearTimer(ex); if (ex.completedSets > 0) { ex.completedSets -= 1; saveData() }; renderFocus()
            })
            inner.addView(subRow)
        }
        ringFrame.addView(inner)
        setScreenContent(ringFrame)
    }

    private fun handleRestFocusAction(ex: ExerciseItem) {
        val ts = TimerStore.load(this); val now = System.currentTimeMillis()
        when (ts.state) {
            "running" -> { ts.pausedMs = max(0L, ts.endWallMs - now); ts.state = "paused"; TimerStore.save(this, ts); TimerStore.cancelAlarm(this); TimerStore.stopFgService(this); renderFocus() }
            "paused" -> { ts.endWallMs = now + ts.pausedMs; ts.state = "running"; ts.alertFired = false; TimerStore.save(this, ts); TimerStore.scheduleAlarm(this, ts.endWallMs); TimerStore.startFgService(this, "${ex.name} • Recupero"); renderFocus() }
            "finished" -> { ts.state = "idle"; ts.pausedMs = ex.rest * 1000L; ts.totalMs = ex.rest * 1000L; ts.alertFired = false; TimerStore.save(this, ts); renderFocus() }
            else -> {
                if (ex.completedSets == ex.sets - 1 && ex.sets > 1) { ex.completedSets = ex.sets; saveData(); stopAndClearTimer(); showToastMsg("${ex.name} ✓ Completato!"); currentExerciseId = null; renderList(); return }
                if (ex.completedSets >= ex.sets) { stopAndClearTimer(); currentExerciseId = null; renderList(); return }
                ex.completedSets += 1; saveData(); startRestTimer(ex)
            }
        }
    }

    private fun startRestTimer(ex: ExerciseItem) {
        val now = System.currentTimeMillis(); val total = ex.rest * 1000L
        val s = TimerStore.State(exId = ex.id, exName = ex.name, mode = "rest", state = "running", totalMs = total, endWallMs = now + total, pausedMs = total, alertFired = false)
        TimerStore.save(this, s); TimerStore.scheduleAlarm(this, s.endWallMs); TimerStore.startFgService(this, "${ex.name} • Recupero ${ex.rest}s"); renderFocus()
    }

    private fun handleCardioAction(ex: ExerciseItem) {
        val ts = TimerStore.load(this); val now = System.currentTimeMillis()
        when (ts.state) {
            "running" -> { ts.pausedMs = max(0L, ts.pausedMs + (now - ts.startWallMs)); ts.state = "paused"; TimerStore.save(this, ts); TimerStore.cancelAlarm(this); TimerStore.stopFgService(this); renderFocus() }
            "paused" -> {
                ts.startWallMs = now; ts.state = "running"; TimerStore.save(this, ts)
                if (ts.totalMs > 0L && ts.pausedMs < ts.totalMs && !ts.alertFired) TimerStore.scheduleAlarm(this, now + (ts.totalMs - ts.pausedMs))
                TimerStore.startFgService(this, "${ex.name} • Cronometro attivo"); renderFocus()
            }
            else -> {
                val targetMs = ex.rest * 1000L
                val s = TimerStore.State(exId = ex.id, exName = ex.name, mode = "cardio", state = "running", totalMs = targetMs, startWallMs = now, pausedMs = 0L, alertFired = false)
                TimerStore.save(this, s)
                if (targetMs > 0L) TimerStore.scheduleAlarm(this, now + targetMs)
                TimerStore.startFgService(this, "${ex.name} • Cronometro attivo"); renderFocus()
            }
        }
    }

    private fun stopAndClearTimer(ex: ExerciseItem? = null) {
        TimerStore.cancelAlarm(this); TimerStore.stopFgService(this)
        if (ex != null) {
            val cardio = GymData.isCardio(ex.icon)
            TimerStore.save(this, TimerStore.State(exId = ex.id, exName = ex.name, mode = if (cardio) "cardio" else "rest", state = "idle", totalMs = ex.rest * 1000L, pausedMs = if (cardio) 0L else ex.rest * 1000L))
        } else TimerStore.clear(this)
    }

    // ==================== 3. EDITOR ====================
    private fun openEditor(exId: String?, prefill: MachineSpec?) {
        editingExerciseId = exId
        val existing = if (exId != null) activeRoutine().exercises.find { it.id == exId } else null
        when {
            existing != null -> { edIcon = existing.icon; edName = existing.name; edWeight = existing.weight; edSets = existing.sets; edReps = existing.reps; edRest = existing.rest }
            prefill != null -> { edIcon = prefill.id; edName = prefill.name; edWeight = prefill.defWeight; edSets = prefill.defSets; edReps = prefill.defReps; edRest = prefill.defRest }
            else -> { edIcon = "chest"; edName = ""; edWeight = 30.0; edSets = 4; edReps = 10; edRest = 60 }
        }
        renderEditor()
    }

    private fun renderEditor() {
        currentScreen = Screen.EDITOR
        val (scroll, box) = scrollContainer(10, 10)
        val cardio = GymData.isCardio(edIcon)

        val topBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        topBar.addView(makeBtn("←", GymPalette.surface, GymPalette.text, 13f, 8, 5, 9, GymPalette.border) {
            val cur = currentExerciseId; if (cur != null && editingExerciseId == cur) enterFocus(cur) else renderList()
        })
        topBar.addView(TextView(this).apply { text = if (editingExerciseId != null) "MODIFICA" else "NUOVO ESERCIZIO"; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(28), 1) })
        box.addView(topBar)

        val nameInput = EditText(this).apply {
            setText(edName); hint = "Nome macchinario"; setTextColor(GymPalette.text); setHintTextColor(GymPalette.muted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD
            background = pillBg(GymPalette.surface, 10, GymPalette.border, 1); setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }

        for (cat in GymData.categories) {
            val divRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(6)) }
            divRow.addView(TextView(this).apply { text = cat.uppercase(); setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD })
            divRow.addView(View(this).apply { setBackgroundColor(GymPalette.border); layoutParams = LinearLayout.LayoutParams(0, dp(1), 1f).apply { leftMargin = dp(6) } })
            box.addView(divRow)

            val items = GymData.catalog.filter { it.cat == cat }
            var rowLayout: LinearLayout? = null
            items.forEachIndexed { idx, spec ->
                if (idx % 3 == 0) {
                    rowLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
                    box.addView(rowLayout)
                }
                val selected = edIcon == spec.id
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = pillBg(if (selected) Color.parseColor("#332E14") else GymPalette.surface, 10, if (selected) GymPalette.accent else GymPalette.border, if (selected) 2 else 1)
                    setPadding(dp(4), dp(6), dp(4), dp(5))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx % 3 < 2) rightMargin = dp(5) }
                    setOnClickListener {
                        val wasCardio = GymData.isCardio(edIcon); val nowCardio = GymData.isCardio(spec.id)
                        edIcon = spec.id
                        val curText = nameInput.text.toString().trim()
                        val isCat = GymData.catalog.any { it.name.equals(curText, ignoreCase = true) }
                        edName = if (curText.isEmpty() || isCat) spec.name else curText
                        if (nowCardio && !wasCardio) { edRest = spec.defRest; edSets = 1; edReps = 1; edWeight = 0.0 }
                        else if (!nowCardio && wasCardio) { edRest = 60; edSets = 4; edReps = 10; edWeight = 30.0 }
                        renderEditor()
                    }
                }
                cell.addView(MachineIconView(this, spec.id).apply { layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)) })
                cell.addView(TextView(this).apply { text = spec.shortName; setTextColor(if (selected) GymPalette.accent else GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0) })
                rowLayout?.addView(cell)
            }
            val rem = items.size % 3
            if (rem != 0) for (k in 0 until (3 - rem)) rowLayout?.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply { if (k < 3 - rem - 1) rightMargin = dp(5) } })
        }

        box.addView(TextView(this).apply { text = "NOME ESERCIZIO"; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(4), 0, dp(3)) })
        box.addView(nameInput)

        if (cardio) {
            var mins = max(0, edRest / 60)
            val mLabel = TextView(this).apply { text = if (mins > 0) "Target: $mins min" else "Libero (no target)"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(6)) }
            val mCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.surface, 10, GymPalette.border, 1); setPadding(dp(8), dp(6), dp(8), dp(8)); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } }
            mCard.addView(TextView(this).apply { text = "AVVISO CRONOMETRO (0 = LIBERO)"; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
            mCard.addView(mLabel)
            val mRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(-5, -1, 1, 5).forEachIndexed { idx, d ->
                mRow.addView(makeBtn(if (d > 0) "+${d}m" else "${d}m", GymPalette.deep, if (d > 0) GymPalette.accent else GymPalette.text, 11f, 7, 6, 4, GymPalette.border) {
                    mins = min(120, max(0, mins + d)); edRest = mins * 60; mLabel.text = if (mins > 0) "Target: $mins min" else "Libero (no target)"
                }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 3) rightMargin = dp(4) } })
            }
            mCard.addView(mRow); box.addView(mCard)
        } else {
            val wLabel = TextView(this).apply { text = "${fmtWeight(edWeight)} kg"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(6)) }
            val wCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.surface, 10, GymPalette.border, 1); setPadding(dp(8), dp(6), dp(8), dp(8)); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) } }
            wCard.addView(wLabel)
            val wRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            listOf(-5.0, -2.5, 2.5, 5.0).forEachIndexed { idx, d ->
                wRow.addView(makeBtn(if (d > 0) "+${fmtWeight(d)}" else fmtWeight(d), GymPalette.deep, if (d > 0) GymPalette.accent else GymPalette.text, 11f, 7, 6, 4, GymPalette.border) {
                    edWeight = max(0.0, ((edWeight + d) * 10).roundToInt() / 10.0); wLabel.text = "${fmtWeight(edWeight)} kg"
                }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 3) rightMargin = dp(4) } })
            }
            wCard.addView(wRow); box.addView(wCard)

            val srRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) } }
            srRow.addView(makeStepper("SERIE", { "$edSets" }) { d -> edSets = min(10, max(1, edSets + d)) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
            srRow.addView(makeStepper("RIPETIZIONI", { "$edReps" }) { d -> edReps = min(99, max(1, edReps + d)) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
            box.addView(srRow)

            box.addView(makeStepper("RECUPERO (SEC)", { "${edRest}s" }) { d -> edRest = min(300, max(15, edRest + d * 15)) }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } })
        }

        val actRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actRow.addView(makeBtn("SALVA", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 10, 10, 10) {
            val finalName = nameInput.text.toString().trim().ifEmpty { GymData.specFor(edIcon).name }
            val routine = activeRoutine(); val finalSets = if (GymData.isCardio(edIcon)) 1 else edSets
            if (editingExerciseId != null) {
                val ex = routine.exercises.find { it.id == editingExerciseId }
                if (ex != null) {
                    ex.icon = edIcon; ex.name = finalName; ex.weight = edWeight; ex.sets = finalSets; ex.reps = edReps; ex.rest = edRest
                    if (ex.completedSets > ex.sets) ex.completedSets = ex.sets
                    stopAndClearTimer(ex)
                }
            } else {
                routine.exercises.add(ExerciseItem("e${System.currentTimeMillis()}", edIcon, finalName, edWeight, finalSets, edReps, edRest, 0))
            }
            saveData(); showToastMsg("Salvato!")
            val cur = currentExerciseId
            if (cur != null && editingExerciseId == cur) enterFocus(cur) else renderList()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        if (editingExerciseId != null) {
            actRow.addView(makeBtn("ELIMINA", GymPalette.surface, GymPalette.danger, 11f, 10, 10, 10, GymPalette.danger) {
                activeRoutine().exercises.removeAll { it.id == editingExerciseId }
                if (currentExerciseId == editingExerciseId) { stopAndClearTimer(); currentExerciseId = null }
                saveData(); renderList(); showToastMsg("Rimosso")
            }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) } })
        }
        box.addView(actRow)
        setScreenContent(scroll)
    }

    private fun makeStepper(title: String, valProvider: () -> String, onChange: (Int) -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.surface, 10, GymPalette.border, 1); setPadding(dp(6), dp(5), dp(6), dp(6)) }
        wrap.addView(TextView(this).apply { text = title; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, 0) }
        val valTv = TextView(this).apply { text = valProvider(); setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        row.addView(makeBtn("-", GymPalette.deep, GymPalette.accent, 14f, 7, 3, 9) { onChange(-1); valTv.text = valProvider() })
        row.addView(valTv)
        row.addView(makeBtn("+", GymPalette.deep, GymPalette.accent, 14f, 7, 3, 9) { onChange(1); valTv.text = valProvider() })
        wrap.addView(row); return wrap
    }

    // ==================== 4. GUIDA (TESTI INVARIATI) ====================
    private fun renderGuide() {
        currentScreen = Screen.GUIDE
        val (scroll, box) = scrollContainer(10, 10)
        val topBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        topBar.addView(makeBtn("←", GymPalette.surface, GymPalette.text, 13f, 8, 5, 9, GymPalette.border) { if (guideBackScreen == Screen.LIST) renderList() else renderHome() })
        topBar.addView(TextView(this).apply { text = "GUIDA MACCHINARI"; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(28), 1) })
        box.addView(topBar)

        val filterList = listOf("Tutti" to "Tutti", "Schiena e spalle" to "Schiena", "Petto e braccia" to "Petto/Br.", "Gambe e glutei" to "Gambe", "Addome e core" to "Core", "Cardio & Corpo libero" to "Cardio/Lib.")
        for (rowIdx in 0..1) {
            val fRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(5) } }
            for (colIdx in 0..2) {
                val (catId, lbl) = filterList[rowIdx * 3 + colIdx]; val active = guideFilterCat == catId
                fRow.addView(makeBtn(lbl, if (active) GymPalette.accent else GymPalette.surface, if (active) Color.parseColor("#1A1A1A") else GymPalette.text, 10f, 8, 5, 4, if (active) GymPalette.accent else GymPalette.border) {
                    guideFilterCat = catId; renderGuide()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (colIdx < 2) rightMargin = dp(4) } })
            }
            box.addView(fRow)
        }

        val items = if (guideFilterCat == "Tutti") GymData.catalog else GymData.catalog.filter { it.cat == guideFilterCat }
        for (spec in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = pillBg(GymPalette.surface, 12, GymPalette.border, 1); setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
                setOnClickListener { guideOpenedFromFocus = false; activeGuideSpec = spec; renderGuideDetail() }
            }
            val iconWrap = FrameLayout(this).apply { background = pillBg(GymPalette.deep, 8); setPadding(dp(3), dp(3), dp(3), dp(3)); layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(8) } }
            iconWrap.addView(MachineIconView(this, spec.id)); card.addView(iconWrap)
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            info.addView(TextView(this).apply { text = spec.name; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); typeface = Typeface.DEFAULT_BOLD })
            info.addView(TextView(this).apply { text = spec.cat; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f) })
            card.addView(info)
            card.addView(TextView(this).apply { text = "›"; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Typeface.DEFAULT_BOLD })
            box.addView(card)
        }
        setScreenContent(scroll)
    }

    private fun renderGuideDetail() {
        currentScreen = Screen.GUIDE_DETAIL
        val (scroll, box) = scrollContainer(10, 10); val spec = activeGuideSpec

        val topBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(6)) }
        topBar.addView(makeBtn("←", GymPalette.surface, GymPalette.text, 13f, 8, 5, 9, GymPalette.border) {
            val cur = currentExerciseId; if (guideOpenedFromFocus && cur != null) renderFocus() else renderGuide()
        })
        topBar.addView(TextView(this).apply { text = spec.cat.uppercase(); setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(28), 1) })
        box.addView(topBar)

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        head.addView(MachineIconView(this, spec.id).apply { layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(8) } })
        head.addView(TextView(this).apply { text = spec.name.uppercase(); setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Typeface.DEFAULT_BOLD })
        box.addView(head)

        val diagBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.deep, 12, GymPalette.border, 1); setPadding(dp(6), dp(6), dp(6), dp(6)); layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) } }
        diagBox.addView(PostureDiagramView(this, spec.id).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(86)) })
        diagBox.addView(TextView(this).apply { text = "● Bianco: Postura    ● Giallo: Presa & Movimento"; setTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f); gravity = Gravity.CENTER })
        box.addView(diagBox)

        box.addView(makeInfoCard("A COSA SERVE", spec.target))
        box.addView(makeInfoCard("POSIZIONE, PRESA & MOVIMENTO", spec.tips))
        if (!guideOpenedFromFocus) {
            box.addView(makeBtn("+ AGGIUNGI ALLA SCHEDA", GymPalette.accent, Color.parseColor("#1A1A1A"), 11f, 10, 10, 8) {
                currentExerciseId = null; openEditor(null, spec)
            }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) } })
        }
        setScreenContent(scroll)
    }

    private fun makeInfoCard(title: String, body: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = pillBg(GymPalette.surface, 10, GymPalette.border, 1); setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) }
            addView(TextView(context).apply { text = title; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f); typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(3)) })
            addView(TextView(context).apply { text = body; setTextColor(Color.parseColor("#EAEAEA")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f) })
        }
    }

    // ==================== OVERLAYS ====================
    private fun showQuickCardioMinOverlay(ex: ExerciseItem) {
        val overlay = makeOverlayBox("OBIETTIVO CRONOMETRO")
        var mins = max(0, ex.rest / 60)
        val valTv = TextView(this).apply { text = if (mins > 0) "$mins min" else "Libero"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(10)) }
        overlay.second.addView(valTv)

        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
        r1.addView(makeBtn("-5 min", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { mins = max(0, mins - 5); ex.rest = mins * 60; saveData(); valTv.text = if (mins > 0) "$mins min" else "Libero" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r1.addView(makeBtn("+5 min", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { mins = min(120, mins + 5); ex.rest = mins * 60; saveData(); valTv.text = if (mins > 0) "$mins min" else "Libero" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } }
        r2.addView(makeBtn("-1 min", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { mins = max(0, mins - 1); ex.rest = mins * 60; saveData(); valTv.text = if (mins > 0) "$mins min" else "Libero" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r2.addView(makeBtn("+1 min", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { mins = min(120, mins + 1); ex.rest = mins * 60; saveData(); valTv.text = if (mins > 0) "$mins min" else "Libero" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        overlay.second.addView(r1); overlay.second.addView(r2)
        overlay.second.addView(makeBtn("FATTO", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 10, 9, 18) {
            val ts = TimerStore.load(this)
            if (ts.exId == ex.id) {
                ts.totalMs = ex.rest * 1000L; ts.alertFired = false; TimerStore.save(this, ts)
                if (ts.state == "running" && ts.totalMs > 0L) {
                    val elapsed = ts.pausedMs + (System.currentTimeMillis() - ts.startWallMs)
                    if (elapsed < ts.totalMs) TimerStore.scheduleAlarm(this, System.currentTimeMillis() + (ts.totalMs - elapsed))
                    else TimerStore.cancelAlarm(this)
                } else if (ts.totalMs == 0L) TimerStore.cancelAlarm(this)
            }
            rootContainer.removeView(overlay.first); renderFocus()
        })
        rootContainer.addView(overlay.first)
    }

    private fun showQuickWeightOverlay(ex: ExerciseItem) {
        val overlay = makeOverlayBox("MODIFICA CARICO")
        val valTv = TextView(this).apply { text = "${fmtWeight(ex.weight)} kg"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(10)) }
        overlay.second.addView(valTv)

        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
        r1.addView(makeBtn("-5 kg", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { ex.weight = max(0.0, ((ex.weight - 5.0) * 10).roundToInt() / 10.0); saveData(); valTv.text = "${fmtWeight(ex.weight)} kg" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r1.addView(makeBtn("+5 kg", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { ex.weight = ((ex.weight + 5.0) * 10).roundToInt() / 10.0; saveData(); valTv.text = "${fmtWeight(ex.weight)} kg" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } }
        r2.addView(makeBtn("-2.5 kg", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { ex.weight = max(0.0, ((ex.weight - 2.5) * 10).roundToInt() / 10.0); saveData(); valTv.text = "${fmtWeight(ex.weight)} kg" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r2.addView(makeBtn("+2.5 kg", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { ex.weight = ((ex.weight + 2.5) * 10).roundToInt() / 10.0; saveData(); valTv.text = "${fmtWeight(ex.weight)} kg" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        overlay.second.addView(r1); overlay.second.addView(r2)
        overlay.second.addView(makeBtn("FATTO", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 10, 9, 18) { rootContainer.removeView(overlay.first); renderFocus() })
        rootContainer.addView(overlay.first)
    }

    private fun showQuickRepsOverlay(ex: ExerciseItem) {
        val overlay = makeOverlayBox("MODIFICA RIPETIZIONI")
        val valTv = TextView(this).apply { text = "${ex.reps} rep"; setTextColor(GymPalette.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(10)) }
        overlay.second.addView(valTv)

        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
        r1.addView(makeBtn("-2 rep", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { ex.reps = max(1, ex.reps - 2); saveData(); valTv.text = "${ex.reps} rep" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r1.addView(makeBtn("+2 rep", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { ex.reps = min(99, ex.reps + 2); saveData(); valTv.text = "${ex.reps} rep" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } }
        r2.addView(makeBtn("-1 rep", GymPalette.surface, GymPalette.text, 12f, 8, 9, 4, GymPalette.border) { ex.reps = max(1, ex.reps - 1); saveData(); valTv.text = "${ex.reps} rep" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        r2.addView(makeBtn("+1 rep", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 8, 9, 4) { ex.reps = min(99, ex.reps + 1); saveData(); valTv.text = "${ex.reps} rep" }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        overlay.second.addView(r1); overlay.second.addView(r2)
        overlay.second.addView(makeBtn("FATTO", GymPalette.accent, Color.parseColor("#1A1A1A"), 12f, 10, 9, 18) { rootContainer.removeView(overlay.first); renderFocus() })
        rootContainer.addView(overlay.first)
    }

    private fun showWorkoutPickerOverlay() {
        val overlay = makeOverlayBox("LE TUE SCHEDE")
        for (w in routines) {
            val active = w.id == activeRoutineId
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) } }
            row.addView(makeBtn("${w.name} (${w.exercises.size})", if (active) GymPalette.accent else GymPalette.surface, if (active) Color.parseColor("#1A1A1A") else GymPalette.text, 11f, 8, 8, 8, if (active) GymPalette.accent else GymPalette.border) {
                activeRoutineId = w.id; saveData(); rootContainer.removeView(overlay.first)
                if (currentScreen == Screen.LIST) renderList() else renderHome()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
            if (routines.size > 1) {
                row.addView(makeBtn("✕", GymPalette.surface, GymPalette.danger, 11f, 8, 8, 9, GymPalette.danger) {
                    routines.removeAll { it.id == w.id }; if (activeRoutineId == w.id) activeRoutineId = routines[0].id
                    saveData(); rootContainer.removeView(overlay.first); showWorkoutPickerOverlay()
                }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(5) } })
            }
            overlay.second.addView(row)
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) } }
        btnRow.addView(makeBtn("+ NUOVA", GymPalette.accent, Color.parseColor("#1A1A1A"), 11f, 8, 8, 8) { rootContainer.removeView(overlay.first); showNewWorkoutOverlay() }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        btnRow.addView(makeBtn("CHIUDI", GymPalette.surface, GymPalette.text, 11f, 8, 8, 8, GymPalette.border) { rootContainer.removeView(overlay.first) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        overlay.second.addView(btnRow)
        rootContainer.addView(overlay.first)
    }

    private fun showNewWorkoutOverlay() {
        val overlay = makeOverlayBox("NUOVA SCHEDA")
        val input = EditText(this).apply {
            hint = "Es. Gambe & Glutei"; setTextColor(GymPalette.text); setHintTextColor(GymPalette.muted); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; background = pillBg(GymPalette.surface, 8, GymPalette.border, 1); setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
        }
        overlay.second.addView(input)

        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) } }
        listOf("Upper", "Gambe", "Full Body").forEachIndexed { idx, txt ->
            chips.addView(makeBtn(txt, GymPalette.surface, GymPalette.muted, 10f, 7, 5, 4, GymPalette.border) { input.setText(txt) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (idx < 2) rightMargin = dp(4) } })
        }
        overlay.second.addView(chips)

        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btns.addView(makeBtn("CREA", GymPalette.accent, Color.parseColor("#1A1A1A"), 11f, 8, 8, 8) {
            val name = input.text.toString().trim().ifEmpty { "Scheda ${routines.size + 1}" }
            val nw = WorkoutRoutine("w${System.currentTimeMillis()}", name, mutableListOf())
            routines.add(nw); activeRoutineId = nw.id; saveData(); rootContainer.removeView(overlay.first); renderList(); showToastMsg("Creata: $name")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) } })
        btns.addView(makeBtn("ANNULLA", GymPalette.surface, GymPalette.text, 11f, 8, 8, 8, GymPalette.border) { rootContainer.removeView(overlay.first) }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        overlay.second.addView(btns)
        rootContainer.addView(overlay.first)
    }

    private fun makeOverlayBox(title: String): Pair<ScrollView, LinearLayout> {
        val backdrop = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F0101010")); isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(14), dp(14), dp(14), dp(14)) }
        box.addView(TextView(this).apply { text = title; setTextColor(GymPalette.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(8)) })
        backdrop.addView(box)
        return backdrop to box
    }
}
