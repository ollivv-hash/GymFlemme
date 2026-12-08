package fr.olivier.forme.feature.library.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.olivier.forme.core.db.FormeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads the embedded Open Exercise Illustrations library (third_party/open-exercise-illustrations) into Room, with
 * its French names (assets/exercise_library_fr.tsv, V2.30). Runs once per dataset version: a newer library in a
 * future release replaces the table, the user's exercises (and their libraryId) and own names are not touched,
 * except once, at the first French load: see [LibraryFrenchNames.renameCatalogue].
 */
@Singleton
class ExerciseLibraryLoader @Inject constructor(
    private val db: FormeDatabase,
    private val dataStore: DataStore<Preferences>,
    @ApplicationContext private val context: Context,
) {
    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        val dao = db.libraryDao()
        if (dataStore.data.first()[LOADED_VERSION] == DATASET_VERSION && dao.count() > 0) return@withContext
        val rows = readAll(context)
        val renameDone = dataStore.data.first()[FRENCH_RENAME_DONE] == true
        db.withTransaction {
            dao.deleteAll()
            rows.chunked(200).forEach { dao.insertAll(it) }
            if (!renameDone) LibraryFrenchNames.renameCatalogue(db, rows)
        }
        dataStore.edit {
            it[LOADED_VERSION] = DATASET_VERSION
            it[FRENCH_RENAME_DONE] = true
        }
    }

    companion object {
        const val ASSET_DIR = "exercise_library"
        const val FRENCH_FILE = "exercise_library_fr.tsv"
        /** Upstream data version + pinned commit (third_party/open-exercise-illustrations/SOURCE.md) + French names. */
        const val DATASET_VERSION = "1.0.0+2786aef+fr1"
        private val LOADED_VERSION = stringPreferencesKey("exercise_library_version")
        private val FRENCH_RENAME_DONE = booleanPreferencesKey("exercise_library_fr_rename_done")

        private val json = Json { ignoreUnknownKeys = true }

        /** The library with its French names, as stored in Room. */
        fun readAll(context: Context): List<LibraryExerciseEntity> {
            val french = context.assets.open(FRENCH_FILE).use(::parseFrench)
            return context.assets.open("$ASSET_DIR/exercises.json").use { translate(parse(it), french) }
        }

        /** exercise_library_fr.tsv: id, French name, French difference; `#` lines are comments. */
        fun parseFrench(input: InputStream): Map<String, FrenchName> =
            input.bufferedReader().readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .associate { line ->
                    val cols = line.split('\t')
                    cols[0].trim() to FrenchName(cols.getOrNull(1)?.trim().orEmpty(), cols.getOrNull(2)?.trim()?.ifEmpty { null })
                }

        /**
         * French names and differences in place of the English ones (kept in [LibraryExerciseEntity.englishName]).
         * A variant without difference that gets the same French name as its original is hidden, its English name
         * becoming an alias of the original.
         */
        fun translate(rows: List<LibraryExerciseEntity>, french: Map<String, FrenchName>): List<LibraryExerciseEntity> {
            val named = rows.map { row ->
                val fr = french[row.id]
                row.copy(
                    name = fr?.name?.ifEmpty { null } ?: row.englishName,
                    difference = row.difference?.let { fr?.difference ?: it },
                )
            }
            val byId = named.associateBy { it.id }
            val hidden = named.filter { v ->
                v.imageOf != null && v.difference == null && byId[v.imageOf]?.name.equals(v.name, ignoreCase = true)
            }.associateBy { it.id }
            val extraAliases = hidden.values.groupBy({ it.imageOf!! }, { it.englishName })
            return named.map { row ->
                when {
                    row.id in hidden -> row.copy(hidden = true)
                    row.id in extraAliases -> row.copy(aliases = (row.aliasList + extraAliases.getValue(row.id)).joinToString("\n"))
                    else -> row
                }
            }
        }

        /** Exercises then variants, as the library says (English); a variant takes its original's fields, except what it redefines. */
        fun parse(input: InputStream): List<LibraryExerciseEntity> {
            val file = json.decodeFromString(LibraryFile.serializer(), input.bufferedReader().readText())
            val exercises = file.exercises.map { it.toEntity() }
            val byId = exercises.associateBy { it.id }
            val variants = file.variants.map { v ->
                val base = requireNotNull(byId[v.imageOf]) { "Variant ${v.id}: unknown imageOf ${v.imageOf}" }
                base.copy(
                    id = v.id,
                    name = v.name,
                    englishName = v.name,
                    aliases = "",
                    imageOf = v.imageOf,
                    difference = v.difference,
                    equipment = v.equipment?.joinToString(",") ?: base.equipment,
                    equipmentLabel = v.equipmentLabel ?: base.equipmentLabel,
                    primaryMuscles = v.muscles?.primary?.joinToString(",") ?: base.primaryMuscles,
                    secondaryMuscles = v.muscles?.secondary?.joinToString(",") ?: base.secondaryMuscles,
                    alsoTargets = v.muscles?.alsoTargets?.joinToString(",") ?: base.alsoTargets,
                )
            }
            return exercises + variants
        }

        private fun LibraryExercise.toEntity() = LibraryExerciseEntity(
            id = id,
            name = name,
            englishName = name,
            aliases = aliases.joinToString("\n"),
            imageOf = null,
            difference = null,
            equipment = equipment.joinToString(","),
            equipmentLabel = equipmentLabel,
            machineType = machineType,
            primaryMuscles = muscles.primary.joinToString(","),
            secondaryMuscles = muscles.secondary.joinToString(","),
            alsoTargets = muscles.alsoTargets.joinToString(","),
            movementPattern = movementPattern,
            category = category,
            level = level,
            impact = impact,
            unilateral = unilateral,
            isWarmUp = isWarmUp,
            suitableFor = suitableFor.joinToString(","),
            view = view,
            frames = frames.joinToString(","),
            imageId = id,
            width = width,
            height = height,
        )
    }
}

/** A line of exercise_library_fr.tsv. */
data class FrenchName(val name: String, val difference: String? = null)

// --- exercises.json (schema in third_party/open-exercise-illustrations/README.md) -----------------------------

@Serializable
private class LibraryFile(val version: String, val exercises: List<LibraryExercise>, val variants: List<LibraryVariant> = emptyList())

@Serializable
private class LibraryMuscles(
    val primary: List<String> = emptyList(),
    val secondary: List<String> = emptyList(),
    val alsoTargets: List<String> = emptyList(),
)

@Serializable
private class LibraryExercise(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val equipment: List<String> = emptyList(),
    val equipmentLabel: String,
    val machineType: String? = null,
    val muscles: LibraryMuscles,
    val movementPattern: String,
    val category: String,
    val unilateral: Boolean,
    val impact: String,
    val level: String,
    val suitableFor: List<String> = emptyList(),
    val isWarmUp: Boolean,
    val view: String,
    val frames: List<String>,
    val width: Int,
    val height: Int,
)

@Serializable
private class LibraryVariant(
    val id: String,
    val name: String,
    val imageOf: String,
    val difference: String? = null,
    val equipment: List<String>? = null,
    val equipmentLabel: String? = null,
    val muscles: LibraryMuscles? = null,
)
