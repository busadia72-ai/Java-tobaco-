package com.example.model

import kotlin.math.floor
import kotlin.math.pow

/**
 * Arabic & North African / Maghrebi Maqam & Taboo' (الطبوع والمقامات) scale definitions
 * with exact microtonal cent offsets (supporting authentic quarter-tones ±50¢).
 */
data class MaqamScale(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val origin: String,
    val centsOffsets: List<Float>,
    val degreeLabels: List<String>
) {
    val hasQuarterTones: Boolean
        get() = centsOffsets.any { (it % 100f) != 0f }

    fun frequencyForDegree(rootMidi: Int, degreeIndex: Int): Float {
        val len = centsOffsets.size
        val octaveShift = floor(degreeIndex.toFloat() / len).toInt()
        val wrapped = ((degreeIndex % len) + len) % len
        val totalCents = (octaveShift * 1200f) + centsOffsets[wrapped]
        return midiToFreq(rootMidi) * 2f.pow(totalCents / 1200f)
    }

    fun floatMidiForDegree(rootMidi: Int, degreeIndex: Int): Float {
        val len = centsOffsets.size
        val octaveShift = floor(degreeIndex.toFloat() / len).toInt()
        val wrapped = ((degreeIndex % len) + len) % len
        return rootMidi + (octaveShift * 12f) + (centsOffsets[wrapped] / 100f)
    }

    fun isTonic(degreeIndex: Int): Boolean {
        val len = centsOffsets.size
        return ((degreeIndex % len) + len) % len == 0
    }

    fun isFifthOrFourth(degreeIndex: Int): Boolean {
        val len = centsOffsets.size
        val w = ((degreeIndex % len) + len) % len
        val cents = centsOffsets[w]
        return cents in 480f..520f || cents in 680f..720f
    }

    fun badgeForDegree(degreeIndex: Int): String {
        val len = centsOffsets.size
        val w = ((degreeIndex % len) + len) % len
        return degreeLabels.getOrElse(w) { "${w + 1}" }
    }
}

