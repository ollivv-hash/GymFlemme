package fr.olivier.forme.feature.library.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The library as the user sees it: French names (V2.30), or the user's own name for an entry ("Personnaliser").
 * The entries returned carry that name in [LibraryExerciseEntity.name]; [observeNames] tells the original apart.
 */
@Singleton
class LibraryRepository @Inject constructor(private val dao: LibraryDao, private val customNames: LibraryCustomNameDao) {
    private val custom: Flow<Map<String, String>> = customNames.observeAll().map { rows -> rows.associate { it.libraryId to it.name } }

    fun observeAll(): Flow<List<LibraryExerciseEntity>> =
        combine(dao.observeAll(), custom) { entries, names -> entries.map { it.named(names) }.sortedWith(BY_NAME) }

    suspend fun get(id: String): LibraryExerciseEntity? = dao.get(id)?.named(custom.first())

    fun observe(id: String): Flow<LibraryExerciseEntity?> = combine(dao.observe(id), custom) { entry, names -> entry?.named(names) }

    /** The entry's French name and the user's own name (null = none), for the sheet. */
    fun observeNames(id: String): Flow<EntryNames?> =
        combine(dao.observe(id), custom) { entry, names -> entry?.let { EntryNames(it.name, it.englishName, names[id]) } }

    /** Blank or the French name itself: back to the French name. */
    suspend fun setCustomName(id: String, name: String) {
        val original = dao.get(id) ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == original.name) customNames.delete(id) else customNames.upsert(LibraryCustomNameEntity(id, trimmed))
    }

    suspend fun resetCustomName(id: String) = customNames.delete(id)

    data class EntryNames(val french: String, val english: String, val custom: String?) {
        val shown get() = custom ?: french
    }

    companion object {
        private val BY_NAME = compareBy<LibraryExerciseEntity, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

        private fun LibraryExerciseEntity.named(names: Map<String, String>) =
            names[id]?.let { custom -> copy(name = custom, aliases = (listOf(name) + aliasList).joinToString("\n")) } ?: this

        /**
         * Name, English name or alias contains every word of [query], ignoring case and accents. Hidden variants
         * (another English name of an entry, see [LibraryExerciseEntity.hidden]) are left out.
         */
        fun search(entries: List<LibraryExerciseEntity>, query: String): List<LibraryExerciseEntity> {
            val visible = entries.filter { !it.hidden }
            val words = normalize(query).split(' ').filter { it.isNotBlank() }
            if (words.isEmpty()) return visible
            return visible.filter { e ->
                val text = normalize(e.name + " " + e.englishName + " " + e.aliasList.joinToString(" "))
                words.all { it in text }
            }
        }

        private fun normalize(s: String) =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('-', ' ').replace('\'', ' ')
    }
}
