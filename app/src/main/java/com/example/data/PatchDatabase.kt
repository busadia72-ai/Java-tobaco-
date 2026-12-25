package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.model.SynthPatch
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "custom_patches")
data class SynthPatchEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tagline: String,
    val pianoLevel: Float,
    val padLevel: Float,
    val subLevel: Float,
    val hammerClick: Float,
    val detune: Float,
    val flutter: Float,
    val hpfCutoff: Float,
    val vintageDrift: Float,
    val voiceSpread: Float,
    val polyMod: Float,
    val chorusMix: Float,
    val rainLevel: Float,
    val glide: Float,
    val mpeBendSemitones: Float,
    val scarDrive: Float,
    val tapeNoise: Float,
    val filterCutoff: Float,
    val filterRes: Float,
    val filterEnvAmount: Float,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
    val reverbMix: Float,
    val reverbSize: Float,
    val delayMix: Float,
    val delayTime: Float,
    val delayFeedback: Float,
    val masterGain: Float,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): SynthPatch = SynthPatch(
        id = id,
        name = name,
        tagline = tagline,
        isFactory = false,
        pianoLevel = pianoLevel,
        padLevel = padLevel,
        subLevel = subLevel,
        hammerClick = hammerClick,
        detune = detune,
        flutter = flutter,
        hpfCutoff = hpfCutoff,
        vintageDrift = vintageDrift,
        voiceSpread = voiceSpread,
        polyMod = polyMod,
        chorusMix = chorusMix,
        rainLevel = rainLevel,
        glide = glide,
        mpeBendSemitones = mpeBendSemitones,
        scarDrive = scarDrive,
        tapeNoise = tapeNoise,
        filterCutoff = filterCutoff,
        filterRes = filterRes,
        filterEnvAmount = filterEnvAmount,
        attack = attack,
        decay = decay,
        sustain = sustain,
        release = release,
        reverbMix = reverbMix,
        reverbSize = reverbSize,
        delayMix = delayMix,
        delayTime = delayTime,
        delayFeedback = delayFeedback,
        masterGain = masterGain
    )

    companion object {
        fun fromDomain(patch: SynthPatch): SynthPatchEntity = SynthPatchEntity(
            id = patch.id,
            name = patch.name,
            tagline = patch.tagline,
            pianoLevel = patch.pianoLevel,
            padLevel = patch.padLevel,
            subLevel = patch.subLevel,
            hammerClick = patch.hammerClick,
            detune = patch.detune,
            flutter = patch.flutter,
            hpfCutoff = patch.hpfCutoff,
            vintageDrift = patch.vintageDrift,
            voiceSpread = patch.voiceSpread,
            polyMod = patch.polyMod,
            chorusMix = patch.chorusMix,
            rainLevel = patch.rainLevel,
            glide = patch.glide,
            mpeBendSemitones = patch.mpeBendSemitones,
            scarDrive = patch.scarDrive,
            tapeNoise = patch.tapeNoise,
            filterCutoff = patch.filterCutoff,
            filterRes = patch.filterRes,
            filterEnvAmount = patch.filterEnvAmount,
            attack = patch.attack,
            decay = patch.decay,
            sustain = patch.sustain,
            release = patch.release,
            reverbMix = patch.reverbMix,
            reverbSize = patch.reverbSize,
            delayMix = patch.delayMix,
            delayTime = patch.delayTime,
            delayFeedback = patch.delayFeedback,
            masterGain = patch.masterGain
        )
    }
}

@Dao
interface SynthPatchDao {
    @Query("SELECT * FROM custom_patches ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SynthPatchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SynthPatchEntity)

    @Query("DELETE FROM custom_patches WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(entities = [SynthPatchEntity::class], version = 2, exportSchema = false)
abstract class StudioDatabase : RoomDatabase() {
    abstract fun patchDao(): SynthPatchDao

    companion object {
        @Volatile
        private var INSTANCE: StudioDatabase? = null

        fun getInstance(context: Context): StudioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudioDatabase::class.java,
                    "scars_synth_studio.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