object MaqamLibrary {
    val rast = MaqamScale(
        id = "rast", nameEn = "Rast", nameAr = "الرست", origin = "Classic / Mazmoum",
        centsOffsets = listOf(0f, 200f, 350f, 500f, 700f, 900f, 1050f),
        degreeLabels = listOf("DO", "RE", "MI½♭", "FA", "SOL", "LA", "SI½♭")
    )
    val bayati = MaqamScale(
        id = "bayati", nameEn = "Bayati", nameAr = "البياتي", origin = "Classic / Houssine",
        centsOffsets = listOf(0f, 150f, 300f, 500f, 700f, 800f, 1000f),
        degreeLabels = listOf("RE", "MI½♭", "FA", "SOL", "LA", "SI♭", "DO")
    )
    val hijaz = MaqamScale(
        id = "hijaz", nameEn = "Hijaz", nameAr = "الحجاز", origin = "Classic / Zidane",
        centsOffsets = listOf(0f, 100f, 400f, 500f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "♭II", "III", "IV", "V", "♭VI", "VII")
    )
    val sahli = MaqamScale(
        id = "sahli", nameEn = "Sahli", nameAr = "الساحلي", origin = "Maghrebi / Andalus",
        centsOffsets = listOf(0f, 200f, 350f, 500f, 700f, 850f, 1000f),
        degreeLabels = listOf("I", "II", "III½♭", "IV", "V", "VI½♭", "♭VII")
    )
    val ramlMaya = MaqamScale(
        id = "raml_maya", nameEn = "Raml Maya", nameAr = "رمل الماية", origin = "Andalusian / Maghrebi",
        centsOffsets = listOf(0f, 150f, 300f, 500f, 700f, 900f, 1000f),
        degreeLabels = listOf("I", "II½♭", "♭III", "IV", "V", "VI", "♭VII")
    )
    val mazmoum = MaqamScale(
        id = "mazmoum", nameEn = "Mazmoum", nameAr = "المزموم", origin = "Maghrebi / Chaabi",
        centsOffsets = listOf(0f, 200f, 400f, 500f, 700f, 900f, 1050f),
        degreeLabels = listOf("I", "II", "III", "IV", "V", "VI", "VII½♭")
    )
    val saba = MaqamScale(
        id = "saba", nameEn = "Saba", nameAr = "الصبا", origin = "Soulful Microtonal",
        centsOffsets = listOf(0f, 150f, 300f, 400f, 700f, 800f, 1000f),
        degreeLabels = listOf("I", "II½♭", "♭III", "♭IV", "V", "♭VI", "♭VII")
    )
    val sikah = MaqamScale(
        id = "sikah", nameEn = "Sikah", nameAr = "السيكا", origin = "Eastern / Iraq",
        centsOffsets = listOf(0f, 150f, 350f, 500f, 650f, 850f, 1000f),
        degreeLabels = listOf("I", "II½♭", "III½♭", "IV", "V½♭", "VI½♭", "♭VII")
    )
    val iraq = MaqamScale(
        id = "iraq", nameEn = "Iraq", nameAr = "العراق", origin = "Traditional Microtonal",
        centsOffsets = listOf(0f, 150f, 350f, 500f, 650f, 850f, 1050f),
        degreeLabels = listOf("I", "II½♭", "III½♭", "IV", "V½♭", "VI½♭", "VII½♭")
    )
    val zidan = MaqamScale(
        id = "zidan", nameEn = "Zidan", nameAr = "الزيدان", origin = "Hijaz Kar / Andalus",
        centsOffsets = listOf(0f, 100f, 400f, 500f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "♭II", "III", "IV", "V", "♭VI", "VII")
    )
    val nikriz = MaqamScale(
        id = "nikriz", nameEn = "Nikriz", nameAr = "النكريز", origin = "Dramatic Oriental",
        centsOffsets = listOf(0f, 200f, 300f, 600f, 700f, 900f, 1000f),
        degreeLabels = listOf("I", "II", "♭III", "♯IV", "V", "VI", "♭VII")
    )
    val nahawand = MaqamScale(
        id = "nahawand", nameEn = "Nahawand", nameAr = "النهاوند", origin = "Harmonic Minor",
        centsOffsets = listOf(0f, 200f, 300f, 500f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "II", "♭III", "IV", "V", "♭VI", "VII")
    )
    val kurd = MaqamScale(
        id = "kurd", nameEn = "Kurd", nameAr = "الكرد", origin = "Phrygian / Modern",
        centsOffsets = listOf(0f, 100f, 300f, 500f, 700f, 800f, 1000f),
        degreeLabels = listOf("I", "♭II", "♭III", "IV", "V", "♭VI", "♭VII")
    )
    val ajam = MaqamScale(
        id = "ajam", nameEn = "Ajam", nameAr = "العجم", origin = "Major / Rahawi",
        centsOffsets = listOf(0f, 200f, 400f, 500f, 700f, 900f, 1100f),
        degreeLabels = listOf("DO", "RE", "MI", "FA", "SOL", "LA", "SI")
    )
    val hijazKar = MaqamScale(
        id = "hijaz_kar", nameEn = "Hijaz Kar", nameAr = "حجاز كار", origin = "Ottoman / Levantine",
        centsOffsets = listOf(0f, 100f, 400f, 500f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "♭II", "III", "IV", "V", "♭VI", "VII")
    )
    val nawaAthar = MaqamScale(
        id = "nawa_athar", nameEn = "Nawa Athar", nameAr = "نوى أثر", origin = "Classical Arabic",
        centsOffsets = listOf(0f, 200f, 300f, 600f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "II", "♭III", "♯IV", "V", "♭VI", "VII")
    )
    val suznak = MaqamScale(
        id = "suznak", nameEn = "Suznak", nameAr = "سوزناك", origin = "Rast + Hijaz",
        centsOffsets = listOf(0f, 200f, 350f, 500f, 700f, 800f, 1100f),
        degreeLabels = listOf("I", "II", "III½♭", "IV", "V", "♭VI", "VII")
    )
    val dorian = MaqamScale(
        id = "dorian", nameEn = "Dorian", nameAr = "دوريان", origin = "Modal / Jazz",
        centsOffsets = listOf(0f, 200f, 300f, 500f, 700f, 900f, 1000f),
        degreeLabels = listOf("I", "II", "♭III", "IV", "V", "VI", "♭VII")
    )
    val lydian = MaqamScale(
        id = "lydian", nameEn = "Lydian", nameAr = "ليديان", origin = "Cinema / Modal",
        centsOffsets = listOf(0f, 200f, 400f, 600f, 700f, 900f, 1100f),
        degreeLabels = listOf("I", "II", "III", "♯IV", "V", "VI", "VII")
    )
    val mixolydian = MaqamScale(
        id = "mixolydian", nameEn = "Mixolydian", nameAr = "ميكسوليديان", origin = "Blues / Folk",
        centsOffsets = listOf(0f, 200f, 400f, 500f, 700f, 900f, 1000f),
        degreeLabels = listOf("I", "II", "III", "IV", "V", "VI", "♭VII")
    )
    val hirajoshi = MaqamScale(
        id = "hirajoshi", nameEn = "Hirajoshi", nameAr = "هيراجوشي", origin = "Japanese / Koto",
        centsOffsets = listOf(0f, 200f, 300f, 700f, 800f),
        degreeLabels = listOf("I", "II", "♭III", "V", "♭VI")
    )
    val wholeTone = MaqamScale(
        id = "whole_tone", nameEn = "Whole Tone", nameAr = "كلي النغمة", origin = "Dreamy / Ambient",
        centsOffsets = listOf(0f, 200f, 400f, 600f, 800f, 1000f),
        degreeLabels = listOf("I", "II", "III", "♯IV", "♯V", "♭VII")
    )
    val chromatic = MaqamScale(
        id = "chromatic", nameEn = "12-TET", nameAr = "كروماتيك", origin = "Chromatic",
        centsOffsets = listOf(0f, 100f, 200f, 300f, 400f, 500f, 600f, 700f, 800f, 900f, 1000f, 1100f),
        degreeLabels = listOf("1", "♭2", "2", "♭3", "3", "4", "♭5", "5", "♭6", "6", "♭7", "7")
    )

    val all: List<MaqamScale> = listOf(
        rast, bayati, hijaz, sahli, ramlMaya, mazmoum, saba,
        sikah, iraq, zidan, hijazKar, nawaAthar, suznak, nikriz,
        nahawand, kurd, ajam, dorian, lydian, mixolydian, hirajoshi, wholeTone, chromatic
    )

    val rootNoteLabels = listOf(
        0 to "C", 1 to "C#", 2 to "D", 3 to "Eb", 4 to "E", 5 to "F",
        6 to "F#", 7 to "G", 8 to "Ab", 9 to "A", 10 to "Bb", 11 to "B"
    )
}

data class MpeVoiceState(
    val pointerId: Long,
    val voiceKey: Int,
    val label: String,
    val pitchBendNorm: Float,
    val slideNorm: Float,
    val pressureNorm: Float,
    val screenX: Float,
    val screenY: Float
)
