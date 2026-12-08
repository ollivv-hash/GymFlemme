package fr.olivier.forme.feature.library

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.olivier.forme.core.db.SeedData
import fr.olivier.forme.core.db.TestClock
import fr.olivier.forme.core.db.context
import fr.olivier.forme.core.db.testDatabase
import fr.olivier.forme.feature.library.data.ExerciseLibraryLinks
import fr.olivier.forme.feature.library.data.ExerciseLibraryLoader
import fr.olivier.forme.feature.library.data.LibraryFrenchNames
import fr.olivier.forme.feature.library.data.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** V2.8: the embedded Open Exercise Illustrations library and the links of the user's exercises to it. */
@RunWith(AndroidJUnit4::class)
class ExerciseLibraryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val db = testDatabase(TestClock())

    @After
    fun close() = db.close()

    private val rows by lazy { context().assets.open("exercise_library/exercises.json").use(ExerciseLibraryLoader::parse) }

    @Test
    fun everyExerciseAndVariantIsImportedWithAllItsImages() {
        assertEquals(415, rows.count { !it.isVariant })
        assertEquals(44, rows.count { it.isVariant })
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        val assets = context().assets
        val missing = rows.flatMap { row -> row.frameList.map(row::framePath) }.distinct().filter { path ->
            runCatching { assets.open(path).close() }.isFailure
        }
        assertEquals(emptyList<String>(), missing)
        assertTrue(rows.all { it.width > 0 && it.height > 0 && it.frameList.isNotEmpty() })
    }

    /** 2.12.2: the re-encoded images (tools/library/recompress.py) still decode, at the size the data announces. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun everyImageDecodesAtItsAnnouncedSize() {
        val assets = context().assets
        val wrong = rows.filter { !it.isVariant }.flatMap { row ->
            row.frameList.mapNotNull { frame ->
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                assets.open(row.framePath(frame)).use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                "${row.framePath(frame)}: ${bounds.outWidth}x${bounds.outHeight}"
                    .takeIf { bounds.outWidth != row.width || bounds.outHeight != row.height }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun fieldsAndVariantsKeepWhatTheLibrarySays() {
        val byId = rows.associateBy { it.id }
        val legPress = byId.getValue("leg-press")
        assertEquals(listOf("quads", "glutes"), legPress.primaryList)
        assertEquals(listOf("hamstrings", "core"), legPress.secondaryList)
        assertEquals(listOf("start", "end"), legPress.frameList)
        assertEquals("exercise_library/images/leg-press/start.webp", legPress.thumbnailPath)
        assertEquals(listOf("hold"), byId.getValue("plank").frameList)
        // A variant shows its original's images but keeps its own equipment, muscles and difference.
        val band = byId.getValue("band-good-morning")
        assertEquals("good-morning", band.imageId)
        assertEquals(listOf("band"), band.equipmentList)
        assertEquals("Resistance band", band.equipmentLabel)
        assertNotNull(band.difference)
        // …and its original's fields when it does not redefine them.
        val baithak = byId.getValue("baithak")
        assertEquals(byId.getValue("hindu-squat").primaryList, baithak.primaryList)
        assertTrue(rows.any { it.aliasList.size > 1 })
    }

    @Test
    fun theUsersExercisesLinkToExistingEntries() {
        val ids = rows.map { it.id }.toSet()
        assertEquals(23, ExerciseLibraryLinks.BY_NAME.size)
        assertEquals(emptyMap<String, String>(), ExerciseLibraryLinks.BY_NAME.filterValues { it !in ids })
        // New installs: every seeded exercise is linked, to an entry that exists.
        assertTrue(SeedData.exercises.all { it.libraryId != null && it.libraryId in ids })
    }

    @Test
    fun loaderFillsTheTableOncePerVersion() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "s.preferences_pb") }
        val loader = ExerciseLibraryLoader(db, store, context())
        loader.ensureLoaded()
        assertEquals(459, db.libraryDao().count())
        loader.ensureLoaded() // same version: nothing reloaded, no duplicate
        assertEquals(459, db.libraryDao().count())
        assertEquals("Leg press", db.libraryDao().get("leg-press")!!.name)
        assertEquals("Leg Press", db.libraryDao().get("leg-press")!!.englishName)
        // The seeded catalogue (as inserted in the database) is linked, and no link points to a missing entry.
        val ids = db.libraryDao().ids().toSet()
        val catalogue = db.exerciseDao().getAll()
        assertEquals(SeedData.exercises.size, catalogue.count { it.libraryId != null })
        assertTrue(catalogue.mapNotNull { it.libraryId }.all { it in ids })
    }

    /** V2.30: the first French load renames, once, the exercises added from the library under their English name. */
    @Test
    fun firstFrenchLoadRenamesTheUntouchedExercisesOnce() = runTest {
        val dao = db.exerciseDao()
        val added = dao.insert(SeedData.chestPress.copy(id = 0, name = "Romanian Deadlift", libraryId = "romanian-deadlift"))
        val mine = dao.insert(SeedData.chestPress.copy(id = 0, name = "RDL lourd", libraryId = "romanian-deadlift"))
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "fr.preferences_pb") }
        val loader = ExerciseLibraryLoader(db, store, context())
        loader.ensureLoaded()
        assertEquals("Soulevé de terre roumain", dao.getById(added)!!.name)
        assertEquals("RDL lourd", dao.getById(mine)!!.name)
        assertEquals("Chest press", dao.getById(SeedData.chestPress.id)!!.name) // seeded names are left as they are
        // Done once: an exercise named in English afterwards (by the user) stays so, even if the library reloads.
        dao.update(dao.getById(added)!!.copy(name = "Romanian Deadlift"))
        db.libraryDao().deleteAll()
        loader.ensureLoaded()
        assertEquals("Romanian Deadlift", dao.getById(added)!!.name)
    }
}

