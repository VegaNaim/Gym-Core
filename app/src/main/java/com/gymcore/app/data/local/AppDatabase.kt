package com.gymcore.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gymcore.app.nutrition.NutritionCatalogSeeder
import com.gymcore.app.util.ExerciseCatalogSeeder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@Database(
    entities = [
        RoutineEntity::class,
        WorkoutSessionEntity::class,
        SetLogEntity::class,
        MealLogEntity::class,
        MealGroupEntity::class,
        BodyMeasurementEntity::class,
        NutritionFoodEntity::class,
        ExerciseCatalogEntity::class
    ],
    version = 15,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun routineDao(): RoutineDao
    abstract fun workoutSessionDao(): WorkoutSessionDao
    abstract fun setLogDao(): SetLogDao
    abstract fun mealLogDao(): MealLogDao
    abstract fun mealGroupDao(): MealGroupDao
    abstract fun bodyMeasurementDao(): BodyMeasurementDao
    abstract fun nutritionFoodDao(): NutritionFoodDao
    abstract fun exerciseCatalogDao(): ExerciseCatalogDao

    companion object {
        const val DATABASE_NAME = "gym_core.db"
        private const val PREFERENCES_NAME = "account_database"
        private const val LEGACY_OWNER_KEY = "legacy_owner_uid"

        @JvmField
        val databaseWriteExecutor: ExecutorService = Executors.newFixedThreadPool(4)

        private val instances = HashMap<String, AppDatabase>()

        @JvmStatic
        fun getInstance(context: Context): AppDatabase = getOrCreate(context, DATABASE_NAME)

        @JvmStatic
        fun getInstance(context: Context, userId: String?): AppDatabase {
            if (userId.isNullOrBlank()) {
                throw IllegalArgumentException("A Firebase user ID is required.")
            }

            val appContext = context.applicationContext
            synchronized(AppDatabase::class.java) {
                var legacyOwner = appContext.getSharedPreferences(
                    PREFERENCES_NAME,
                    Context.MODE_PRIVATE
                ).getString(LEGACY_OWNER_KEY, null)
                if (legacyOwner == null) {
                    legacyOwner = userId
                    val saved = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(LEGACY_OWNER_KEY, legacyOwner)
                        .commit()
                    if (!saved) {
                        throw IllegalStateException("Could not assign the local database to this account.")
                    }
                }

                val databaseName = if (userId == legacyOwner) {
                    DATABASE_NAME
                } else {
                    "gym_core_${userId.replace(Regex("[^A-Za-z0-9_-]"), "_")}.db"
                }
                return getOrCreate(appContext, databaseName)
            }
        }

        @Synchronized
        private fun getOrCreate(context: Context, databaseName: String): AppDatabase {
            var database = instances[databaseName]
            if (database == null) {
                database = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    databaseName
                )
                    .addMigrations(*Migrations.ALL_MIGRATIONS)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            Migrations.seedDefaultMealGroups(db)
                        }
                    })
                    .build()
                instances[databaseName] = database
                NutritionCatalogSeeder.seedAsyncIfNeeded(context)
                ExerciseCatalogSeeder.seedAsyncIfNeeded(context, database)
            }
            return database
        }
    }
}
