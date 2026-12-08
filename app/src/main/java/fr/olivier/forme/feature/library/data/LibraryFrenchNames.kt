package fr.olivier.forme.feature.library.data

import fr.olivier.forme.core.db.FormeDatabase
import fr.olivier.forme.feature.sport.data.ExerciseEntity

/**
 * V2.30: the catalogue exercises added from the library before its translation carry its English name. They take
 * the French one, once (first French load, or restoring a backup older than v17), and only when the user never
 * renamed them (name exactly the library's English name) and no other exercise already has the French name.
 * The history is linked to the exercise, not to its name: nothing else changes.
 */
object LibraryFrenchNames {
    /** The exercises to rename, with their new name. Pure, for the tests. */
    fun renames(exercises: List<ExerciseEntity>, library: List<LibraryExerciseEntity>): List<ExerciseEntity> {
        val byId = library.associateBy { it.id }
        // Who holds each name (ignoring case): renaming "Pec Deck" into "Pec deck" is not a clash with itself.
        val holders = exercises.groupBy({ it.name.lowercase() }, { it.id }).mapValues { it.value.toMutableSet() }.toMutableMap()
        return exercises.mapNotNull { exercise ->
            val entry = exercise.libraryId?.let(byId::get) ?: return@mapNotNull null
            if (exercise.name != entry.englishName || entry.name == entry.englishName) return@mapNotNull null
            val key = entry.name.lowercase()
            if (holders[key].orEmpty().any { it != exercise.id }) return@mapNotNull null
            holders[exercise.name.lowercase()]?.remove(exercise.id)
            holders.getOrPut(key) { mutableSetOf() }.add(exercise.id)
            exercise.copy(name = entry.name)
        }
    }

    /** Applies [renames]; call inside a transaction. [library] without the user's own names. */
    suspend fun renameCatalogue(db: FormeDatabase, library: List<LibraryExerciseEntity>) {
        val dao = db.exerciseDao()
        renames(dao.getAll(), library).forEach { dao.update(it) }
    }
}