/** V2.30: French names of the library (assets/exercise_library_fr.tsv). */
@RunWith(AndroidJUnit4::class)
class LibraryFrenchNamesTest {
    private val english by lazy { context().assets.open("exercise_library/exercises.json").use(ExerciseLibraryLoader::parse) }
    private val french by lazy { context().assets.open(ExerciseLibraryLoader.FRENCH_FILE).use(ExerciseLibraryLoader::parseFrench) }
    private val rows by lazy { ExerciseLibraryLoader.readAll(context()) }

    @Test
    fun everyEntryHasAFrenchNameAndEveryDifferenceIsTranslated() {
        assertEquals(english.map { it.id }.toSet(), french.keys)
        assertTrue(french.values.all { it.name.isNotBlank() })
        assertEquals(english.filter { it.difference != null }.map { it.id }.toSet(), french.filterValues { it.difference != null }.keys)
        val byId = rows.associateBy { it.id }
        assertEquals("Soulevé de terre roumain", byId.getValue("romanian-deadlift").name)
        assertEquals("Romanian Deadlift", byId.getValue("romanian-deadlift").englishName)
        assertTrue(byId.getValue("walking-lunge").difference!!.startsWith("Illustration : fente."))
    }

    @Test
    fun visibleNamesAreUniqueAndSynonymsAreHiddenButStillFound() {
        val visible = rows.filter { !it.hidden }
        assertEquals(visible.size, visible.map { it.name.lowercase() }.toSet().size)
        val hidden = rows.filter { it.hidden }
        assertEquals(11, hidden.size)
        assertTrue(hidden.all { it.isVariant && it.difference == null })
        // A hidden synonym's English name finds its original.
        val search = LibraryRepository.Companion::search
        assertTrue(search(rows, "military").any { it.id == "overhead-press" })
        assertTrue(search(rows, "military").none { it.hidden })
        assertTrue(search(rows, "developpe militaire").any { it.id == "overhead-press" })
    }

    @Test
    fun renamesOnlyExercisesStillNamedAfterTheEnglishLibrary() {
        fun ex(id: Long, name: String, libraryId: String?) = SeedData.chestPress.copy(id = id, name = name, libraryId = libraryId)
        val renames = LibraryFrenchNames.renames(
            listOf(
                ex(1, "Pec Deck", "pec-deck"), // only the case changes: renamed, no clash with itself
                ex(2, "Romanian Deadlift", "romanian-deadlift"),
                ex(3, "Soulevé de terre roumain", null), // the French name is taken
                ex(4, "Lat Pulldown", "lat-pulldown"),
                ex(5, "Tirage", "lat-pulldown"), // the user's own name
                ex(6, "Plank", null), // not linked
            ),
            rows,
        )
        assertEquals(listOf(1L to "Pec deck", 4L to "Tirage vertical"), renames.map { it.id to it.name })
    }
}

/** V2.30: "Personnaliser": the user's own name of a library entry, shown, searched and used for new exercises. */
@RunWith(AndroidJUnit4::class)
class LibraryCustomNameTest {
    private val db = testDatabase(TestClock())

    @After
    fun close() = db.close()

