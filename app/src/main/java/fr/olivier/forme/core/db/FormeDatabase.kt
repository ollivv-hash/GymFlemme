package fr.olivier.forme.core.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import fr.olivier.forme.feature.bodyweight.data.BodyWeightDao
import fr.olivier.forme.feature.bodyweight.data.BodyWeightEntity
import fr.olivier.forme.feature.heart.data.SessionHeartDao
import fr.olivier.forme.feature.heart.data.SessionHeartEntity
import fr.olivier.forme.feature.hydration.data.ContainerEntity
import fr.olivier.forme.feature.hydration.data.DrinkEntity
import fr.olivier.forme.feature.hydration.data.HydrationDao
import fr.olivier.forme.feature.hydration.data.WaterDayEntity
import fr.olivier.forme.feature.hydration.data.WaterIntakeEntity
import fr.olivier.forme.feature.library.data.LibraryCustomNameDao
import fr.olivier.forme.feature.library.data.LibraryCustomNameEntity
import fr.olivier.forme.feature.library.data.LibraryDao
import fr.olivier.forme.feature.library.data.LibraryExerciseEntity
import fr.olivier.forme.feature.nutrition.data.CiqualDao
import fr.olivier.forme.feature.nutrition.data.CiqualFoodEntity
import fr.olivier.forme.feature.nutrition.data.CiqualFtsEntity
import fr.olivier.forme.feature.nutrition.data.DishDao
import fr.olivier.forme.feature.nutrition.data.DishEntity
import fr.olivier.forme.feature.nutrition.data.DishIngredientEntity
import fr.olivier.forme.feature.nutrition.data.FoodDao
import fr.olivier.forme.feature.nutrition.data.FoodEntity
import fr.olivier.forme.feature.nutrition.data.MealDao
import fr.olivier.forme.feature.nutrition.data.MealEntryEntity
import fr.olivier.forme.feature.nutrition.data.ProfileDao
import fr.olivier.forme.feature.nutrition.data.ProfileEntity
import fr.olivier.forme.feature.nutrition.data.SupplementDao
import fr.olivier.forme.feature.nutrition.data.SupplementEntity
import fr.olivier.forme.feature.nutrition.data.SupplementIntakeEntity
import fr.olivier.forme.feature.sport.data.CardioEntryEntity
import fr.olivier.forme.feature.sport.data.ExerciseDao
import fr.olivier.forme.feature.sport.data.ExerciseEntity
import fr.olivier.forme.feature.sport.data.SessionDao
import fr.olivier.forme.feature.sport.data.SessionEntity
import fr.olivier.forme.feature.sport.data.SessionExerciseEntity
import fr.olivier.forme.feature.sport.data.SetEntryEntity
import fr.olivier.forme.feature.badges.data.BadgeDao
import fr.olivier.forme.feature.badges.data.BadgeEntity
import fr.olivier.forme.feature.badges.data.ChallengeEntity
import fr.olivier.forme.feature.sport.data.TemplateDao
import fr.olivier.forme.feature.sport.data.TemplateExerciseEntity
import fr.olivier.forme.feature.sport.data.WorkoutTemplateEntity

@Database(
    entities = [
        ExerciseEntity::class,
        WorkoutTemplateEntity::class,
        TemplateExerciseEntity::class,
        SessionEntity::class,
        SessionExerciseEntity::class,
        SetEntryEntity::class,
        CardioEntryEntity::class,
        BodyWeightEntity::class,
        ProfileEntity::class,
        CiqualFoodEntity::class,
        CiqualFtsEntity::class,
        FoodEntity::class,
        MealEntryEntity::class,
        SessionHeartEntity::class,
        LibraryExerciseEntity::class,
        LibraryCustomNameEntity::class,
        BadgeEntity::class,
        ChallengeEntity::class,
        SupplementEntity::class,
        SupplementIntakeEntity::class,
        DishEntity::class,
        DishIngredientEntity::class,
        DrinkEntity::class,
        ContainerEntity::class,
        WaterIntakeEntity::class,
        WaterDayEntity::class,
    ],
    version = FormeDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class FormeDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun templateDao(): TemplateDao
    abstract fun sessionDao(): SessionDao
    abstract fun bodyWeightDao(): BodyWeightDao
    abstract fun profileDao(): ProfileDao
    abstract fun ciqualDao(): CiqualDao
    abstract fun foodDao(): FoodDao
    abstract fun mealDao(): MealDao
    abstract fun supplementDao(): SupplementDao
    abstract fun dishDao(): DishDao
    abstract fun sessionHeartDao(): SessionHeartDao
    abstract fun libraryDao(): LibraryDao
    abstract fun libraryCustomNameDao(): LibraryCustomNameDao
    abstract fun badgeDao(): BadgeDao
    abstract fun hydrationDao(): HydrationDao

    companion object {
        const val VERSION = 16
        const val NAME = "forme.db"
    }
}
