package com.gymwatch.app

import android.content.Context
import android.graphics.Color
import kotlin.math.roundToInt

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

object GymPalette {
    val bg = Color.parseColor("#1A1A1A")
    val deep = Color.parseColor("#111111")
    val surface = Color.parseColor("#252525")
    val surface2 = Color.parseColor("#323232")
    val border = Color.parseColor("#3B3B3B")
    val accent = Color.parseColor("#FFCC00")
    val doneGreen = Color.parseColor("#4CAF50")
    val text = Color.WHITE
    val muted = Color.parseColor("#A0A0A0")
    val danger = Color.parseColor("#FF5252")
}

data class MachineSpec(
    val id: String, val cat: String, val name: String, val shortName: String,
    val defSets: Int, val defReps: Int, val defWeight: Double, val defRest: Int,
    val target: String, val tips: String
)

data class ExerciseItem(
    val id: String, var icon: String, var name: String, var weight: Double,
    var sets: Int, var reps: Int, var rest: Int, var completedSets: Int = 0
)

data class WorkoutRoutine(
    val id: String, var name: String, val exercises: MutableList<ExerciseItem>
)

object GymData {
    val categories = listOf(
        "Schiena e spalle", "Petto e braccia", "Gambe e glutei", "Addome e core", "Cardio & Corpo libero"
    )

