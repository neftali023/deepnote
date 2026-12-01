package com.nefto.notavozia.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración v1 -> v2: añade la columna `category` a la tabla de notas.
 * Las notas existentes conservan su audio, transcripción y resumen; la nueva
 * columna queda con el valor por defecto "Estándar". NO se usa
 * destructiveMigration: no se pierde ninguna nota.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN category TEXT NOT NULL DEFAULT 'Estándar'")
    }
}

/**
 * Migración v2 -> v3: añade las columnas `pendingItems` y `organization` a la
 * tabla de notas. Las notas viejas quedan con ambas vacías, así que sus
 * secciones nuevas simplemente no se muestran. No se pierde ninguna nota.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN pendingItems TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE notes ADD COLUMN organization TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * Migración v3 -> v4: añade las columnas `pinned` (nota fijada) y `tags`
 * (etiquetas separadas por coma). Las notas viejas quedan sin fijar y sin
 * etiquetas. No se pierde ninguna nota.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE notes ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * Migración v4 -> v5: renombra las categorías. "Estándar" pasa a ser
 * "Personal" y "Música" pasa a ser "Llamada". Las notas viejas no se
 * pierden: solo cambia su categoría. No se usa destructiveMigration.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE notes SET category = 'Personal' WHERE category = 'Estándar'")
        db.execSQL("UPDATE notes SET category = 'Llamada' WHERE category = 'Música'")
    }
}

/**
 * Migración v5 -> v6: añade la columna `deletedAt` a la tabla de notas
 * para la papelera (borrado suave). 0 = no borrada; si no, fecha (ms)
 * en que se movió a la papelera. Las notas existentes quedan fuera de
 * la papelera. No se usa destructiveMigration: no se pierde ninguna nota.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE notes ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Migración v6 -> v7: crea la tabla `personal_notes` (notas personales:
 * tareas, listas e ideas) y añade la columna `completedTasks` a la tabla
 * de notas (tareas del resumen marcadas como hechas, una por línea).
 * Las notas existentes quedan con completedTasks vacío. No se usa
 * destructiveMigration: no se pierde ninguna nota.
 */
val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `texto` TEXT NOT NULL, `tipo` TEXT NOT NULL, `hecho` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("ALTER TABLE notes ADD COLUMN completedTasks TEXT NOT NULL DEFAULT ''")
    }
}

@Database(entities = [Note::class, PersonalNote::class], version = 7, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun personalNoteDao(): PersonalNoteDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "notavozia.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7).build().also { INSTANCE = it }
            }
    }
}