    @Test
    fun customNameReplacesTheFrenchOneUntilReset() = runTest {
        db.libraryDao().insertAll(ExerciseLibraryLoader.readAll(context()))
        val repository = LibraryRepository(db.libraryDao(), db.libraryCustomNameDao())
        repository.setCustomName("leg-press", "  Presse 45°  ")
        assertEquals("Presse 45°", repository.get("leg-press")!!.name)
        assertEquals(LibraryRepository.EntryNames("Leg press", "Leg Press", "Presse 45°"), repository.observeNames("leg-press").first())
        val all = repository.observeAll().first()
        val search = LibraryRepository.Companion::search
        listOf("presse 45", "leg press", "LEG PRESS").forEach { q -> assertTrue(q, search(all, q).any { it.id == "leg-press" }) }
        assertEquals("Presse 45°", fr.olivier.forme.feature.library.domain.LibraryCatalog.newExercise(repository.get("leg-press")!!).name)

        repository.setCustomName("leg-press", "Leg press") // the French name itself: no own name
        assertEquals(null, repository.observeNames("leg-press").first()!!.custom)
        repository.setCustomName("leg-press", "Presse")
        repository.resetCustomName("leg-press")
        assertEquals("Leg press", repository.get("leg-press")!!.name)
        assertEquals(emptyList<Any>(), db.libraryCustomNameDao().getAll())
    }
}

/** V2.9: French labels cover every value of the library; search; deduced group and type. */
@RunWith(AndroidJUnit4::class)
class LibraryLabelsTest {
    private val rows by lazy { context().assets.open("exercise_library/exercises.json").use(ExerciseLibraryLoader::parse) }

    @Test
    fun everyListValueHasAFrenchLabel() {
        fun missing(values: List<String>, labels: Map<String, String>) = values.distinct().filter { it !in labels }
        val l = fr.olivier.forme.feature.library.domain.LibraryLabels
        assertEquals(emptyList<String>(), missing(rows.flatMap { it.primaryList + it.secondaryList + it.alsoTargetsList }, l.muscles))
        assertEquals(emptyList<String>(), missing(rows.flatMap { it.equipmentList }, l.equipment))
        assertEquals(emptyList<String>(), missing(rows.mapNotNull { it.machineType }, l.machineTypes))
        assertEquals(emptyList<String>(), missing(rows.map { it.movementPattern }, l.patterns))
        assertEquals(emptyList<String>(), missing(rows.map { it.view }, l.views))
        assertEquals(emptyList<String>(), missing(rows.map { it.level }, l.levels))
        assertEquals(emptyList<String>(), missing(rows.map { it.category }, l.categories))
        assertEquals(emptyList<String>(), missing(rows.map { it.impact }, l.impacts))
        assertEquals(emptyList<String>(), missing(rows.flatMap { it.suitableForList }, l.places))
        val byId = rows.associateBy { it.id }
        assertEquals("Machine · Leg curl assis", l.equipmentOf(byId.getValue("seated-leg-curl")))
        assertEquals("Poids du corps", l.equipmentOf(byId.getValue("plank")))
    }

    @Test
    fun deducedGroupMatchesTheSeededExercisesAndTypeFollowsTheEquipment() {
        val byId = rows.associateBy { it.id }
        val l = fr.olivier.forme.feature.library.domain.LibraryLabels
        SeedData.exercises.forEach { e -> assertEquals(e.name, e.muscleGroup, l.muscleGroupOf(byId.getValue(e.libraryId!!))) }
        assertEquals(fr.olivier.forme.feature.sport.domain.ExerciseType.CARDIO, l.exerciseTypeOf(byId.getValue("rowing-machine")))
        assertEquals(fr.olivier.forme.feature.sport.domain.ExerciseType.TIMED, l.exerciseTypeOf(byId.getValue("plank")))
        assertEquals(fr.olivier.forme.feature.sport.domain.ExerciseType.WEIGHTED, l.exerciseTypeOf(byId.getValue("leg-press")))
    }

    @Test
    fun searchMatchesNamesAndAliasesWordByWord() {
        val search = fr.olivier.forme.feature.library.data.LibraryRepository.Companion::search
        val rows = ExerciseLibraryLoader.readAll(context())
        assertTrue(search(rows, "leg press").map { it.id }.containsAll(listOf("leg-press", "seated-leg-press")))
        assertTrue(search(rows, "PULLDOWN lat").any { it.id == "lat-pulldown" }) // English name
        assertTrue(search(rows, "tirage vertical").any { it.id == "lat-pulldown" }) // French name
        assertTrue(search(rows, "elastique").any { it.id == "band-squat" }) // accents and apostrophes ignored
        assertTrue(search(rows, "kettlebell front rack").any { it.id == "kettlebell-front-rack-carry" }) // a variant, by its name
        assertEquals(rows.count { !it.hidden }, search(rows, "  ").size)
    }
}