    val catalog = listOf(
        MachineSpec("lat", "Schiena e spalle", "Lat Machine", "Lat Mach.", 4, 10, 45.0, 90,
            "Gran dorsale, romboidi, parte posteriore delle spalle e bicipiti.",
            "Blocca le cosce sotto i rulli. Presa ampia, busto leggermente inclinato indietro (~15°), porta la sbarra alle clavicole senza dondolare."),
        MachineSpec("pulley", "Schiena e spalle", "Pulley", "Pulley", 4, 10, 40.0, 90,
            "Centro schiena (trapezio medio, romboidi) e dorsali.",
            "Schiena dritta a 90°, ginocchia leggermente piegate. Tira la maniglia verso l'ombelico chiudendo le scapole tra loro."),
        MachineSpec("verticalrow", "Schiena e spalle", "Vertical Row", "Vert. Row", 3, 10, 35.0, 60,
            "Dorsali, trapezio e deltoidi posteriori con appoggio stabile.",
            "Petto ben appoggiato al cuscino frontale. Tira i gomiti indietro lungo i fianchi evitando di alzare le spalle."),
        MachineSpec("shoulder", "Schiena e spalle", "Shoulder Press", "Shoulder", 4, 10, 25.0, 90,
            "Deltoidi (spalle) anteriori e laterali, più tricipiti.",
            "Maniglie all'altezza delle spalle. Schiena aderente allo schienale, spingi in alto senza inarcare la zona lombare."),
        MachineSpec("delts", "Schiena e spalle", "Delts Machine", "Delts", 3, 12, 20.0, 60,
            "Deltoidi laterali per ampiezza e forma della spalla.",
            "Gomiti appoggiati ai cuscinetti laterali. Solleva fino a formare una T all'altezza delle spalle senza slanci col busto."),
        MachineSpec("chest", "Petto e braccia", "Chest Press", "Chest Pr.", 4, 10, 32.5, 60,
            "Grande pettorale, deltoidi anteriori e tricipiti.",
            "Maniglie allineate a metà petto, scapole chiuse sullo schienale. Spingi in avanti senza bloccare di scatto i gomiti."),
        MachineSpec("pectoral", "Petto e braccia", "Pectoral Machine", "Pectoral", 3, 12, 30.0, 60,
            "Isolamento diretto dei pettorali.",
            "Gomiti leggermente flessi. Chiudi davanti al petto stringendo 1 secondo, poi riapri controllando lo stiramento."),
        MachineSpec("armcurl", "Petto e braccia", "Arm Curl", "Arm Curl", 3, 12, 20.0, 60,
            "Bicipiti brachiali e flessori dell'avambraccio.",
            "Retro delle braccia ben appoggiato sul cuscino inclinato, gomiti fissi in linea col perno. Fletti verso le spalle."),
        MachineSpec("armext", "Petto e braccia", "Arm Extension", "Arm Ext.", 3, 12, 22.5, 60,
            "Tricipiti (parte posteriore del braccio).",
            "Schiena aderente, gomiti fermi accanto ai fianchi. Estendi gli avambracci verso il basso/avanti senza muovere le spalle."),
        MachineSpec("legpress", "Gambe e glutei", "Leg Press", "Leg Press", 4, 10, 100.0, 90,
            "Quadricipiti, glutei e femorali.",
            "Piedi larghezza spalle sulla pedana, bacino incollato al sedile. Spingi coi talloni senza bloccare le ginocchia in cima."),
        MachineSpec("legext", "Gambe e glutei", "Leg Extension", "Leg Ext.", 3, 12, 40.0, 60,
            "Isolamento diretto dei quadricipiti.",
            "Allinea le ginocchia al perno della macchina e il rullo sopra le caviglie. Estendi completamente e scendi lento."),
        MachineSpec("legcurl", "Gambe e glutei", "Leg Curl", "Leg Curl", 3, 12, 35.0, 60,
            "Femorali (parte posteriore della coscia).",
            "Allinea le ginocchia al perno. Porta i talloni verso i glutei evitando di sollevare il bacino."),
        MachineSpec("abductor", "Gambe e glutei", "Abductor", "Abductor", 3, 15, 40.0, 60,
            "Medio e piccolo gluteo, esterno coscia.",
            "Schiena dritta. Spingi le cosce verso l'esterno e controlla il ritorno senza far sbattere i pesi."),
        MachineSpec("adductor", "Gambe e glutei", "Adductor", "Adductor", 3, 15, 35.0, 60,
            "Adduttori (interno coscia).",
            "Imposta un'apertura comoda senza forzare le anche. Chiudi lentamente al centro stringendo 1 secondo."),
        MachineSpec("glute", "Gambe e glutei", "Glute", "Glute", 3, 12, 30.0, 60,
            "Grande gluteo (estensione dell'anca).",
            "Appoggia busto e gomiti al supporto. Spingi la pedana indietro col tallone contraendo il gluteo senza inarcare la schiena."),
        MachineSpec("abs", "Addome e core", "Abdominal Crunch", "Abs Crunch", 3, 15, 25.0, 45,
            "Retto dell'addome e core.",
            "Non tirare col collo! Espira svuotando l'aria mentre arrotoli la colonna verso le ginocchia usando solo l'addome."),
        MachineSpec("lowerback", "Addome e core", "Lower Back", "Lower Back", 3, 15, 25.0, 45,
            "Lombari ed erettori spinali.",
            "Rullo dietro le scapole, piedi bloccati. Estendi il busto indietro in modo fluido fino a 180°, senza strappi."),
        MachineSpec("bike", "Cardio & Corpo libero", "Cyclette", "Cyclette", 1, 1, 0.0, 900,
            "Cardio a basso impatto e resistenza gambe.",
            "Sella all'altezza del fianco: al punto più basso del pedale il ginocchio deve restare leggermente flesso (~25°)."),
        MachineSpec("treadmill", "Cardio & Corpo libero", "Tapis Roulant", "Tapis", 1, 1, 0.0, 1200,
            "Resistenza cardiovascolare e consumo calorico.",
            "Sguardo avanti (non sui piedi!), postura alta, pendenza 1–2% per simulare la corsa/camminata su strada."),
        MachineSpec("body_upper", "Cardio & Corpo libero", "Corpo Libero (Alto)", "Lib. Alto", 3, 12, 0.0, 60,
            "Push-up, dip, trazioni o manubri per parte alta.",
            "Corpo in linea retta con addome e glutei attivi. Scendi controllato tenendo i gomiti a circa 45° dal busto."),
        MachineSpec("body_legs", "Cardio & Corpo libero", "Corpo Libero (Gambe)", "Lib. Gambe", 4, 12, 0.0, 60,
            "Squat, affondi o ponte glutei.",
            "Piedi larghezza spalle, scendi portando indietro i fianchi, schiena neutra e ginocchia in linea con le punte dei piedi."),
        MachineSpec("body_core", "Cardio & Corpo libero", "Corpo Libero (Core)", "Lib. Core", 3, 30, 0.0, 45,
            "Plank, crunch a terra, mountain climber.",
            "Nel Plank gomiti sotto le spalle, forma una linea retta testa-talloni senza far cadere i fianchi. Respira regolare.")
    )

    fun isCardio(iconId: String): Boolean = (iconId == "bike" || iconId == "treadmill")
    fun specFor(id: String): MachineSpec = catalog.find { it.id == id } ?: catalog[0]
}
